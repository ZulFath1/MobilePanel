# RustPanel

Panel monitor PC ringan, **100% non-web** (tanpa WebView/HTML/JS), dan **100% lokal** via kabel USB (`adb reverse`).

- **PC Agent (`agent/`):** Rust (`tokio`, `axum`, `sysinfo`) — binary tunggal ringan, hanya listen di `127.0.0.1:18765`, tanpa koneksi internet.
- **Android App (`android/`):** Kotlin + Jetpack Compose — tema OLED gelap, grafik Canvas real-time (CPU, GPU, RAM, Disk, Network), **hanya meminta izin `INTERNET`**.
- **Keamanan USB:** Token 32-byte acak milik aplikasi Android diekspos lewat `UsbTokenProvider` dengan `android.permission.DUMP` (hanya bisa dibaca `adb shell`, tidak bisa dibaca aplikasi lain di HP).

## Menjalankan PC Agent (Rust — Windows System Tray)

Langsung double-click `agent\target\release\rustpanel-agent.exe` (tidak ada jendela hitam PowerShell):
- Ikon **RustPanel** muncul di **System Tray** (pojok kanan bawah dekat jam).
- Klik kanan ikon untuk mencentang **Start with Windows** (otomatis jalan saat laptop dinyalakan) atau **Exit**.
- Log singkat tersimpan di `agent\target\release\rustpanel-agent.log` (tetap di drive `D:`).

Atau build ulang dari source:

```powershell
cd agent
cargo build --release
```

Opsi CLI:
- `--port 18765` — port loopback agent (default `18765`)
- `--interval-ms 1000` — interval pembaruan metrik dalam milidetik (default `1000`)
- `--adb-path <path>` — path manual ke `adb.exe` jika tidak ada di `PATH`
- `--enable-autostart` / `--disable-autostart` — nyalakan/matikan autostart Windows lalu keluar
- `--no-tray` — jalankan tanpa ikon System Tray
- `--no-auth` — nonaktifkan autentikasi token khusus untuk pengujian lokal (jangan dipakai harian)

## Membangun Aplikasi Android (Tanpa Android Studio)

Jalankan sekali untuk memasang JDK 17 portabel & Android Command-Line Tools ringan ke `D:\DevTools`:

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\setup-android-sdk.ps1
```

Lalu build APK kapan saja dengan:

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\build-android.ps1
```

Pasang APK ke HP lewat USB:

```powershell
& "D:\DevTools\android-sdk\platform-tools\adb.exe" install -r .\android\app\build\outputs\apk\debug\app-debug.apk
```

## Menghubungkan HP lewat USB

1. Aktifkan **Developer options → USB debugging** di HP Android.
2. Sambungkan HP ke PC dengan kabel data dan klik **Allow** pada dialog *Allow USB debugging*.
3. Jalankan `rustpanel-agent` di PC — agent otomatis menjalankan `adb reverse tcp:18765 tcp:18765` dan membaca token sesi aplikasi.
4. Buka aplikasi **RustPanel** di HP.

Lihat kontrak data JSON lengkap di [docs/protocol.md](docs/protocol.md).
