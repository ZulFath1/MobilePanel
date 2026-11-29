pub mod gpu;
pub mod power;

use crate::deck::{self, ClipboardInfo, ClipboardTracker, PowerTimerInfo};
use crate::lyrics::{LyricsInfo, LyricsService};
use crate::media::{self, AudioInfo, AudioSessionInfo, MediaInfo};
use gpu::{GpuCollector, GpuInfo};
use power::BatteryInfo;
use serde::{Deserialize, Serialize};
use std::time::{Instant, SystemTime, UNIX_EPOCH};
use sysinfo::{Disks, Networks, Pid, ProcessesToUpdate, System};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct MetricsSnapshot {
    pub ts: u64,
    pub host: HostInfo,
    pub cpu: CpuInfo,
    pub memory: MemoryInfo,
    pub gpus: Vec<GpuInfo>,
    pub disks: Vec<DiskInfo>,
    pub network: NetworkInfo,
    pub battery: Option<BatteryInfo>,
    pub top_processes: Vec<ProcessInfo>,
    pub audio: Option<AudioInfo>,
    pub audio_sessions: Vec<AudioSessionInfo>,
    pub media: Option<MediaInfo>,
    pub lyrics: Option<LyricsInfo>,
    pub clipboard: Option<ClipboardInfo>,
    pub brightness_pct: Option<u8>,
    pub power_timer: Option<PowerTimerInfo>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct HostInfo {
    pub name: String,
    pub os: String,
    pub uptime_secs: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CpuInfo {
    pub brand: String,
    pub usage_pct: f32,
    pub freq_mhz: u64,
    pub cores_pct: Vec<f32>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct MemoryInfo {
    pub used_bytes: u64,
    pub total_bytes: u64,
    pub swap_used_bytes: u64,
    pub swap_total_bytes: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DiskInfo {
    pub name: String,
    pub used_bytes: u64,
    pub total_bytes: u64,
    pub read_bps: u64,
    pub write_bps: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct NetworkInfo {
    pub rx_bps: u64,
    pub tx_bps: u64,
    pub rx_total_bytes: u64,
    pub tx_total_bytes: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ProcessInfo {
    pub pid: u32,
    pub name: String,
    pub cpu_pct: f32,
    pub memory_bytes: u64,
    pub killable: bool,
}

pub fn is_protected_process(pid: u32, name: &str) -> bool {
    if pid <= 4 || pid == std::process::id() {
        return true;
    }
    let lower = name.to_ascii_lowercase();
    matches!(
        lower.as_str(),
        "system"
            | "system idle process"
            | "registry"
            | "memory compression"
            | "smss.exe"
            | "csrss.exe"
            | "wininit.exe"
            | "services.exe"
            | "lsass.exe"
            | "svchost.exe"
            | "winlogon.exe"
            | "dwm.exe"
            | "explorer.exe"
            | "fontdrvhost.exe"
            | "rustpanel-agent.exe"
            | "rustpanel-agent"
    )
}

pub fn kill_process_safe(pid: u32) -> Result<(), String> {
    let mut sys = System::new();
    let target = Pid::from_u32(pid);
    sys.refresh_processes(ProcessesToUpdate::Some(&[target]), true);
    let proc = sys
        .process(target)
        .ok_or_else(|| format!("process {pid} not found"))?;
    let name = proc.name().to_string_lossy().to_string();
    if is_protected_process(pid, &name) {
        return Err(format!("refused to terminate protected process: {name} ({pid})"));
    }
    if proc.kill() {
        Ok(())
    } else {
        Err(format!("failed to terminate {name} ({pid})"))
    }
}

pub struct MetricsCollector {
    sys: System,
    disks: Disks,
    networks: Networks,
    gpu: GpuCollector,
    lyrics: LyricsService,
    clipboard: ClipboardTracker,
    host_name: String,
    os_name: String,
    last_sample: Instant,
}

impl MetricsCollector {
    pub async fn new() -> Self {
        let mut sys = System::new_all();
        sys.refresh_cpu_all();
        sys.refresh_memory();
        sys.refresh_processes(ProcessesToUpdate::All, true);

        let disks = Disks::new_with_refreshed_list();
        let networks = Networks::new_with_refreshed_list();
        let gpu = GpuCollector::detect().await;

        let host_name = System::host_name().unwrap_or_else(|| "PC".to_string());
        let os_name = System::long_os_version()
            .or_else(System::name)
            .unwrap_or_else(|| std::env::consts::OS.to_string());

        Self {
            sys,
            disks,
            networks,
            gpu,
            lyrics: LyricsService::default(),
            clipboard: ClipboardTracker::default(),
            host_name,
            os_name,
            last_sample: Instant::now(),
        }
    }

    pub async fn collect(&mut self) -> MetricsSnapshot {
        let now = Instant::now();
        let elapsed_secs = now.duration_since(self.last_sample).as_secs_f64().max(0.05);
        self.last_sample = now;

        self.sys.refresh_cpu_all();
        self.sys.refresh_memory();
        self.sys.refresh_processes(ProcessesToUpdate::All, true);
        self.disks.refresh(true);
        self.networks.refresh(true);

        let cpus = self.sys.cpus();
        let cpu_count = cpus.len().max(1) as f32;
        let brand = cpus
            .first()
            .map(|c| c.brand().trim().to_string())
            .filter(|b| !b.is_empty())
            .unwrap_or_else(|| "CPU".to_string());
        let freq_mhz = if cpus.is_empty() {
            0
        } else {
            cpus.iter().map(|c| c.frequency()).max().unwrap_or(0)
        };
        let cores_pct: Vec<f32> = cpus.iter().map(|c| round1(c.cpu_usage())).collect();

        let cpu = CpuInfo {
            brand,
            usage_pct: round1(self.sys.global_cpu_usage()),
            freq_mhz,
            cores_pct,
        };

        let memory = MemoryInfo {
            used_bytes: self.sys.used_memory(),
            total_bytes: self.sys.total_memory(),
            swap_used_bytes: self.sys.used_swap(),
            swap_total_bytes: self.sys.total_swap(),
        };

        // Top 5 heaviest processes (ranked by weighted CPU + RAM footprint)
        let total_mem_f = self.sys.total_memory().max(1) as f64;
        let mut procs: Vec<(f64, ProcessInfo)> = self
            .sys
            .processes()
            .values()
            .filter_map(|p| {
                let pid = p.pid().as_u32();
                if pid == 0 {
                    return None;
                }
                let name = p.name().to_string_lossy().to_string();
                if name.eq_ignore_ascii_case("System Idle Process") {
                    return None;
                }
                let norm_cpu = round1(p.cpu_usage() / cpu_count);
                let mem = p.memory();
                let mem_pct = (mem as f64 / total_mem_f) * 100.0;
                let score = (norm_cpu as f64) * 1.4 + mem_pct;
                let killable = !is_protected_process(pid, &name);
                Some((
                    score,
                    ProcessInfo {
                        pid,
                        name,
                        cpu_pct: norm_cpu,
                        memory_bytes: mem,
                        killable,
                    },
                ))
            })
            .collect();
        procs.sort_by(|a, b| b.0.total_cmp(&a.0));
        let top_processes: Vec<ProcessInfo> = procs.into_iter().take(5).map(|(_, p)| p).collect();

        let mut disks = Vec::new();
        for d in self.disks.list() {
            let total = d.total_space();
            if total == 0 {
                continue;
            }
            let available = d.available_space().min(total);
            let used = total.saturating_sub(available);
            let usage = d.usage();
            let mount = d.mount_point().to_string_lossy().to_string();
            let label = if mount.is_empty() {
                d.name().to_string_lossy().to_string()
            } else {
                mount
            };
            disks.push(DiskInfo {
                name: label,
                used_bytes: used,
                total_bytes: total,
                read_bps: (usage.read_bytes as f64 / elapsed_secs) as u64,
                write_bps: (usage.written_bytes as f64 / elapsed_secs) as u64,
            });
        }
        disks.sort_by(|a, b| a.name.cmp(&b.name));

        let mut rx_delta = 0u64;
        let mut tx_delta = 0u64;
        let mut rx_total = 0u64;
        let mut tx_total = 0u64;
        for (iface, data) in self.networks.list() {
            let lower = iface.to_ascii_lowercase();
            if lower.contains("loopback") || lower == "lo" {
                continue;
            }
            rx_delta = rx_delta.saturating_add(data.received());
            tx_delta = tx_delta.saturating_add(data.transmitted());
            rx_total = rx_total.saturating_add(data.total_received());
            tx_total = tx_total.saturating_add(data.total_transmitted());
        }

        let network = NetworkInfo {
            rx_bps: (rx_delta as f64 / elapsed_secs) as u64,
            tx_bps: (tx_delta as f64 / elapsed_secs) as u64,
            rx_total_bytes: rx_total,
            tx_total_bytes: tx_total,
        };

        let gpus = self.gpu.collect().await;
        let battery = power::read_battery();
        let (audio, mut audio_sessions, media) = tokio::task::spawn_blocking(|| {
            (
                media::read_audio(),
                media::read_audio_sessions(),
                media::read_media(),
            )
        })
        .await
        .unwrap_or((None, Vec::new(), None));

        // Resolve human-friendly app names for per-app volume mixer from already-refreshed sysinfo
        for sess in &mut audio_sessions {
            let raw = self
                .sys
                .process(Pid::from_u32(sess.pid))
                .map(|p| p.name().to_string_lossy().to_string())
                .unwrap_or_else(|| format!("App {}", sess.pid));
            sess.name = prettify_process_name(&raw);
        }

        let lyrics = media
            .as_ref()
            .and_then(|m| self.lyrics.get_or_fetch(&m.title, &m.artist, m.duration_ms));
        let clipboard = self.clipboard.snapshot();
        let brightness_pct = deck::cached_brightness();
        let power_timer = deck::poll_power_timer();

        let ts = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_millis() as u64)
            .unwrap_or(0);

        MetricsSnapshot {
            ts,
            host: HostInfo {
                name: self.host_name.clone(),
                os: self.os_name.clone(),
                uptime_secs: System::uptime(),
            },
            cpu,
            memory,
            gpus,
            disks,
            network,
            battery,
            top_processes,
            audio,
            audio_sessions,
            media,
            lyrics,
            clipboard,
            brightness_pct,
            power_timer,
        }
    }
}

fn prettify_process_name(raw: &str) -> String {
    let trimmed = raw
        .strip_suffix(".exe")
        .or_else(|| raw.strip_suffix(".EXE"))
        .unwrap_or(raw)
        .trim();
    if trimmed.is_empty() {
        return "App".to_string();
    }
    let mut chars = trimmed.chars();
    match chars.next() {
        Some(first) => first.to_uppercase().collect::<String>() + chars.as_str(),
        None => "App".to_string(),
    }
}

fn round1(v: f32) -> f32 {
    if !v.is_finite() {
        return 0.0;
    }
    (v.clamp(0.0, 100.0) * 10.0).round() / 10.0
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn protects_critical_windows_processes() {
        assert!(is_protected_process(4, "System"));
        assert!(is_protected_process(1234, "svchost.exe"));
        assert!(is_protected_process(2345, "explorer.exe"));
        assert!(is_protected_process(std::process::id(), "anything.exe"));
        assert!(!is_protected_process(99999, "notepad.exe"));
    }

    #[tokio::test]
    async fn collects_live_snapshot_json() {
        let mut collector = MetricsCollector::new().await;
        tokio::time::sleep(std::time::Duration::from_millis(250)).await;
        let snap = collector.collect().await;

        assert!(snap.ts > 0);
        assert!(!snap.host.name.is_empty());
        assert!(!snap.cpu.cores_pct.is_empty());
        assert!(snap.memory.total_bytes > 0);
        assert!(!snap.top_processes.is_empty());

        let json = serde_json::to_string(&snap).expect("snapshot must serialize to JSON");
        let parsed: serde_json::Value = serde_json::from_str(&json).expect("valid JSON");
        assert!(parsed.get("top_processes").is_some());
        println!("LIVE_SNAPSHOT_SAMPLE: {json}");
    }
}
