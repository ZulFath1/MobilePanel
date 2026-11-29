use crate::input;
use crate::media;
use serde::{Deserialize, Serialize};
use std::sync::atomic::{AtomicI32, AtomicU32, Ordering};
use std::sync::{Mutex, OnceLock};
use std::time::{Duration, Instant};

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct PowerTimerInfo {
    pub action: String,
    pub remaining_secs: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct ClipboardInfo {
    pub seq: u32,
    pub text: String,
}

struct ActivePowerTimer {
    action: String,
    deadline: Instant,
}

static POWER_TIMER: OnceLock<Mutex<Option<ActivePowerTimer>>> = OnceLock::new();
static BRIGHTNESS_CACHE: AtomicI32 = AtomicI32::new(-1);
static BRIGHTNESS_INIT: AtomicU32 = AtomicU32::new(0);
static PENDING_BRIGHTNESS: AtomicI32 = AtomicI32::new(-1);
static BRIGHTNESS_WORKER_RUNNING: AtomicU32 = AtomicU32::new(0);

fn timer_slot() -> &'static Mutex<Option<ActivePowerTimer>> {
    POWER_TIMER.get_or_init(|| Mutex::new(None))
}

pub fn set_power_timer(action: &str, minutes: u32) -> Result<(), String> {
    let mut guard = timer_slot().lock().unwrap_or_else(|e| e.into_inner());
    match action {
        "cancel" | "off" | "none" => {
            *guard = None;
            Ok(())
        }
        "sleep" | "shutdown" => {
            let mins = minutes.clamp(1, 360) as u64;
            *guard = Some(ActivePowerTimer {
                action: action.to_string(),
                deadline: Instant::now() + Duration::from_secs(mins * 60),
            });
            Ok(())
        }
        other => Err(format!("unknown power timer action: {other}")),
    }
}

/// Returns live timer countdown and fires sleep/shutdown when countdown expires.
pub fn poll_power_timer() -> Option<PowerTimerInfo> {
    let mut fired_action: Option<String> = None;
    let info = {
        let mut guard = timer_slot().lock().unwrap_or_else(|e| e.into_inner());
        match guard.as_ref() {
            Some(t) => {
                let now = Instant::now();
                if now >= t.deadline {
                    fired_action = Some(t.action.clone());
                    *guard = None;
                    None
                } else {
                    let rem = t.deadline.saturating_duration_since(now).as_secs();
                    Some(PowerTimerInfo {
                        action: t.action.clone(),
                        remaining_secs: rem,
                    })
                }
            }
            None => None,
        }
    };

    if let Some(act) = fired_action {
        let _ = execute_power_action(&act);
    }
    info
}

fn execute_power_action(action: &str) -> Result<(), String> {
    #[cfg(windows)]
    {
        match action {
            "sleep" => win::sleep_pc(),
            "shutdown" => win::shutdown_pc(),
            _ => Ok(()),
        }
    }
    #[cfg(not(windows))]
    {
        let _ = action;
        Ok(())
    }
}

/// Executes a whitelisted Mini Stream Deck quick action safely.
pub fn execute_quick_action(action: &str) -> Result<(), String> {
    match action {
        "screenshot" => input::send_hotkey(&["win".into(), "shift".into(), "s".into()]),
        "desktop" => input::send_hotkey(&["win".into(), "d".into()]),
        "alt_tab" => input::send_hotkey(&["alt".into(), "tab".into()]),
        "task_view" => input::send_hotkey(&["win".into(), "tab".into()]),
        "copy" => input::send_hotkey(&["ctrl".into(), "c".into()]),
        "paste" => input::send_hotkey(&["ctrl".into(), "v".into()]),
        "undo" => input::send_hotkey(&["ctrl".into(), "z".into()]),
        "save" => input::send_hotkey(&["ctrl".into(), "s".into()]),
        "refresh" => input::send_key("f5"),
        "reopen_tab" => input::send_hotkey(&["ctrl".into(), "shift".into(), "t".into()]),
        "mic_mute" => media::toggle_mic_mute(),
        "lock" => {
            #[cfg(windows)]
            {
                win::lock_workstation()
            }
            #[cfg(not(windows))]
            {
                Ok(())
            }
        }
        "sleep" => execute_power_action("sleep"),
        other => Err(format!("unknown quick action: {other}")),
    }
}

/// Launches only safe, whitelisted desktop apps (never arbitrary shell commands).
pub fn launch_app(app: &str) -> Result<(), String> {
    #[cfg(windows)]
    {
        win::launch_whitelisted_app(app)
    }
    #[cfg(not(windows))]
    {
        let _ = app;
        Ok(())
    }
}

/// Returns cached laptop screen brightness (0..=100), triggering a 1-time lazy WMI read.
pub fn cached_brightness() -> Option<u8> {
    #[cfg(windows)]
    {
        if BRIGHTNESS_INIT.swap(1, Ordering::AcqRel) == 0 {
            std::thread::spawn(|| {
                if let Some(val) = win::read_wmi_brightness() {
                    BRIGHTNESS_CACHE.store(val as i32, Ordering::Release);
                }
            });
        }
        let v = BRIGHTNESS_CACHE.load(Ordering::Acquire);
        if (0..=100).contains(&v) {
            Some(v as u8)
        } else {
            None
        }
    }
    #[cfg(not(windows))]
    {
        None
    }
}

