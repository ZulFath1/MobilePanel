use std::collections::{HashMap, HashSet};
use std::path::{Path, PathBuf};
use std::process::Stdio;
use std::sync::{Arc, RwLock};
use std::time::Duration;
use tokio::process::Command;
use tokio::sync::watch;
use tracing::{debug, info, warn};

pub const TOKEN_URI: &str = "content://com.rustpanel.app.usb/token";
pub const ANDROID_PACKAGE: &str = "com.rustpanel.app";

#[cfg(windows)]
const CREATE_NO_WINDOW: u32 = 0x0800_0000;

/// Holds active USB tokens (read over `adb shell content query`) and optional local Wi-Fi pair code.
#[derive(Debug, Default, Clone)]
pub struct TokenRegistry {
    tokens_by_serial: Arc<RwLock<HashMap<String, String>>>,
    wifi_code: Arc<RwLock<Option<String>>>,
}

impl TokenRegistry {
    pub fn set_wifi_code(&self, code: String) {
        if let Ok(mut guard) = self.wifi_code.write() {
            *guard = Some(code.trim().to_ascii_uppercase());
        }
    }

    pub fn set_token(&self, serial: &str, token: String) {
        if let Ok(mut map) = self.tokens_by_serial.write() {
            map.insert(serial.to_string(), token);
        }
    }

    pub fn retain_serials(&self, active: &HashSet<String>) {
        if let Ok(mut map) = self.tokens_by_serial.write() {
            map.retain(|k, _| active.contains(k));
        }
    }

    pub fn is_valid(&self, candidate: &str) -> bool {
        let trimmed = candidate.trim();
        if trimmed.len() < 12 {
            return false;
        }
        if let Ok(guard) = self.wifi_code.read() {
            if let Some(expected) = guard.as_ref() {
                let norm = trimmed.to_ascii_uppercase();
                if constant_time_eq(expected.as_bytes(), norm.as_bytes()) {
                    return true;
                }
            }
        }
        if trimmed.len() < 32 {
            return false;
        }
        let Ok(map) = self.tokens_by_serial.read() else {
            return false;
        };
        map.values()
            .any(|expected| constant_time_eq(expected.as_bytes(), trimmed.as_bytes()))
    }
}

pub fn constant_time_eq(a: &[u8], b: &[u8]) -> bool {
    if a.len() != b.len() {
        return false;
    }
    let mut diff = 0u8;
    for (&x, &y) in a.iter().zip(b.iter()) {
        diff |= x ^ y;
    }
    diff == 0
}

pub fn find_adb(configured: Option<&Path>) -> Option<PathBuf> {
    if let Some(path) = configured {
        if path.is_file() {
            return Some(path.to_path_buf());
        }
    }
    let exe_name = if cfg!(windows) { "adb.exe" } else { "adb" };

    if let Ok(path_var) = std::env::var("PATH") {
        for dir in std::env::split_paths(&path_var) {
            let candidate = dir.join(exe_name);
            if candidate.is_file() {
                return Some(candidate);
            }
        }
    }

    let mut candidates = Vec::new();
    for env_key in ["ANDROID_HOME", "ANDROID_SDK_ROOT"] {
        if let Ok(sdk) = std::env::var(env_key) {
            candidates.push(PathBuf::from(sdk).join("platform-tools").join(exe_name));
        }
    }

    #[cfg(windows)]
    {
        candidates.push(PathBuf::from(r"D:\DevTools\android-sdk\platform-tools\adb.exe"));
        if let Ok(local) = std::env::var("LOCALAPPDATA") {
            let local_path = PathBuf::from(local);
            candidates.push(local_path.join("Android\\Sdk\\platform-tools\\adb.exe"));
            let winget = local_path.join("Microsoft\\WinGet\\Packages");
            if let Ok(entries) = std::fs::read_dir(winget) {
                for entry in entries.flatten() {
                    if entry
                        .file_name()
                        .to_string_lossy()
                        .starts_with("Google.PlatformTools")
                    {
                        candidates.push(entry.path().join("platform-tools\\adb.exe"));
                    }
                }
            }
        }
    }

    #[cfg(not(windows))]
    {
        if let Ok(home) = std::env::var("HOME") {
            let h = PathBuf::from(home);
            candidates.push(h.join("Android/Sdk/platform-tools/adb"));
            candidates.push(h.join("Library/Android/sdk/platform-tools/adb"));
        }
        candidates.push(PathBuf::from("/opt/homebrew/bin/adb"));
        candidates.push(PathBuf::from("/usr/local/bin/adb"));
        candidates.push(PathBuf::from("/usr/bin/adb"));
    }

    candidates.into_iter().find(|p| p.is_file())
}

