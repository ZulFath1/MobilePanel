#[cfg(windows)]
mod win {
    use std::ffi::OsStr;
    use std::os::windows::ffi::OsStrExt;
    use std::ptr::{null, null_mut};
    use std::sync::atomic::{AtomicIsize, Ordering};
    use std::sync::OnceLock;
    use tokio::sync::watch;
    use tracing::{info, warn};
    use windows_sys::Win32::Foundation::{
        CloseHandle, GetLastError, ERROR_ALREADY_EXISTS, HANDLE, HWND, LPARAM, LRESULT, POINT,
        WPARAM,
    };
    use windows_sys::Win32::Graphics::Gdi::{CreateBitmap, DeleteObject};
    use windows_sys::Win32::System::LibraryLoader::GetModuleHandleW;
    use windows_sys::Win32::System::Registry::{
        RegCloseKey, RegDeleteValueW, RegOpenKeyExW, RegQueryValueExW, RegSetValueExW,
        HKEY_CURRENT_USER, KEY_READ, KEY_SET_VALUE, REG_SZ,
    };
    use windows_sys::Win32::System::Threading::CreateMutexW;
    use windows_sys::Win32::UI::Shell::{
        Shell_NotifyIconW, NIF_ICON, NIF_MESSAGE, NIF_TIP, NIM_ADD, NIM_DELETE, NOTIFYICONDATAW,
    };
    use windows_sys::Win32::UI::WindowsAndMessaging::{
        AppendMenuW, CreateIconIndirect, CreatePopupMenu, CreateWindowExW, DefWindowProcW,
        DestroyIcon, DestroyMenu, DestroyWindow, DispatchMessageW, GetCursorPos, GetMessageW,
        LoadIconW, MessageBoxW, PostMessageW, PostQuitMessage, RegisterClassW,
        SetForegroundWindow, TrackPopupMenu, TranslateMessage, HICON, ICONINFO, IDI_APPLICATION,
        MB_ICONINFORMATION, MB_OK, MF_CHECKED, MF_GRAYED, MF_SEPARATOR, MF_STRING, MF_UNCHECKED,
        MSG, TPM_BOTTOMALIGN, TPM_LEFTALIGN, TPM_RIGHTBUTTON, WM_APP, WM_CLOSE, WM_COMMAND,
        WM_DESTROY, WM_ENDSESSION, WM_LBUTTONUP, WM_NULL, WM_RBUTTONUP, WNDCLASSW,
        WS_OVERLAPPEDWINDOW,
    };

    const WM_TRAYICON: u32 = WM_APP + 1;
    const TRAY_UID: u32 = 1;
    const IDM_STATUS: usize = 1001;
    const IDM_WIFI_INFO: usize = 1004;
    const IDM_AUTOSTART: usize = 1002;
    const IDM_EXIT: usize = 1003;
    const RUN_SUBKEY: &str = r"Software\Microsoft\Windows\CurrentVersion\Run";
    const RUN_VALUE: &str = "RustPanel";

    static TRAY_STATE: OnceLock<TrayShared> = OnceLock::new();
    static TRAY_HWND: AtomicIsize = AtomicIsize::new(0);

    struct TrayShared {
        port: u16,
        wifi_code: Option<String>,
        shutdown_tx: watch::Sender<bool>,
    }

    pub struct SingleInstanceGuard(HANDLE);

    unsafe impl Send for SingleInstanceGuard {}
    unsafe impl Sync for SingleInstanceGuard {}

    impl Drop for SingleInstanceGuard {
        fn drop(&mut self) {
            unsafe {
                if !self.0.is_null() {
                    CloseHandle(self.0);
                }
            }
        }
    }

    /// Acquires a per-user named mutex so double-clicking the agent never launches two copies.
    pub fn acquire_single_instance() -> Option<SingleInstanceGuard> {
        let name = wide("Local\\RustPanelAgentSingleton");
        unsafe {
            let handle = CreateMutexW(null(), 0, name.as_ptr());
            if handle.is_null() {
                return None;
            }
            if GetLastError() == ERROR_ALREADY_EXISTS {
                CloseHandle(handle);
                return None;
            }
            Some(SingleInstanceGuard(handle))
        }
    }

    pub fn is_autostart_enabled() -> bool {
        let subkey = wide(RUN_SUBKEY);
        let value = wide(RUN_VALUE);
        unsafe {
            let mut hkey = null_mut();
            if RegOpenKeyExW(HKEY_CURRENT_USER, subkey.as_ptr(), 0, KEY_READ, &mut hkey) != 0 {
                return false;
            }
            let mut size = 0u32;
            let status = RegQueryValueExW(
                hkey,
                value.as_ptr(),
                null_mut(),
                null_mut(),
                null_mut(),
                &mut size,
            );
            RegCloseKey(hkey);
            status == 0 && size > 0
        }
    }

