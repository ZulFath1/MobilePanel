use crate::media::ClientCommand;

/// Tracks mouse buttons held down by an active WebSocket client so they can be
/// safely released if the phone disconnects mid-drag.
#[derive(Default)]
pub struct HeldMouseButtons {
    pub left: bool,
    pub right: bool,
    pub middle: bool,
}

impl HeldMouseButtons {
    pub fn track(&mut self, button: &str, down: bool) {
        match button {
            "left" => self.left = down,
            "right" => self.right = down,
            "middle" => self.middle = down,
            _ => {}
        }
    }

    pub fn release_all(&mut self) {
        if self.left {
            let _ = send_button("left", false);
            self.left = false;
        }
        if self.right {
            let _ = send_button("right", false);
            self.right = false;
        }
        if self.middle {
            let _ = send_button("middle", false);
            self.middle = false;
        }
    }
}

pub fn execute_mouse(cmd: &ClientCommand) -> Result<(), String> {
    match cmd {
        ClientCommand::MouseMove { dx, dy } => send_move(*dx, *dy),
        ClientCommand::MouseClick { button } => send_click(button),
        ClientCommand::MouseButton { button, down } => send_button(button, *down),
        ClientCommand::MouseScroll { dx, dy } => send_scroll(*dx, *dy),
        ClientCommand::KeyText { text } => send_text(text),
        ClientCommand::KeyPress { key } => send_key(key),
        ClientCommand::Hotkey { keys } => send_hotkey(keys),
        _ => Ok(()),
    }
}

pub fn clamp_move_delta(v: i32) -> i32 {
    v.clamp(-400, 400)
}

pub fn clamp_scroll_delta(v: i32) -> i32 {
    v.clamp(-1200, 1200)
}

pub fn send_text(text: &str) -> Result<(), String> {
    if text.is_empty() {
        return Ok(());
    }
    // Cap per-message text length safely
    let capped: String = text.chars().take(512).collect();
    #[cfg(windows)]
    {
        win::key_text(&capped)
    }
    #[cfg(not(windows))]
    {
        let _ = capped;
        Ok(())
    }
}

pub fn send_key(key: &str) -> Result<(), String> {
    #[cfg(windows)]
    {
        win::key_press(key)
    }
    #[cfg(not(windows))]
    {
        let _ = key;
        Ok(())
    }
}

pub fn send_hotkey(keys: &[String]) -> Result<(), String> {
    if keys.is_empty() || keys.len() > 4 {
        return Err("hotkey must have 1..=4 keys".to_string());
    }
    #[cfg(windows)]
    {
        win::hotkey(keys)
    }
    #[cfg(not(windows))]
    {
        let _ = keys;
        Ok(())
    }
}

#[cfg(windows)]
fn send_move(dx: i32, dy: i32) -> Result<(), String> {
    let dx = clamp_move_delta(dx);
    let dy = clamp_move_delta(dy);
    if dx == 0 && dy == 0 {
        return Ok(());
    }
    win::mouse_move(dx, dy)
}

#[cfg(windows)]
fn send_click(button: &str) -> Result<(), String> {
    match button {
        "left" | "right" | "middle" => win::mouse_click(button),
        other => Err(format!("unknown mouse button: {other}")),
    }
}

#[cfg(windows)]
fn send_button(button: &str, down: bool) -> Result<(), String> {
    match button {
        "left" | "right" | "middle" => win::mouse_button(button, down),
        other => Err(format!("unknown mouse button: {other}")),
    }
}

#[cfg(windows)]
fn send_scroll(dx: i32, dy: i32) -> Result<(), String> {
    let dx = clamp_scroll_delta(dx);
    let dy = clamp_scroll_delta(dy);
    if dx == 0 && dy == 0 {
        return Ok(());
    }
    win::mouse_scroll(dx, dy)
}

#[cfg(not(windows))]
fn send_move(_dx: i32, _dy: i32) -> Result<(), String> {
    Ok(())
}

#[cfg(not(windows))]
fn send_click(_button: &str) -> Result<(), String> {
    Ok(())
}

#[cfg(not(windows))]
fn send_button(_button: &str, _down: bool) -> Result<(), String> {
    Ok(())
}

#[cfg(not(windows))]
fn send_scroll(_dx: i32, _dy: i32) -> Result<(), String> {
    Ok(())
}

