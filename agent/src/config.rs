use std::env;
use std::path::PathBuf;

pub const DEFAULT_PORT: u16 = 18765;
pub const DEFAULT_INTERVAL_MS: u64 = 1000;
pub const MIN_INTERVAL_MS: u64 = 250;
pub const MAX_INTERVAL_MS: u64 = 10_000;

#[derive(Debug, Clone)]
pub struct Config {
    pub port: u16,
    pub interval_ms: u64,
    pub adb_path: Option<PathBuf>,
    pub no_auth: bool,
    pub no_tray: bool,
    pub usb_only: bool,
    pub set_autostart: Option<bool>,
}

impl Default for Config {
    fn default() -> Self {
        Self {
            port: DEFAULT_PORT,
            interval_ms: DEFAULT_INTERVAL_MS,
            adb_path: None,
            no_auth: false,
            no_tray: false,
            usb_only: false,
            set_autostart: None,
        }
    }
}

impl Config {
    pub fn from_env() -> Result<Self, String> {
        Self::parse(env::args().skip(1))
    }

    pub fn parse<I>(args: I) -> Result<Self, String>
    where
        I: IntoIterator<Item = String>,
    {
        let mut cfg = Self::default();
        let mut iter = args.into_iter();
        while let Some(arg) = iter.next() {
            match arg.as_str() {
                "-h" | "--help" => {
                    return Err(help_text());
                }
                "--port" => {
                    let val = iter
                        .next()
                        .ok_or_else(|| "--port requires a value".to_string())?;
                    cfg.port = val
                        .parse::<u16>()
                        .map_err(|_| format!("invalid --port value: {val}"))?;
                    if cfg.port == 0 {
                        return Err("--port must be between 1 and 65535".to_string());
                    }
                }
                "--interval-ms" => {
                    let val = iter
                        .next()
                        .ok_or_else(|| "--interval-ms requires a value".to_string())?;
                    let ms = val
                        .parse::<u64>()
                        .map_err(|_| format!("invalid --interval-ms value: {val}"))?;
                    cfg.interval_ms = ms.clamp(MIN_INTERVAL_MS, MAX_INTERVAL_MS);
                }
                "--adb-path" => {
                    let val = iter
                        .next()
                        .ok_or_else(|| "--adb-path requires a value".to_string())?;
                    cfg.adb_path = Some(PathBuf::from(val));
                }
                "--no-auth" => {
                    cfg.no_auth = true;
                }
                "--no-tray" => {
                    cfg.no_tray = true;
                }
                "--usb-only" => {
                    cfg.usb_only = true;
                }
                "--enable-autostart" => {
                    cfg.set_autostart = Some(true);
                }
                "--disable-autostart" => {
                    cfg.set_autostart = Some(false);
                }
                other => {
                    return Err(format!("unknown argument: {other}\n\n{}", help_text()));
                }
            }
        }
        Ok(cfg)
    }
}

fn help_text() -> String {
    format!(
        "rustpanel-agent {}\n\
         Lightweight local PC metrics agent (127.0.0.1 + USB ADB reverse only)\n\n\
         USAGE:\n  \
           rustpanel-agent [OPTIONS]\n\n\
         OPTIONS:\n  \
           --port <PORT>          Loopback port (default: {DEFAULT_PORT})\n  \
           --interval-ms <MS>     Metrics refresh interval {MIN_INTERVAL_MS}..{MAX_INTERVAL_MS} (default: {DEFAULT_INTERVAL_MS})\n  \
           --adb-path <PATH>      Custom path to adb binary\n  \
           --no-auth              Disable Bearer token check (local testing only)\n  \
           -h, --help             Show this help",
        env!("CARGO_PKG_VERSION")
    )
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_defaults_and_flags() {
        let cfg = Config::parse([
            "--port".into(),
            "19000".into(),
            "--interval-ms".into(),
            "500".into(),
            "--no-auth".into(),
        ])
        .unwrap();
        assert_eq!(cfg.port, 19000);
        assert_eq!(cfg.interval_ms, 500);
        assert!(cfg.no_auth);
    }

    #[test]
    fn clamps_interval() {
        let low = Config::parse(["--interval-ms".into(), "10".into()]).unwrap();
        assert_eq!(low.interval_ms, MIN_INTERVAL_MS);
        let high = Config::parse(["--interval-ms".into(), "999999".into()]).unwrap();
        assert_eq!(high.interval_ms, MAX_INTERVAL_MS);
    }
}