pub async fn run_adb_watcher(
    port: u16,
    configured_adb: Option<PathBuf>,
    tokens: TokenRegistry,
    mut shutdown: watch::Receiver<bool>,
) {
    let mut managed_serials: HashSet<String> = HashSet::new();
    let mut logged_missing_adb = false;
    let rule = format!("tcp:{port}");

    loop {
        if *shutdown.borrow() {
            break;
        }

        match find_adb(configured_adb.as_deref()) {
            None => {
                if !logged_missing_adb {
                    warn!(
                        "adb not found in PATH or Android SDK; waiting... \
                         (install Android Platform-Tools or pass --adb-path)"
                    );
                    logged_missing_adb = true;
                }
            }
            Some(adb) => {
                if logged_missing_adb {
                    info!("adb found at {}", adb.display());
                    logged_missing_adb = false;
                }

                if let Ok(out) = run_adb(&adb, &["devices"]).await {
                    let devices = parse_adb_devices(&out);
                    let active: HashSet<String> = devices.iter().cloned().collect();
                    tokens.retain_serials(&active);
                    managed_serials.retain(|s| active.contains(s));

                    for serial in devices {
                        // Ensure adb reverse tcp:<port> tcp:<port>
                        let needs_rule = match run_adb(&adb, &["-s", &serial, "reverse", "--list"]).await {
                            Ok(list) => !has_reverse_rule(&list, &rule),
                            Err(_) => !managed_serials.contains(&serial),
                        };

                        if needs_rule {
                            match run_adb(&adb, &["-s", &serial, "reverse", &rule, &rule]).await {
                                Ok(_) => {
                                    info!(device = %serial, %rule, "USB adb reverse configured");
                                    managed_serials.insert(serial.clone());
                                }
                                Err(e) => {
                                    warn!(device = %serial, error = %e, "failed to configure adb reverse");
                                    continue;
                                }
                            }
                        } else {
                            managed_serials.insert(serial.clone());
                        }

                        // Refresh app's USB auth token via DUMP-protected ContentProvider
                        match run_adb(
                            &adb,
                            &["-s", &serial, "shell", "content", "query", "--uri", TOKEN_URI],
                        )
                        .await
                        {
                            Ok(token_out) => {
                                if let Some(tok) = parse_usb_token(&token_out) {
                                    tokens.set_token(&serial, tok);
                                    debug!(device = %serial, "USB token synced");
                                } else {
                                    debug!(
                                        device = %serial,
                                        package = ANDROID_PACKAGE,
                                        "RustPanel app not installed or token unavailable yet"
                                    );
                                }
                            }
                            Err(e) => {
                                debug!(device = %serial, error = %e, "could not query USB token");
                            }
                        }
                    }
                }
            }
        }

        tokio::select! {
            _ = tokio::time::sleep(Duration::from_secs(3)) => {}
            _ = shutdown.changed() => {
                if *shutdown.borrow() {
                    break;
                }
            }
        }
    }

    // Best-effort cleanup of our reverse rule on graceful shutdown
    if let Some(adb) = find_adb(configured_adb.as_deref()) {
        for serial in managed_serials {
            let _ = run_adb(&adb, &["-s", &serial, "reverse", "--remove", &rule]).await;
            info!(device = %serial, %rule, "USB adb reverse removed");
        }
    }
}