pub fn resolve_vk_code(key: &str) -> Option<u16> {
    let k = key.trim().to_ascii_lowercase();
    let code: u16 = match k.as_str() {
        "enter" | "return" => 0x0D,
        "backspace" | "bksp" => 0x08,
        "tab" => 0x09,
        "esc" | "escape" => 0x1B,
        "space" => 0x20,
        "delete" | "del" => 0x2E,
        "home" => 0x24,
        "end" => 0x23,
        "pgup" | "pageup" => 0x21,
        "pgdn" | "pagedown" => 0x22,
        "left" => 0x25,
        "up" => 0x26,
        "right" => 0x27,
        "down" => 0x28,
        "ctrl" | "control" => 0x11,
        "shift" => 0x10,
        "alt" | "menu" => 0x12,
        "win" | "lwin" | "meta" | "super" => 0x5B,
        "f1" => 0x70,
        "f2" => 0x71,
        "f3" => 0x72,
        "f4" => 0x73,
        "f5" => 0x74,
        "f6" => 0x75,
        "f7" => 0x76,
        "f8" => 0x77,
        "f9" => 0x78,
        "f10" => 0x79,
        "f11" => 0x7A,
        "f12" => 0x7B,
        s if s.len() == 1 => {
            let b = s.as_bytes()[0];
            if b.is_ascii_lowercase() {
                (b - b'a' + b'A') as u16
            } else if b.is_ascii_digit() {
                b as u16
            } else {
                return None;
            }
        }
        _ => return None,
    };
    Some(code)
}

#[cfg(windows)]
mod win {
    use super::resolve_vk_code;
    use std::mem::size_of;
    use windows::Win32::Foundation::GetLastError;
    use windows::Win32::UI::Input::KeyboardAndMouse::{
        SendInput, INPUT, INPUT_0, INPUT_KEYBOARD, INPUT_MOUSE, KEYBDINPUT, KEYBD_EVENT_FLAGS,
        KEYEVENTF_KEYUP, KEYEVENTF_UNICODE, MOUSEEVENTF_HWHEEL, MOUSEEVENTF_LEFTDOWN,
        MOUSEEVENTF_LEFTUP, MOUSEEVENTF_MIDDLEDOWN, MOUSEEVENTF_MIDDLEUP, MOUSEEVENTF_MOVE,
        MOUSEEVENTF_RIGHTDOWN, MOUSEEVENTF_RIGHTUP, MOUSEEVENTF_WHEEL, MOUSEINPUT,
        MOUSE_EVENT_FLAGS, VIRTUAL_KEY,
    };
    use windows_sys::Win32::Foundation::POINT;
    use windows_sys::Win32::UI::WindowsAndMessaging::{GetCursorPos, SetCursorPos};

    fn make_mouse_input(dx: i32, dy: i32, data: u32, flags: MOUSE_EVENT_FLAGS) -> INPUT {
        INPUT {
            r#type: INPUT_MOUSE,
            Anonymous: INPUT_0 {
                mi: MOUSEINPUT {
                    dx,
                    dy,
                    mouseData: data,
                    dwFlags: flags,
                    time: 0,
                    dwExtraInfo: 0,
                },
            },
        }
    }

    fn make_vk_input(vk: u16, up: bool) -> INPUT {
        INPUT {
            r#type: INPUT_KEYBOARD,
            Anonymous: INPUT_0 {
                ki: KEYBDINPUT {
                    wVk: VIRTUAL_KEY(vk),
                    wScan: 0,
                    dwFlags: if up { KEYEVENTF_KEYUP } else { KEYBD_EVENT_FLAGS(0) },
                    time: 0,
                    dwExtraInfo: 0,
                },
            },
        }
    }

    fn make_unicode_input(code_unit: u16, up: bool) -> INPUT {
        INPUT {
            r#type: INPUT_KEYBOARD,
            Anonymous: INPUT_0 {
                ki: KEYBDINPUT {
                    wVk: VIRTUAL_KEY(0),
                    wScan: code_unit,
                    dwFlags: if up {
                        KEYEVENTF_UNICODE | KEYEVENTF_KEYUP
                    } else {
                        KEYEVENTF_UNICODE
                    },
                    time: 0,
                    dwExtraInfo: 0,
                },
            },
        }
    }

    fn dispatch(inputs: &[INPUT], label: &str) -> Result<(), String> {
        if inputs.is_empty() {
            return Ok(());
        }
        let sent = unsafe { SendInput(inputs, size_of::<INPUT>() as i32) };
        if sent == 0 {
            let err = unsafe { GetLastError().0 };
            return Err(format!("SendInput({label}) returned 0 (win32 err {err})"));
        }
        Ok(())
    }

    pub fn mouse_move(dx: i32, dy: i32) -> Result<(), String> {
        let inputs = [make_mouse_input(dx, dy, 0, MOUSEEVENTF_MOVE)];
        let sent = unsafe { SendInput(&inputs, size_of::<INPUT>() as i32) };
        if sent > 0 {
            return Ok(());
        }
        let mut pt = POINT { x: 0, y: 0 };
        unsafe {
            if GetCursorPos(&mut pt) != 0 && SetCursorPos(pt.x + dx, pt.y + dy) != 0 {
                return Ok(());
            }
            let err = GetLastError().0;
            Err(format!(
                "mouse_move failed: SendInput=0 & SetCursorPos failed (win32 err {err})"
            ))
        }
    }