    pub fn set_autostart(enable: bool) -> Result<(), String> {
        let subkey = wide(RUN_SUBKEY);
        let value = wide(RUN_VALUE);
        unsafe {
            let mut hkey = null_mut();
            let open = RegOpenKeyExW(
                HKEY_CURRENT_USER,
                subkey.as_ptr(),
                0,
                KEY_SET_VALUE,
                &mut hkey,
            );
            if open != 0 {
                return Err(format!("RegOpenKeyExW failed ({open})"));
            }

            let res = if enable {
                let exe = std::env::current_exe()
                    .map_err(|e| format!("current_exe failed: {e}"))?;
                let cmd = format!("\"{}\"", exe.display());
                let cmd_wide = wide(&cmd);
                let bytes = (cmd_wide.len() * std::mem::size_of::<u16>()) as u32;
                let st = RegSetValueExW(
                    hkey,
                    value.as_ptr(),
                    0,
                    REG_SZ,
                    cmd_wide.as_ptr() as *const u8,
                    bytes,
                );
                if st == 0 {
                    info!(exe = %exe.display(), "Start with Windows enabled");
                    Ok(())
                } else {
                    Err(format!("RegSetValueExW failed ({st})"))
                }
            } else {
                let st = RegDeleteValueW(hkey, value.as_ptr());
                // ERROR_FILE_NOT_FOUND (2) is fine when already disabled
                if st == 0 || st == 2 {
                    info!("Start with Windows disabled");
                    Ok(())
                } else {
                    Err(format!("RegDeleteValueW failed ({st})"))
                }
            };

            RegCloseKey(hkey);
            res
        }
    }

    pub struct TrayHandle {
        thread: Option<std::thread::JoinHandle<()>>,
    }

    impl TrayHandle {
        pub fn stop(mut self) {
            let raw = TRAY_HWND.load(Ordering::SeqCst);
            if raw != 0 {
                unsafe {
                    PostMessageW(raw as HWND, WM_CLOSE, 0, 0);
                }
            }
            if let Some(t) = self.thread.take() {
                let _ = t.join();
            }
        }
    }

    pub fn spawn_tray(
        port: u16,
        wifi_code: Option<String>,
        shutdown_tx: watch::Sender<bool>,
    ) -> TrayHandle {
        let _ = TRAY_STATE.set(TrayShared {
            port,
            wifi_code,
            shutdown_tx,
        });
        let thread = std::thread::Builder::new()
            .name("rustpanel-tray".into())
            .spawn(move || run_tray_loop(port))
            .ok();
        TrayHandle { thread }
    }

    fn run_tray_loop(port: u16) {
        unsafe {
            let hinstance = GetModuleHandleW(null());
            let class_name = wide("RustPanelTrayWindow");

            let wc = WNDCLASSW {
                style: 0,
                lpfnWndProc: Some(wnd_proc),
                cbClsExtra: 0,
                cbWndExtra: 0,
                hInstance: hinstance,
                hIcon: null_mut(),
                hCursor: null_mut(),
                hbrBackground: null_mut(),
                lpszMenuName: null(),
                lpszClassName: class_name.as_ptr(),
            };
            RegisterClassW(&wc);

            let hwnd = CreateWindowExW(
                0,
                class_name.as_ptr(),
                wide("RustPanel").as_ptr(),
                WS_OVERLAPPEDWINDOW,
                0,
                0,
                0,
                0,
                null_mut(),
                null_mut(),
                hinstance,
                null(),
            );
            if hwnd.is_null() {
                warn!("failed to create hidden tray window");
                return;
            }
            TRAY_HWND.store(hwnd as isize, Ordering::SeqCst);

            let (hicon, owns_icon) = match create_panel_icon() {
                Some(icon) => (icon, true),
                None => (LoadIconW(null_mut(), IDI_APPLICATION), false),
            };

            let mut nid: NOTIFYICONDATAW = std::mem::zeroed();
            nid.cbSize = std::mem::size_of::<NOTIFYICONDATAW>() as u32;
            nid.hWnd = hwnd;
            nid.uID = TRAY_UID;
            nid.uFlags = NIF_MESSAGE | NIF_ICON | NIF_TIP;
            nid.uCallbackMessage = WM_TRAYICON;
            nid.hIcon = hicon;

            let tip = format!("RustPanel — USB Monitor (127.0.0.1:{port})");
            let tip_wide = wide(&tip);
            let copy_len = tip_wide.len().min(nid.szTip.len() - 1);
            nid.szTip[..copy_len].copy_from_slice(&tip_wide[..copy_len]);

            Shell_NotifyIconW(NIM_ADD, &nid);

            let mut msg: MSG = std::mem::zeroed();
            while GetMessageW(&mut msg, null_mut(), 0, 0) > 0 {
                TranslateMessage(&msg);
                DispatchMessageW(&msg);
            }

            Shell_NotifyIconW(NIM_DELETE, &nid);
            if owns_icon && !hicon.is_null() {
                DestroyIcon(hicon);
            }
            TRAY_HWND.store(0, Ordering::SeqCst);
        }
    }

