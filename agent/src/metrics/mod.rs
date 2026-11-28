pub mod gpu;

use crate::media::{self, AudioInfo, MediaInfo};
use gpu::{GpuCollector, GpuInfo};
use serde::{Deserialize, Serialize};
use std::time::{Instant, SystemTime, UNIX_EPOCH};
use sysinfo::{Disks, Networks, System};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct MetricsSnapshot {
    pub ts: u64,
    pub host: HostInfo,
    pub cpu: CpuInfo,
    pub memory: MemoryInfo,
    pub gpus: Vec<GpuInfo>,
    pub disks: Vec<DiskInfo>,
    pub network: NetworkInfo,
    pub audio: Option<AudioInfo>,
    pub media: Option<MediaInfo>,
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

pub struct MetricsCollector {
    sys: System,
    disks: Disks,
    networks: Networks,
    gpu: GpuCollector,
    host_name: String,
    os_name: String,
    last_sample: Instant,
}

impl MetricsCollector {
    pub async fn new() -> Self {
        let mut sys = System::new_all();
        sys.refresh_cpu_all();
        sys.refresh_memory();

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
        self.disks.refresh(true);
        self.networks.refresh(true);

        let cpus = self.sys.cpus();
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
        let cores_pct: Vec<f32> = cpus
            .iter()
            .map(|c| round1(c.cpu_usage()))
            .collect();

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
        let (audio, media) = tokio::task::spawn_blocking(|| (media::read_audio(), media::read_media()))
            .await
            .unwrap_or((None, None));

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
            audio,
            media,
        }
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

    #[tokio::test]
    async fn collects_live_snapshot_json() {
        let mut collector = MetricsCollector::new().await;
        tokio::time::sleep(std::time::Duration::from_millis(250)).await;
        let snap = collector.collect().await;

        assert!(snap.ts > 0);
        assert!(!snap.host.name.is_empty());
        assert!(!snap.cpu.cores_pct.is_empty());
        assert!(snap.memory.total_bytes > 0);

        let json = serde_json::to_string(&snap).expect("snapshot must serialize to JSON");
        let parsed: serde_json::Value = serde_json::from_str(&json).expect("valid JSON");
        assert!(parsed.get("cpu").is_some());
        assert!(parsed.get("memory").is_some());
        assert!(parsed.get("gpus").is_some());
        assert!(parsed.get("disks").is_some());
        assert!(parsed.get("network").is_some());
        println!("LIVE_SNAPSHOT_SAMPLE: {json}");
    }
}