    pub fn mouse_click(button: &str) -> Result<(), String> {
        let (down_flag, up_flag) = match button {
            "right" => (MOUSEEVENTF_RIGHTDOWN, MOUSEEVENTF_RIGHTUP),
            "middle" => (MOUSEEVENTF_MIDDLEDOWN, MOUSEEVENTF_MIDDLEUP),
            _ => (MOUSEEVENTF_LEFTDOWN, MOUSEEVENTF_LEFTUP),
        };
        let inputs = [
            make_mouse_input(0, 0, 0, down_flag),
            make_mouse_input(0, 0, 0, up_flag),
        ];
        dispatch(&inputs, "click")
    }

    pub fn mouse_button(button: &str, down: bool) -> Result<(), String> {
        let flag = match (button, down) {
            ("right", true) => MOUSEEVENTF_RIGHTDOWN,
            ("right", false) => MOUSEEVENTF_RIGHTUP,
            ("middle", true) => MOUSEEVENTF_MIDDLEDOWN,
            ("middle", false) => MOUSEEVENTF_MIDDLEUP,
            (_, true) => MOUSEEVENTF_LEFTDOWN,
            (_, false) => MOUSEEVENTF_LEFTUP,
        };
        let inputs = [make_mouse_input(0, 0, 0, flag)];
        dispatch(&inputs, "button")
    }

    pub fn mouse_scroll(dx: i32, dy: i32) -> Result<(), String> {
        let mut buf = [make_mouse_input(0, 0, 0, MOUSE_EVENT_FLAGS(0)); 2];
        let mut count = 0usize;
        if dy != 0 {
            buf[count] = make_mouse_input(0, 0, dy as u32, MOUSEEVENTF_WHEEL);
            count += 1;
        }
        if dx != 0 {
            buf[count] = make_mouse_input(0, 0, dx as u32, MOUSEEVENTF_HWHEEL);
            count += 1;
        }
        if count > 0 {
            dispatch(&buf[..count], "scroll")?;
        }
        Ok(())
    }

    pub fn key_text(text: &str) -> Result<(), String> {
        let mut inputs = Vec::with_capacity(text.len() * 2);
        for ch in text.chars() {
            match ch {
                '\n' => {
                    inputs.push(make_vk_input(0x0D, false));
                    inputs.push(make_vk_input(0x0D, true));
                }
                '\r' => {}
                '\t' => {
                    inputs.push(make_vk_input(0x09, false));
                    inputs.push(make_vk_input(0x09, true));
                }
                _ => {
                    let mut buf = [0u16; 2];
                    for unit in ch.encode_utf16(&mut buf) {
                        inputs.push(make_unicode_input(*unit, false));
                        inputs.push(make_unicode_input(*unit, true));
                    }
                }
            }
        }
        dispatch(&inputs, "key_text")
    }

    pub fn key_press(key: &str) -> Result<(), String> {
        let vk = resolve_vk_code(key).ok_or_else(|| format!("unknown key: {key}"))?;
        let inputs = [make_vk_input(vk, false), make_vk_input(vk, true)];
        dispatch(&inputs, "key_press")
    }

    pub fn hotkey(keys: &[String]) -> Result<(), String> {
        let mut vks = Vec::with_capacity(keys.len());
        for k in keys {
            let vk = resolve_vk_code(k).ok_or_else(|| format!("unknown hotkey part: {k}"))?;
            vks.push(vk);
        }
        let mut inputs = Vec::with_capacity(vks.len() * 2);
        for &vk in &vks {
            inputs.push(make_vk_input(vk, false));
        }
        for &vk in vks.iter().rev() {
            inputs.push(make_vk_input(vk, true));
        }
        dispatch(&inputs, "hotkey")
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn clamps_extreme_deltas() {
        assert_eq!(clamp_move_delta(9999), 400);
        assert_eq!(clamp_move_delta(-9999), -400);
        assert_eq!(clamp_move_delta(15), 15);
        assert_eq!(clamp_scroll_delta(5000), 1200);
        assert_eq!(clamp_scroll_delta(-5000), -1200);
    }

    #[test]
    fn tracks_held_mouse_buttons() {
        let mut held = HeldMouseButtons::default();
        held.track("left", true);
        held.track("right", true);
        assert!(held.left && held.right && !held.middle);
        held.track("left", false);
        assert!(!held.left && held.right);
    }

    #[test]
    fn resolves_virtual_key_codes() {
        assert_eq!(resolve_vk_code("enter"), Some(0x0D));
        assert_eq!(resolve_vk_code("ctrl"), Some(0x11));
        assert_eq!(resolve_vk_code("win"), Some(0x5B));
        assert_eq!(resolve_vk_code("s"), Some(b'S' as u16));
        assert_eq!(resolve_vk_code("f5"), Some(0x74));
        assert_eq!(resolve_vk_code("invalid_key"), None);
    }
}
