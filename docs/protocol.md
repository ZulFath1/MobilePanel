# RustPanel Protocol (`v1`)

Komunikasi antara **Rust Desktop Agent** (PC) dan **RustPanel Android App** (Kotlin + Jetpack Compose) berjalan 100% lokal lewat USB loopback tunnel (`adb reverse tcp:18765 tcp:18765`).

## 1. Endpoint & Autentikasi

- **Health check (lokal):** `GET http://127.0.0.1:18765/health` → `200 OK` (`{"status":"ok","version":"0.1.0"}`)
- **Metrics WebSocket:** `GET ws://127.0.0.1:18765/ws`
  - Header wajib (kecuali agent dijalankan dengan `--no-auth`):
    `Authorization: Bearer <32-byte-base64url-token>`
  - Token dibuat sekali oleh aplikasi Android (`UsbTokenStore`) dan dibaca oleh PC agent via:
    `adb -s <serial> shell content query --uri content://com.rustpanel.app.usb/token`
  - `UsbTokenProvider` diproteksi `android.permission.DUMP` sehingga hanya `adb shell` yang dapat membacanya.

## 2. Pesan Server → Client (`MetricsSnapshot`)

Server mengirim 1 frame teks JSON setiap interval (default `1000 ms`):

```json
{
  "ts": 1764309600000,
  "host": {
    "name": "DESKTOP-PC",
    "os": "Windows 11",
    "uptime_secs": 14520
  },
  "cpu": {
    "brand": "AMD Ryzen 7 5800X",
    "usage_pct": 23.4,
    "freq_mhz": 4200,
    "cores_pct": [18.2, 30.1, 12.0, 25.4]
  },
  "memory": {
    "used_bytes": 10737418240,
    "total_bytes": 34359738368,
    "swap_used_bytes": 536870912,
    "swap_total_bytes": 4294967296
  },
  "gpus": [
    {
      "name": "NVIDIA GeForce RTX 3070",
      "usage_pct": 41.0,
      "vram_used_mb": 3120,
      "vram_total_mb": 8192,
      "temp_c": 54.0,
      "power_w": 85.2
    }
  ],
  "disks": [
    {
      "name": "C:\\",
      "used_bytes": 214748364800,
      "total_bytes": 512110190592,
      "read_bps": 1048576,
      "write_bps": 524288
    }
  ],
  "network": {
    "rx_bps": 2457600,
    "tx_bps": 327680,
    "rx_total_bytes": 9876543210,
    "tx_total_bytes": 1234567890
  },
  "audio": {
    "volume_pct": 64,
    "muted": false,
    "mic_muted": false
  },
  "audio_sessions": [
    { "pid": 8420, "name": "Spotify", "volume_pct": 70, "muted": false, "active": true }
  ],
  "clipboard": {
    "seq": 128,
    "text": "https://example.com"
  },
  "brightness_pct": 65,
  "power_timer": {
    "action": "sleep",
    "remaining_secs": 1740
  },
  "battery": {
    "percent": 82,
    "plugged_in": true,
    "charging": true,
    "remaining_mins": null
  },
  "top_processes": [
    {
      "pid": 12340,
      "name": "chrome.exe",
      "cpu_pct": 6.4,
      "memory_bytes": 850000000,
      "killable": true
    }
  ],
  "media": {
    "title": "Midnight City",
    "artist": "M83",
    "playing": true,
    "app": "SPOTIFY",
    "position_ms": 42500,
    "duration_ms": 243000
  },
  "lyrics": {
    "track_key": "m83|midnight city",
    "synced": true,
    "instrumental": false,
    "lines": [
      { "time_ms": 14200, "text": "Waiting in a car" }
    ]
  }
}
```

## 3. Perintah Client → Server (`ClientCommand`)

Client dapat mengirim JSON teks melalui koneksi WebSocket terautentikasi yang sama:

- Kontrol media: `{"cmd":"media","action":"play_pause"}` (`play_pause` | `next` | `prev`)
- Atur volume master: `{"cmd":"volume","level":64}` (`0..100`)
- Toggle / set mute: `{"cmd":"mute","muted":null}` (`true`, `false`, atau `null` untuk toggle)
- Hentikan proses aman: `{"cmd":"kill_process","pid":12340}` (proses sistem Windows ditolak otomatis)
- Virtual Trackpad — gerak kursor relatif: `{"cmd":"mouse_move","dx":12,"dy":-6}` (`-400..400`)
- Virtual Trackpad — klik cepat: `{"cmd":"mouse_click","button":"left"}` (`left` | `right` | `middle`)
- Virtual Trackpad — tahan / lepas tombol (drag): `{"cmd":"mouse_button","button":"left","down":true}` (otomatis dilepas jika WebSocket terputus)
- Virtual Trackpad — scroll halus: `{"cmd":"mouse_scroll","dx":0,"dy":-120}` (`-1200..1200`)
- Remote Keyboard — ketik teks unicode: `{"cmd":"key_text","text":"halo"}`
- Remote Keyboard — tombol tunggal: `{"cmd":"key_press","key":"enter"}` (`enter`, `backspace`, `tab`, `esc`, `left`/`up`/`down`/`right`, `f1`..`f12`)
- Remote Keyboard — kombinasi shortcut: `{"cmd":"hotkey","keys":["ctrl","c"]}`
- Mini Stream Deck — aksi cepat: `{"cmd":"quick_action","action":"screenshot"}` (`screenshot`, `lock`, `mic_mute`, `desktop`, `alt_tab`, `task_view`, `undo`, `save`, `sleep`)
- Mini Stream Deck — buka aplikasi aman (whitelist): `{"cmd":"launch_app","app":"spotify"}`
- Per-App Volume Mixer: `{"cmd":"app_volume","pid":8420,"level":50}` & `{"cmd":"app_mute","pid":8420,"muted":null}`
- Clipboard Sync (HP → PC): `{"cmd":"clipboard_set","text":"halo","paste":true}`
- Brightness Laptop: `{"cmd":"brightness","level":70}` (`0..100`)
- PC Sleep / Shutdown Timer: `{"cmd":"power_timer","action":"sleep","minutes":30}` (`sleep` | `shutdown` | `cancel`)

### Field Opsional / Nullable
- `gpus[i].usage_pct`, `vram_used_mb`, `vram_total_mb`, `temp_c`, `power_w`: dapat bernilai `null` jika driver/sensor GPU tidak mengekspos angka tersebut (mis. GPU terintegrasi non-NVIDIA).
- `gpus`: array kosong `[]` jika tidak ada GPU yang terdeteksi.
