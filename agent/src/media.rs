use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct AudioInfo {
    pub volume_pct: u8,
    pub muted: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct MediaInfo {
    pub title: String,
    pub artist: String,
    pub playing: bool,
    pub app: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(tag = "cmd", rename_all = "snake_case")]
pub enum ClientCommand {
    Media { action: String },
    Volume { level: u8 },
    Mute { muted: Option<bool> },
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
    use super::{AudioInfo, ClientCommand, MediaInfo};
    use std::mem::size_of;
    use windows::Media::Control::{
        GlobalSystemMediaTransportControlsSessionManager,
        GlobalSystemMediaTransportControlsSessionPlaybackStatus,
    };
    use windows::Win32::Media::Audio::Endpoints::IAudioEndpointVolume;
    use windows::Win32::Media::Audio::{eConsole, eRender, IMMDeviceEnumerator, MMDeviceEnumerator};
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

    fn default_endpoint_volume() -> Option<IAudioEndpointVolume> {
        ensure_com();
        unsafe {
            let enumerator: IMMDeviceEnumerator =
                CoCreateInstance(&MMDeviceEnumerator, None, CLSCTX_ALL).ok()?;
            let device = enumerator.GetDefaultAudioEndpoint(eRender, eConsole).ok()?;
            device.Activate::<IAudioEndpointVolume>(CLSCTX_ALL, None).ok()
        }
    }

    pub fn read_audio() -> Option<AudioInfo> {
        let ep = default_endpoint_volume()?;
        unsafe {
            let scalar = ep.GetMasterVolumeLevelScalar().ok()?;
            let muted = ep.GetMute().ok()?.as_bool();
            let volume_pct = (scalar.clamp(0.0, 1.0) * 100.0).round() as u8;
            Some(AudioInfo { volume_pct, muted })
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
        Some(MediaInfo {
            title: title.trim().to_string(),
            artist: artist.trim().to_string(),
            playing,
            app,
        })
    }

    pub fn execute_command(cmd: &ClientCommand) -> Result<(), String> {
        match cmd {
            ClientCommand::Volume { level } => set_volume(*level),
            ClientCommand::Mute { muted } => set_mute(*muted),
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
    }

    #[cfg(windows)]
    #[test]
    fn cleans_media_app_names() {
        assert_eq!(win::clean_app_name("SpotifyAB.SpotifyMusic_zpdnekdrzrea0!Spotify"), "SPOTIFY");
        assert_eq!(win::clean_app_name("Chrome"), "CHROME");
        assert_eq!(win::clean_app_name("MSEdge"), "EDGE");
    }
}
