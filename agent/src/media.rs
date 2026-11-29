use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct AudioInfo {
    pub volume_pct: u8,
    pub muted: bool,
    pub mic_muted: Option<bool>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct AudioSessionInfo {
    pub pid: u32,
    pub name: String,
    pub volume_pct: u8,
    pub muted: bool,
    pub active: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct MediaInfo {
    pub title: String,
    pub artist: String,
    pub playing: bool,
    pub app: String,
    pub position_ms: Option<u64>,
    pub duration_ms: Option<u64>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(tag = "cmd", rename_all = "snake_case")]
pub enum ClientCommand {
    Media { action: String },
    Volume { level: u8 },
    Mute { muted: Option<bool> },
    MicMute { muted: Option<bool> },
    AppVolume { pid: u32, level: u8 },
    AppMute { pid: u32, muted: Option<bool> },
    KillProcess { pid: u32 },
    MouseMove { dx: i32, dy: i32 },
    MouseClick { button: String },
    MouseButton { button: String, down: bool },
    MouseScroll {
        #[serde(default)]
        dx: i32,
        #[serde(default)]
        dy: i32,
    },
    KeyText { text: String },
    KeyPress { key: String },
    Hotkey { keys: Vec<String> },
    QuickAction { action: String },
    LaunchApp { app: String },
    ClipboardSet {
        text: String,
        #[serde(default)]
        paste: bool,
    },
    Brightness { level: u8 },
    PowerTimer {
        action: String,
        #[serde(default)]
        minutes: u32,
    },
}

impl ClientCommand {
    pub fn is_pointer_event(&self) -> bool {
        matches!(
            self,
            ClientCommand::MouseMove { .. }
                | ClientCommand::MouseClick { .. }
                | ClientCommand::MouseButton { .. }
                | ClientCommand::MouseScroll { .. }
                | ClientCommand::KeyText { .. }
                | ClientCommand::KeyPress { .. }
                | ClientCommand::Hotkey { .. }
        )
    }
}

pub fn read_audio() -> Option<AudioInfo> {
    #[cfg(windows)]
    {
        win::read_audio()
    }
    #[cfg(not(windows))]
    {
        None
    }
}

pub fn read_audio_sessions() -> Vec<AudioSessionInfo> {
    #[cfg(windows)]
    {
        win::read_audio_sessions()
    }
    #[cfg(not(windows))]
    {
        Vec::new()
    }
}

pub fn toggle_mic_mute() -> Result<(), String> {
    #[cfg(windows)]
    {
        win::set_mic_mute(None)
    }
    #[cfg(not(windows))]
    {
        Ok(())
    }
}

pub fn read_media() -> Option<MediaInfo> {
    #[cfg(windows)]
    {
        win::read_media()
    }
    #[cfg(not(windows))]
    {
        None
    }
}

pub fn execute_command(cmd: &ClientCommand) -> Result<(), String> {
    match cmd {
        ClientCommand::KillProcess { pid } => return crate::metrics::kill_process_safe(*pid),
        ClientCommand::QuickAction { action } => return crate::deck::execute_quick_action(action),
        ClientCommand::LaunchApp { app } => return crate::deck::launch_app(app),
        ClientCommand::ClipboardSet { text, paste } => {
            return crate::deck::set_clipboard_text(text, *paste);
        }
        ClientCommand::Brightness { level } => return crate::deck::set_brightness(*level),
        ClientCommand::PowerTimer { action, minutes } => {
            return crate::deck::set_power_timer(action, *minutes);
        }
        _ => {}
    }
    #[cfg(windows)]
    {
        win::execute_command(cmd)
    }
    #[cfg(not(windows))]
    {
        let _ = cmd;
        Ok(())
    }
}

#[cfg(windows)]
mod win {
    use super::{AudioInfo, AudioSessionInfo, ClientCommand, MediaInfo};
    use std::collections::HashMap;
    use std::mem::size_of;
    use windows::core::Interface;
    use windows::Media::Control::{
        GlobalSystemMediaTransportControlsSessionManager,
        GlobalSystemMediaTransportControlsSessionPlaybackStatus,
    };
    use windows::Win32::Media::Audio::Endpoints::IAudioEndpointVolume;
    use windows::Win32::Media::Audio::{
        eCapture, eConsole, eRender, AudioSessionStateActive, AudioSessionStateExpired,
        IAudioSessionControl2, IAudioSessionManager2, IMMDevice, IMMDeviceEnumerator,
        ISimpleAudioVolume, MMDeviceEnumerator,
    };
    use windows::Win32::System::Com::{
        CoCreateInstance, CoInitializeEx, CLSCTX_ALL, COINIT_MULTITHREADED,
    };
    use windows::Win32::UI::Input::KeyboardAndMouse::{
        SendInput, INPUT, INPUT_0, INPUT_KEYBOARD, KEYBDINPUT, KEYEVENTF_KEYUP, VIRTUAL_KEY,
        VK_MEDIA_NEXT_TRACK, VK_MEDIA_PLAY_PAUSE, VK_MEDIA_PREV_TRACK,
    };

    fn ensure_com() {
        unsafe {
            let _ = CoInitializeEx(None, COINIT_MULTITHREADED);
        }
    }

    fn default_render_device() -> Option<IMMDevice> {
        ensure_com();
        unsafe {
            let enumerator: IMMDeviceEnumerator =
                CoCreateInstance(&MMDeviceEnumerator, None, CLSCTX_ALL).ok()?;
            enumerator.GetDefaultAudioEndpoint(eRender, eConsole).ok()
        }
    }

    fn default_endpoint_volume() -> Option<IAudioEndpointVolume> {
        let device = default_render_device()?;
        unsafe { device.Activate::<IAudioEndpointVolume>(CLSCTX_ALL, None).ok() }
    }

    fn default_capture_volume() -> Option<IAudioEndpointVolume> {
        ensure_com();
        unsafe {
            let enumerator: IMMDeviceEnumerator =
                CoCreateInstance(&MMDeviceEnumerator, None, CLSCTX_ALL).ok()?;
            let device = enumerator.GetDefaultAudioEndpoint(eCapture, eConsole).ok()?;
            device.Activate::<IAudioEndpointVolume>(CLSCTX_ALL, None).ok()
        }
    }

    pub fn read_audio() -> Option<AudioInfo> {
        let ep = default_endpoint_volume()?;
        let mic_muted = default_capture_volume()
            .and_then(|mic| unsafe { mic.GetMute().ok().map(|b| b.as_bool()) });
        unsafe {
            let scalar = ep.GetMasterVolumeLevelScalar().ok()?;
            let muted = ep.GetMute().ok()?.as_bool();
            let volume_pct = (scalar.clamp(0.0, 1.0) * 100.0).round() as u8;
            Some(AudioInfo {
                volume_pct,
                muted,
                mic_muted,
            })
        }
    }

    pub fn set_mic_mute(muted: Option<bool>) -> Result<(), String> {
        let ep = default_capture_volume().ok_or_else(|| "no default microphone".to_string())?;
        unsafe {
            let next = match muted {
                Some(v) => v,
                None => !ep.GetMute().map(|m| m.as_bool()).unwrap_or(false),
            };
            ep.SetMute(next, std::ptr::null())
                .map_err(|e| format!("SetMute(mic) failed: {e}"))?;
        }
        Ok(())
    }

    pub fn read_audio_sessions() -> Vec<AudioSessionInfo> {
        let Some(device) = default_render_device() else {
            return Vec::new();
        };
        let Ok(mgr) = (unsafe { device.Activate::<IAudioSessionManager2>(CLSCTX_ALL, None) }) else {
            return Vec::new();
        };
        let Ok(enumerator) = (unsafe { mgr.GetSessionEnumerator() }) else {
            return Vec::new();
        };
        let count = unsafe { enumerator.GetCount().unwrap_or(0) };
        let mut by_pid: HashMap<u32, AudioSessionInfo> = HashMap::new();

        for i in 0..count {
            let Ok(ctrl) = (unsafe { enumerator.GetSession(i) }) else {
                continue;
            };
            let state = unsafe { ctrl.GetState().unwrap_or(AudioSessionStateExpired) };
            if state == AudioSessionStateExpired {
                continue;
            }
            let Ok(ctrl2) = ctrl.cast::<IAudioSessionControl2>() else {
                continue;
            };
            let pid = unsafe { ctrl2.GetProcessId().unwrap_or(0) };
            if pid == 0 {
                continue;
            }
            let Ok(vol) = ctrl.cast::<ISimpleAudioVolume>() else {
                continue;
            };
            let scalar = unsafe { vol.GetMasterVolume().unwrap_or(1.0) };
            let muted = unsafe { vol.GetMute().map(|b| b.as_bool()).unwrap_or(false) };
            let active = state == AudioSessionStateActive;
            let volume_pct = (scalar.clamp(0.0, 1.0) * 100.0).round() as u8;

            by_pid
                .entry(pid)
                .and_modify(|existing| {
                    if active && !existing.active {
                        existing.active = true;
                        existing.volume_pct = volume_pct;
                        existing.muted = muted;
                    }
                })
                .or_insert(AudioSessionInfo {
                    pid,
                    name: String::new(),
                    volume_pct,
                    muted,
                    active,
                });
        }

        let mut list: Vec<AudioSessionInfo> = by_pid.into_values().collect();
        list.sort_by(|a, b| b.active.cmp(&a.active).then_with(|| a.pid.cmp(&b.pid)));
        list.truncate(8);
        list
    }

    pub fn set_app_volume(target_pid: u32, level: u8) -> Result<(), String> {
        let device =
            default_render_device().ok_or_else(|| "no default audio device".to_string())?;
        let mgr = unsafe { device.Activate::<IAudioSessionManager2>(CLSCTX_ALL, None) }
            .map_err(|e| format!("IAudioSessionManager2 failed: {e}"))?;
        let enumerator = unsafe { mgr.GetSessionEnumerator() }
            .map_err(|e| format!("GetSessionEnumerator failed: {e}"))?;
        let count = unsafe { enumerator.GetCount().unwrap_or(0) };
        let scalar = (level.min(100) as f32) / 100.0;
        let mut matched = false;

        for i in 0..count {
            let Ok(ctrl) = (unsafe { enumerator.GetSession(i) }) else {
                continue;
            };
            let Ok(ctrl2) = ctrl.cast::<IAudioSessionControl2>() else {
                continue;
            };
            if unsafe { ctrl2.GetProcessId().unwrap_or(0) } != target_pid {
                continue;
            }
            if let Ok(vol) = ctrl.cast::<ISimpleAudioVolume>() {
                unsafe {
                    let _ = vol.SetMasterVolume(scalar, std::ptr::null());
                    if level > 0 && vol.GetMute().map(|b| b.as_bool()).unwrap_or(false) {
                        let _ = vol.SetMute(false, std::ptr::null());
                    }
                }
                matched = true;
            }
        }
        if matched {
            Ok(())
        } else {
            Err(format!("audio session for pid {target_pid} not found"))
        }
    }

    pub fn set_app_mute(target_pid: u32, muted: Option<bool>) -> Result<(), String> {
        let device =
            default_render_device().ok_or_else(|| "no default audio device".to_string())?;
        let mgr = unsafe { device.Activate::<IAudioSessionManager2>(CLSCTX_ALL, None) }
            .map_err(|e| format!("IAudioSessionManager2 failed: {e}"))?;
        let enumerator = unsafe { mgr.GetSessionEnumerator() }
            .map_err(|e| format!("GetSessionEnumerator failed: {e}"))?;
        let count = unsafe { enumerator.GetCount().unwrap_or(0) };
        let mut next_state = muted;
        let mut matched = false;

        for i in 0..count {
            let Ok(ctrl) = (unsafe { enumerator.GetSession(i) }) else {
                continue;
            };
            let Ok(ctrl2) = ctrl.cast::<IAudioSessionControl2>() else {
                continue;
            };
            if unsafe { ctrl2.GetProcessId().unwrap_or(0) } != target_pid {
                continue;
            }
            if let Ok(vol) = ctrl.cast::<ISimpleAudioVolume>() {
                unsafe {
                    let target = match next_state {
                        Some(v) => v,
                        None => {
                            let toggled = !vol.GetMute().map(|b| b.as_bool()).unwrap_or(false);
                            next_state = Some(toggled);
                            toggled
                        }
                    };
                    let _ = vol.SetMute(target, std::ptr::null());
                }
                matched = true;
            }
        }
        if matched {
            Ok(())
        } else {
            Err(format!("audio session for pid {target_pid} not found"))
        }
    }

    pub fn set_volume(level: u8) -> Result<(), String> {
        let ep = default_endpoint_volume().ok_or_else(|| "no default audio device".to_string())?;
        let scalar = (level.min(100) as f32) / 100.0;
        unsafe {
            ep.SetMasterVolumeLevelScalar(scalar, std::ptr::null())
                .map_err(|e| format!("SetMasterVolumeLevelScalar failed: {e}"))?;
            // Unmute automatically if user drags volume above 0 while muted
            if level > 0 && ep.GetMute().map(|m| m.as_bool()).unwrap_or(false) {
                let _ = ep.SetMute(false, std::ptr::null());
            }
        }
        Ok(())
    }

    pub fn set_mute(muted: Option<bool>) -> Result<(), String> {
        let ep = default_endpoint_volume().ok_or_else(|| "no default audio device".to_string())?;
        unsafe {
            let next = match muted {
                Some(v) => v,
                None => !ep.GetMute().map(|m| m.as_bool()).unwrap_or(false),
            };
            ep.SetMute(next, std::ptr::null())
                .map_err(|e| format!("SetMute failed: {e}"))?;
        }
        Ok(())
    }

    pub fn read_media() -> Option<MediaInfo> {
        ensure_com();
        let mgr = GlobalSystemMediaTransportControlsSessionManager::RequestAsync()
            .ok()?
            .get()
            .ok()?;
        let session = mgr.GetCurrentSession().ok()?;
        let props = session.TryGetMediaPropertiesAsync().ok()?.get().ok()?;
        let title = props.Title().ok()?.to_string();
        let artist = props.Artist().ok().map(|s| s.to_string()).unwrap_or_default();
        if title.trim().is_empty() && artist.trim().is_empty() {
            return None;
        }
        let playing = session
            .GetPlaybackInfo()
            .ok()
            .and_then(|p| p.PlaybackStatus().ok())
            .map(|st| st == GlobalSystemMediaTransportControlsSessionPlaybackStatus::Playing)
            .unwrap_or(false);
        let raw_app = session
            .SourceAppUserModelId()
            .ok()
            .map(|s| s.to_string())
            .unwrap_or_default();
        let app = clean_app_name(&raw_app);

        let (position_ms, duration_ms) = read_timeline(&session, playing);

        Some(MediaInfo {
            title: title.trim().to_string(),
            artist: artist.trim().to_string(),
            playing,
            app,
            position_ms,
            duration_ms,
        })
    }

    fn read_timeline(
        session: &windows::Media::Control::GlobalSystemMediaTransportControlsSession,
        playing: bool,
    ) -> (Option<u64>, Option<u64>) {
        let Ok(tl) = session.GetTimelineProperties() else {
            return (None, None);
        };
        // TimeSpan.Duration is in 100-nanosecond ticks (10_000 ticks = 1 ms)
        let raw_pos_ticks = tl.Position().ok().map(|t| t.Duration).unwrap_or(0);
        let raw_end_ticks = tl.EndTime().ok().map(|t| t.Duration).unwrap_or(0);
        let duration_ms = if raw_end_ticks > 0 {
            Some((raw_end_ticks / 10_000) as u64)
        } else {
            None
        };
        if raw_pos_ticks < 0 {
            return (None, duration_ms);
        }
        let mut pos_ms = (raw_pos_ticks / 10_000) as u64;
        // Interpolate elapsed time since Windows GSMTC last updated the timeline
        if playing {
            if let Ok(updated) = tl.LastUpdatedTime() {
                if updated.UniversalTime > 0 {
                    // Windows FILETIME (100ns ticks since 1601-01-01) -> Unix epoch offset = 11644473600s
                    let now_unix_100ns = std::time::SystemTime::now()
                        .duration_since(std::time::UNIX_EPOCH)
                        .map(|d| (d.as_nanos() / 100) as i64)
                        .unwrap_or(0);
                    let now_filetime = now_unix_100ns + 116_444_736_000_000_000i64;
                    let delta_ticks = now_filetime - updated.UniversalTime;
                    if delta_ticks > 0 && delta_ticks < 3_600 * 10_000_000 {
                        pos_ms = pos_ms.saturating_add((delta_ticks / 10_000) as u64);
                    }
                }
            }
        }
        if let Some(dur) = duration_ms {
            pos_ms = pos_ms.min(dur);
        }
        (Some(pos_ms), duration_ms)
    }

    pub fn execute_command(cmd: &ClientCommand) -> Result<(), String> {
        match cmd {
            ClientCommand::Volume { level } => set_volume(*level),
            ClientCommand::Mute { muted } => set_mute(*muted),
            ClientCommand::MicMute { muted } => set_mic_mute(*muted),
            ClientCommand::AppVolume { pid, level } => set_app_volume(*pid, *level),
            ClientCommand::AppMute { pid, muted } => set_app_mute(*pid, *muted),
            ClientCommand::Media { action } => match action.as_str() {
                "play_pause" => {
                    if !try_gsmtc_action("play_pause") {
                        send_media_key(VK_MEDIA_PLAY_PAUSE);
                    }
                    Ok(())
                }
                "next" => {
                    if !try_gsmtc_action("next") {
                        send_media_key(VK_MEDIA_NEXT_TRACK);
                    }
                    Ok(())
                }
                "prev" => {
                    if !try_gsmtc_action("prev") {
                        send_media_key(VK_MEDIA_PREV_TRACK);
                    }
                    Ok(())
                }
                other => Err(format!("unknown media action: {other}")),
            },
            _ => Ok(()),
        }
    }

    fn try_gsmtc_action(action: &str) -> bool {
        ensure_com();
        let Ok(op) = GlobalSystemMediaTransportControlsSessionManager::RequestAsync() else {
            return false;
        };
        let Ok(mgr) = op.get() else {
            return false;
        };
        let Ok(session) = mgr.GetCurrentSession() else {
            return false;
        };
        let res = match action {
            "play_pause" => session.TryTogglePlayPauseAsync().and_then(|a| a.get()),
            "next" => session.TrySkipNextAsync().and_then(|a| a.get()),
            "prev" => session.TrySkipPreviousAsync().and_then(|a| a.get()),
            _ => return false,
        };
        res.unwrap_or(false)
    }

    fn send_media_key(vk: VIRTUAL_KEY) {
        let inputs = [
            INPUT {
                r#type: INPUT_KEYBOARD,
                Anonymous: INPUT_0 {
                    ki: KEYBDINPUT {
                        wVk: vk,
                        wScan: 0,
                        dwFlags: Default::default(),
                        time: 0,
                        dwExtraInfo: 0,
                    },
                },
            },
            INPUT {
                r#type: INPUT_KEYBOARD,
                Anonymous: INPUT_0 {
                    ki: KEYBDINPUT {
                        wVk: vk,
                        wScan: 0,
                        dwFlags: KEYEVENTF_KEYUP,
                        time: 0,
                        dwExtraInfo: 0,
                    },
                },
            },
        ];
        unsafe {
            SendInput(&inputs, size_of::<INPUT>() as i32);
        }
    }

    pub fn clean_app_name(aumid: &str) -> String {
        let s = aumid.trim();
        if s.is_empty() {
            return String::new();
        }
        let lower = s.to_ascii_lowercase();
        if lower.contains("spotify") {
            return "SPOTIFY".into();
        }
        if lower.contains("chrome") {
            return "CHROME".into();
        }
        if lower.contains("msedge") || lower.contains("edge") {
            return "EDGE".into();
        }
        if lower.contains("firefox") {
            return "FIREFOX".into();
        }
        if lower.contains("brave") {
            return "BRAVE".into();
        }
        if lower.contains("vlc") {
            return "VLC".into();
        }
        if lower.contains("music") {
            return "MUSIC".into();
        }
        // Fallback: strip .exe / package suffix and take short identifier
        let base = s
            .rsplit(['\\', '/', '!'])
            .next()
            .unwrap_or(s)
            .split('.')
            .next()
            .unwrap_or(s);
        base.chars().take(12).collect::<String>().to_ascii_uppercase()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_client_commands() {
        let c1: ClientCommand =
            serde_json::from_str(r#"{"cmd":"media","action":"play_pause"}"#).unwrap();
        assert!(matches!(c1, ClientCommand::Media { action } if action == "play_pause"));

        let c2: ClientCommand = serde_json::from_str(r#"{"cmd":"volume","level":75}"#).unwrap();
        assert!(matches!(c2, ClientCommand::Volume { level: 75 }));

        let c3: ClientCommand = serde_json::from_str(r#"{"cmd":"mute","muted":null}"#).unwrap();
        assert!(matches!(c3, ClientCommand::Mute { muted: None }));

        let c4: ClientCommand =
            serde_json::from_str(r#"{"cmd":"mouse_move","dx":12,"dy":-8}"#).unwrap();
        assert!(c4.is_pointer_event());
        assert!(matches!(c4, ClientCommand::MouseMove { dx: 12, dy: -8 }));

        let c5: ClientCommand =
            serde_json::from_str(r#"{"cmd":"mouse_click","button":"right"}"#).unwrap();
        assert!(c5.is_pointer_event());

        let c6: ClientCommand =
            serde_json::from_str(r#"{"cmd":"mouse_button","button":"left","down":true}"#).unwrap();
        assert!(c6.is_pointer_event());

        let c7: ClientCommand =
            serde_json::from_str(r#"{"cmd":"mouse_scroll","dy":-120}"#).unwrap();
        assert!(c7.is_pointer_event());
        assert!(matches!(c7, ClientCommand::MouseScroll { dx: 0, dy: -120 }));

        let c8: ClientCommand =
            serde_json::from_str(r#"{"cmd":"key_text","text":"halo"}"#).unwrap();
        assert!(c8.is_pointer_event());

        let c9: ClientCommand =
            serde_json::from_str(r#"{"cmd":"quick_action","action":"screenshot"}"#).unwrap();
        assert!(matches!(c9, ClientCommand::QuickAction { action } if action == "screenshot"));

        let c10: ClientCommand =
            serde_json::from_str(r#"{"cmd":"app_volume","pid":4242,"level":55}"#).unwrap();
        assert!(matches!(c10, ClientCommand::AppVolume { pid: 4242, level: 55 }));

        let c11: ClientCommand =
            serde_json::from_str(r#"{"cmd":"clipboard_set","text":"hi","paste":true}"#).unwrap();
        assert!(matches!(c11, ClientCommand::ClipboardSet { paste: true, .. }));

        let c12: ClientCommand =
            serde_json::from_str(r#"{"cmd":"power_timer","action":"sleep","minutes":30}"#).unwrap();
        assert!(matches!(c12, ClientCommand::PowerTimer { minutes: 30, .. }));
    }

    #[cfg(windows)]
    #[test]
    fn cleans_media_app_names() {
        assert_eq!(win::clean_app_name("SpotifyAB.SpotifyMusic_zpdnekdrzrea0!Spotify"), "SPOTIFY");
        assert_eq!(win::clean_app_name("Chrome"), "CHROME");
        assert_eq!(win::clean_app_name("MSEdge"), "EDGE");
    }
}