    unsafe extern "system" fn wnd_proc(
        hwnd: HWND,
        msg: u32,
        wparam: WPARAM,
        lparam: LPARAM,
    ) -> LRESULT {
        match msg {
            WM_TRAYICON => {
                let event = (lparam & 0xFFFF) as u32;
                if event == WM_RBUTTONUP || event == WM_LBUTTONUP {
                    show_context_menu(hwnd);
                }
                0
            }
            WM_COMMAND => {
                let id = wparam & 0xFFFF;
                match id {
                    IDM_WIFI_INFO => {
                        if let Some(st) = TRAY_STATE.get() {
                            let ip = crate::wifi::detect_local_ipv4()
                                .unwrap_or_else(|| "Not connected to Wi-Fi".to_string());
                            let code = st.wifi_code.as_deref().unwrap_or("(USB-only mode)");
                            let body = format!(
                                "Local Wi-Fi Connection (Private LAN Only)\n\n\
                                 PC IP Address : {ip}\n\
                                 Port          : {}\n\
                                 Pair Code     : {code}\n\n\
                                 Enter these in RustPanel Android -> Wi-Fi settings.\n\
                                 (Allow Windows Firewall on Private networks if prompted.)",
                                st.port
                            );
                            MessageBoxW(
                                hwnd,
                                wide(&body).as_ptr(),
                                wide("RustPanel — Local Wi-Fi Info").as_ptr(),
                                MB_OK | MB_ICONINFORMATION,
                            );
                        }
                    }
                    IDM_AUTOSTART => {
                        let next = !is_autostart_enabled();
                        if let Err(e) = set_autostart(next) {
                            warn!(error = %e, "failed to toggle Start with Windows");
                        }
                    }
                    IDM_EXIT => {
                        if let Some(st) = TRAY_STATE.get() {
                            let _ = st.shutdown_tx.send(true);
                        }
                        DestroyWindow(hwnd);
                    }
                    _ => {}
                }
                0
            }
            WM_CLOSE => {
                DestroyWindow(hwnd);
                0
            }
            WM_ENDSESSION => {
                if wparam != 0 {
                    if let Some(st) = TRAY_STATE.get() {
                        let _ = st.shutdown_tx.send(true);
                    }
                }
                0
            }
            WM_DESTROY => {
                PostQuitMessage(0);
                0
            }
            _ => DefWindowProcW(hwnd, msg, wparam, lparam),
        }
    }

    unsafe fn show_context_menu(hwnd: HWND) {
        let menu = CreatePopupMenu();
        if menu.is_null() {
            return;
        }
        let port = TRAY_STATE.get().map(|s| s.port).unwrap_or(18765);
        let ip_hint = crate::wifi::detect_local_ipv4()
            .map(|ip| format!("RustPanel ({ip}:{port})"))
            .unwrap_or_else(|| format!("RustPanel (127.0.0.1:{port})"));
        let status_label = wide(&ip_hint);
        let wifi_label = wide("Show Wi-Fi Pair Info...");
        let autostart_label = wide("Start with Windows");
        let exit_label = wide("Exit");

        let autostart_flags = MF_STRING
            | if is_autostart_enabled() {
                MF_CHECKED
            } else {
                MF_UNCHECKED
            };

        AppendMenuW(menu, MF_STRING | MF_GRAYED, IDM_STATUS, status_label.as_ptr());
        AppendMenuW(menu, MF_SEPARATOR, 0, null());
        AppendMenuW(menu, MF_STRING, IDM_WIFI_INFO, wifi_label.as_ptr());
        AppendMenuW(menu, autostart_flags, IDM_AUTOSTART, autostart_label.as_ptr());
        AppendMenuW(menu, MF_SEPARATOR, 0, null());
        AppendMenuW(menu, MF_STRING, IDM_EXIT, exit_label.as_ptr());

        let mut pt = POINT { x: 0, y: 0 };
        GetCursorPos(&mut pt);
        SetForegroundWindow(hwnd);
        TrackPopupMenu(
            menu,
            TPM_LEFTALIGN | TPM_BOTTOMALIGN | TPM_RIGHTBUTTON,
            pt.x,
            pt.y,
            0,
            hwnd,
            null(),
        );
        PostMessageW(hwnd, WM_NULL, 0, 0);
        DestroyMenu(menu);
    }