async fn run_adb(adb: &Path, args: &[&str]) -> Result<String, String> {
    let mut cmd = Command::new(adb);
    cmd.args(args)
        .stdin(Stdio::null())
        .stdout(Stdio::piped())
        .stderr(Stdio::piped());

    #[cfg(windows)]
    cmd.creation_flags(CREATE_NO_WINDOW);

    let output = tokio::time::timeout(Duration::from_secs(5), cmd.output())
        .await
        .map_err(|_| "adb command timed out".to_string())?
        .map_err(|e| format!("failed to spawn adb: {e}"))?;

    if !output.status.success() {
        let stderr = String::from_utf8_lossy(&output.stderr);
        return Err(format!("adb exited {}: {}", output.status, stderr.trim()));
    }
    Ok(String::from_utf8_lossy(&output.stdout).into_owned())
}

pub fn parse_adb_devices(output: &str) -> Vec<String> {
    output
        .lines()
        .skip(1)
        .filter_map(|line| {
            let mut parts = line.trim().split('\t');
            let serial = parts.next()?.trim();
            let state = parts.next()?.trim();
            if !serial.is_empty() && state == "device" {
                Some(serial.to_string())
            } else {
                None
            }
        })
        .collect()
}

pub fn has_reverse_rule(list_output: &str, rule: &str) -> bool {
    list_output.lines().any(|line| {
        let cols: Vec<&str> = line.split_whitespace().collect();
        cols.len() >= 2 && cols[cols.len() - 2] == rule && cols[cols.len() - 1] == rule
    })
}

/// Parses Android's `content query` output, e.g.:
/// `Row: 0 token=AbCdEf...`
pub fn parse_usb_token(output: &str) -> Option<String> {
    for line in output.lines() {
        if let Some(idx) = line.find("token=") {
            let raw = &line[idx + "token=".len()..];
            let token = raw
                .split(|c: char| c.is_whitespace() || c == ',')
                .next()
                .unwrap_or("")
                .trim();
            if token.len() >= 32
                && token
                    .bytes()
                    .all(|b| b.is_ascii_alphanumeric() || b == b'-' || b == b'_')
            {
                return Some(token.to_string());
            }
        }
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_connected_adb_devices() {
        let out = "List of devices attached\n\
                   R58M123456\tdevice\n\
                   emulator-5554\toffline\n\
                   XYZ987\tunauthorized\n";
        assert_eq!(parse_adb_devices(out), vec!["R58M123456".to_string()]);
    }

    #[test]
    fn detects_existing_reverse_rule() {
        let out = "UsbFfs tcp:18765 tcp:18765\n";
        assert!(has_reverse_rule(out, "tcp:18765"));
        assert!(!has_reverse_rule(out, "tcp:8765"));
    }

    #[test]
    fn parses_content_query_token() {
        let tok = "abcdefghijklmnopqrstuvwxyz0123456789_-AB";
        let out = format!("Row: 0 token={tok}\n");
        assert_eq!(parse_usb_token(&out).as_deref(), Some(tok));
        assert_eq!(parse_usb_token("No result found."), None);
        assert_eq!(parse_usb_token("Row: 0 token=short"), None);
    }

    #[test]
    fn validates_tokens_in_registry() {
        let reg = TokenRegistry::default();
        let tok = "a1b2c3d4e5f6g7h8i9j0k1l2m3n4o5p6q7r8s9t0".to_string();
        assert!(!reg.is_valid(&tok));
        reg.set_token("SER1", tok.clone());
        assert!(reg.is_valid(&tok));
        assert!(!reg.is_valid("wrong_token_of_sufficient_length_0123456789"));
    }
}