/// Sets laptop brightness smoothly with latest-wins coalescing so dragging a slider never spawns
/// a storm of WMI/PowerShell processes.
pub fn set_brightness(level: u8) -> Result<(), String> {
    let clamped = level.min(100) as i32;
    BRIGHTNESS_CACHE.store(clamped, Ordering::Release);
    PENDING_BRIGHTNESS.store(clamped, Ordering::Release);

    #[cfg(windows)]
    {
        if BRIGHTNESS_WORKER_RUNNING
            .compare_exchange(0, 1, Ordering::AcqRel, Ordering::Acquire)
            .is_ok()
        {
            std::thread::spawn(|| {
                loop {
                    let target = PENDING_BRIGHTNESS.swap(-1, Ordering::AcqRel);
                    if target < 0 {
                        BRIGHTNESS_WORKER_RUNNING.store(0, Ordering::Release);
                        // Double-check race condition
                        if PENDING_BRIGHTNESS.load(Ordering::Acquire) >= 0
                            && BRIGHTNESS_WORKER_RUNNING
                                .compare_exchange(0, 1, Ordering::AcqRel, Ordering::Acquire)
                                .is_ok()
                        {
                            continue;
                        }
                        break;
                    }
                    let _ = win::write_wmi_brightness(target as u8);
                }
            });
        }
    }
    Ok(())
}

/// Reads Windows clipboard text with sequence-number caching (0 overhead when unchanged).
pub struct ClipboardTracker {
    last_seq: u32,
    cached: Option<ClipboardInfo>,
}

impl Default for ClipboardTracker {
    fn default() -> Self {
        Self {
            last_seq: u32::MAX,
            cached: None,
        }
    }
}

impl ClipboardTracker {
    pub fn snapshot(&mut self) -> Option<ClipboardInfo> {
        #[cfg(windows)]
        {
            let seq = win::clipboard_seq();
            if seq != self.last_seq {
                self.last_seq = seq;
                self.cached = win::read_clipboard_text().map(|text| ClipboardInfo { seq, text });
            }
            self.cached.clone()
        }
        #[cfg(not(windows))]
        {
            None
        }
    }
}

pub fn set_clipboard_text(text: &str, also_paste: bool) -> Result<(), String> {
    let capped: String = text.chars().take(8192).collect();
    #[cfg(windows)]
    {
        win::write_clipboard_text(&capped)?;
        if also_paste {
            std::thread::sleep(Duration::from_millis(35));
            input::send_hotkey(&["ctrl".into(), "v".into()])?;
        }
        Ok(())
    }
    #[cfg(not(windows))]
    {
        let _ = (capped, also_paste);
        Ok(())
    }
}

#[cfg(windows)]
mod win {
    use std::ffi::OsStr;
    use std::os::windows::ffi::OsStrExt;
    use std::os::windows::process::CommandExt;
    use std::process::Command;
    use std::ptr::null_mut;

    const CREATE_NO_WINDOW: u32 = 0x0800_0000;
    const CF_UNICODETEXT: u32 = 13;
    const GMEM_MOVEABLE: u32 = 0x0002;

    #[link(name = "user32")]
    extern "system" {
        fn LockWorkStation() -> i32;
        fn OpenClipboard(hwnd: *mut core::ffi::c_void) -> i32;
        fn CloseClipboard() -> i32;
        fn EmptyClipboard() -> i32;
        fn GetClipboardData(format: u32) -> *mut core::ffi::c_void;
        fn SetClipboardData(format: u32, mem: *mut core::ffi::c_void) -> *mut core::ffi::c_void;
        fn GetClipboardSequenceNumber() -> u32;
    }

    #[link(name = "kernel32")]
    extern "system" {
        fn GlobalAlloc(flags: u32, bytes: usize) -> *mut core::ffi::c_void;
        fn GlobalLock(mem: *mut core::ffi::c_void) -> *mut core::ffi::c_void;
        fn GlobalUnlock(mem: *mut core::ffi::c_void) -> i32;
        fn GlobalFree(mem: *mut core::ffi::c_void) -> *mut core::ffi::c_void;
    }

    #[link(name = "powrprof")]
    extern "system" {
        fn SetSuspendState(hibernate: u8, force: u8, wakeup: u8) -> u8;
    }

    pub fn lock_workstation() -> Result<(), String> {
        let ok = unsafe { LockWorkStation() };
        if ok != 0 {
            Ok(())
        } else {
            Err("LockWorkStation failed".to_string())
        }
    }

    pub fn sleep_pc() -> Result<(), String> {
        let ok = unsafe { SetSuspendState(0, 0, 0) };
        if ok != 0 {
            Ok(())
        } else {
            Err("SetSuspendState failed".to_string())
        }
    }