    /// Creates a crisp 16x16 OLED-dark + cyan sparkline icon matching the Android app icon.
    unsafe fn create_panel_icon() -> Option<HICON> {
        const SIZE: usize = 16;
        let mut pixels = vec![0u8; SIZE * SIZE * 4]; // BGRA

        let mut set_px = |x: usize, y: usize, r: u8, g: u8, b: u8, a: u8| {
            if x < SIZE && y < SIZE {
                let i = (y * SIZE + x) * 4;
                pixels[i] = b;
                pixels[i + 1] = g;
                pixels[i + 2] = r;
                pixels[i + 3] = a;
            }
        };

        // Pure black background (#000000) with subtle Swiss hairline border (#303030)
        for y in 0..SIZE {
            for x in 0..SIZE {
                let border = x == 0 || x == SIZE - 1 || y == 0 || y == SIZE - 1;
                if border {
                    set_px(x, y, 0x3A, 0x3A, 0x3A, 0xFF);
                } else {
                    set_px(x, y, 0x00, 0x00, 0x00, 0xFF);
                }
            }
        }

        // Paytech Crimson status dot top-left (#D92D2D)
        for &(x, y) in &[(3, 3), (4, 3), (3, 4), (4, 4)] {
            set_px(x, y, 0xD9, 0x2D, 0x2D, 0xFF);
        }

        // Crisp paper-white waveform (#F4F4F4)
        let wave = [
            (2, 11), (3, 10), (4, 9), (5, 10), (6, 11), (7, 9), (8, 7), (9, 6), (10, 8), (11, 9),
            (12, 7), (13, 6),
        ];
        for &(x, y) in &wave {
            set_px(x, y, 0xF4, 0xF4, 0xF4, 0xFF);
        }

        let color_bmp = CreateBitmap(SIZE as i32, SIZE as i32, 1, 32, pixels.as_ptr() as *const _);
        if color_bmp.is_null() {
            return None;
        }
        let mask_bytes = vec![0u8; SIZE * 2]; // 1bpp all-zero mask (alpha comes from 32bpp bitmap)
        let mask_bmp = CreateBitmap(SIZE as i32, SIZE as i32, 1, 1, mask_bytes.as_ptr() as *const _);
        if mask_bmp.is_null() {
            DeleteObject(color_bmp);
            return None;
        }

        let info = ICONINFO {
            fIcon: 1,
            xHotspot: 0,
            yHotspot: 0,
            hbmMask: mask_bmp,
            hbmColor: color_bmp,
        };
        let icon = CreateIconIndirect(&info);
        DeleteObject(color_bmp);
        DeleteObject(mask_bmp);
        if icon.is_null() {
            None
        } else {
            Some(icon)
        }
    }

    fn wide(s: &str) -> Vec<u16> {
        OsStr::new(s).encode_wide().chain(Some(0)).collect()
    }
}

#[cfg(windows)]
pub use win::{acquire_single_instance, is_autostart_enabled, set_autostart, spawn_tray};

#[cfg(not(windows))]
mod stub {
    use tokio::sync::watch;

    pub struct SingleInstanceGuard;
    pub struct TrayHandle;

    impl TrayHandle {
        pub fn stop(self) {}
    }

    pub fn acquire_single_instance() -> Option<SingleInstanceGuard> {
        Some(SingleInstanceGuard)
    }

    pub fn is_autostart_enabled() -> bool {
        false
    }

    pub fn set_autostart(_enable: bool) -> Result<(), String> {
        Ok(())
    }

    pub fn spawn_tray(
        _port: u16,
        _wifi_code: Option<String>,
        _shutdown_tx: watch::Sender<bool>,
    ) -> TrayHandle {
        TrayHandle
    }
}

#[cfg(not(windows))]
pub use stub::{acquire_single_instance, is_autostart_enabled, set_autostart, spawn_tray};