    pub fn shutdown_pc() -> Result<(), String> {
        Command::new("shutdown.exe")
            .args(["/s", "/t", "0"])
            .creation_flags(CREATE_NO_WINDOW)
            .spawn()
            .map(|_| ())
            .map_err(|e| format!("shutdown failed: {e}"))
    }

    pub fn launch_whitelisted_app(app: &str) -> Result<(), String> {
        let target = match app.trim().to_ascii_lowercase().as_str() {
            "chrome" => "chrome.exe",
            "edge" => "msedge.exe",
            "spotify" => "spotify:",
            "vscode" => "code",
            "terminal" => "wt.exe",
            "explorer" => "explorer.exe",
            "notepad" => "notepad.exe",
            "calc" => "calc.exe",
            "taskmgr" => "taskmgr.exe",
            "discord" => "discord:",
            other => return Err(format!("app not in whitelist: {other}")),
        };
        Command::new("cmd.exe")
            .args(["/C", "start", "", target])
            .creation_flags(CREATE_NO_WINDOW)
            .spawn()
            .map(|_| ())
            .map_err(|e| format!("failed to launch {target}: {e}"))
    }

    pub fn clipboard_seq() -> u32 {
        unsafe { GetClipboardSequenceNumber() }
    }

    pub fn read_clipboard_text() -> Option<String> {
        unsafe {
            if OpenClipboard(null_mut()) == 0 {
                return None;
            }
            let result = (|| {
                let handle = GetClipboardData(CF_UNICODETEXT);
                if handle.is_null() {
                    return None;
                }
                let ptr = GlobalLock(handle) as *const u16;
                if ptr.is_null() {
                    return None;
                }
                let mut len = 0usize;
                while len < 4096 && *ptr.add(len) != 0 {
                    len += 1;
                }
                let slice = std::slice::from_raw_parts(ptr, len);
                let text = String::from_utf16_lossy(slice);
                GlobalUnlock(handle);
                if text.is_empty() {
                    None
                } else {
                    Some(text)
                }
            })();
            CloseClipboard();
            result
        }
    }

    pub fn write_clipboard_text(text: &str) -> Result<(), String> {
        let wide: Vec<u16> = OsStr::new(text).encode_wide().chain(Some(0)).collect();
        let byte_len = wide.len() * 2;
        unsafe {
            if OpenClipboard(null_mut()) == 0 {
                return Err("OpenClipboard failed".to_string());
            }
            let res = (|| {
                EmptyClipboard();
                let mem = GlobalAlloc(GMEM_MOVEABLE, byte_len);
                if mem.is_null() {
                    return Err("GlobalAlloc failed".to_string());
                }
                let dst = GlobalLock(mem) as *mut u16;
                if dst.is_null() {
                    GlobalFree(mem);
                    return Err("GlobalLock failed".to_string());
                }
                std::ptr::copy_nonoverlapping(wide.as_ptr(), dst, wide.len());
                GlobalUnlock(mem);
                if SetClipboardData(CF_UNICODETEXT, mem).is_null() {
                    GlobalFree(mem);
                    return Err("SetClipboardData failed".to_string());
                }
                Ok(())
            })();
            CloseClipboard();
            res
        }
    }

    pub fn read_wmi_brightness() -> Option<u8> {
        let out = Command::new("powershell.exe")
            .args([
                "-NoProfile",
                "-NonInteractive",
                "-Command",
                "(Get-CimInstance -Namespace root/WMI -ClassName WmiMonitorBrightness -ErrorAction SilentlyContinue | Select-Object -First 1 -ExpandProperty CurrentBrightness)",
            ])
            .creation_flags(CREATE_NO_WINDOW)
            .output()
            .ok()?;
        let s = String::from_utf8_lossy(&out.stdout).trim().to_string();
        s.parse::<u8>().ok().map(|v| v.min(100))
    }

    pub fn write_wmi_brightness(level: u8) -> Result<(), String> {
        let cmd = format!(
            "$m = Get-CimInstance -Namespace root/WMI -ClassName WmiMonitorBrightnessMethods -ErrorAction SilentlyContinue | Select-Object -First 1; if ($m) {{ Invoke-CimMethod -InputObject $m -MethodName WmiSetBrightness -Arguments @{{Timeout=1; Brightness={level}}} | Out-Null }}"
        );
        Command::new("powershell.exe")
            .args(["-NoProfile", "-NonInteractive", "-Command", &cmd])
            .creation_flags(CREATE_NO_WINDOW)
            .output()
            .map(|_| ())
            .map_err(|e| format!("WMI brightness failed: {e}"))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn manages_power_timer_lifecycle() {
        set_power_timer("cancel", 0).unwrap();
        assert!(poll_power_timer().is_none());

        set_power_timer("sleep", 30).unwrap();
        let info = poll_power_timer().expect("timer should be active");
        assert_eq!(info.action, "sleep");
        assert!(info.remaining_secs > 1700 && info.remaining_secs <= 1800);

        set_power_timer("cancel", 0).unwrap();
        assert!(poll_power_timer().is_none());
    }

    #[test]
    fn rejects_unlisted_app_launch() {
        assert!(launch_app("malicious_unknown_binary").is_err());
    }
}
