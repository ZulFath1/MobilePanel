use serde::{Deserialize, Serialize};
use std::process::Stdio;
use std::time::Duration;
use tokio::process::Command;

#[cfg(windows)]
const CREATE_NO_WINDOW: u32 = 0x0800_0000;

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct GpuInfo {
    pub name: String,
    pub usage_pct: Option<f32>,
    pub vram_used_mb: Option<u64>,
    pub vram_total_mb: Option<u64>,
    pub temp_c: Option<f32>,
    pub power_w: Option<f32>,
}

enum GpuBackend {
    NvidiaSmi,
    StaticFallback(Vec<GpuInfo>),
}

pub struct GpuCollector {
    backend: GpuBackend,
}

impl GpuCollector {
    pub async fn detect() -> Self {
        if let Some(gpus) = query_nvidia_smi().await {
            if !gpus.is_empty() {
                return Self {
                    backend: GpuBackend::NvidiaSmi,
                };
            }
        }
        let fallback = query_static_fallback().await;
        Self {
            backend: GpuBackend::StaticFallback(fallback),
        }
    }

    pub async fn collect(&self) -> Vec<GpuInfo> {
        match &self.backend {
            GpuBackend::NvidiaSmi => query_nvidia_smi().await.unwrap_or_default(),
            GpuBackend::StaticFallback(gpus) => gpus.clone(),
        }
    }
}

async fn query_nvidia_smi() -> Option<Vec<GpuInfo>> {
    let mut cmd = Command::new("nvidia-smi");
    cmd.args([
        "--query-gpu=name,utilization.gpu,memory.used,memory.total,temperature.gpu,power.draw",
        "--format=csv,noheader,nounits",
    ])
    .stdin(Stdio::null())
    .stdout(Stdio::piped())
    .stderr(Stdio::null());

    #[cfg(windows)]
    cmd.creation_flags(CREATE_NO_WINDOW);

    let output = tokio::time::timeout(Duration::from_millis(1500), cmd.output())
        .await
        .ok()?
        .ok()?;
    if !output.status.success() {
        return None;
    }
    let text = String::from_utf8_lossy(&output.stdout);
    Some(parse_nvidia_smi_csv(&text))
}

pub fn parse_nvidia_smi_csv(csv: &str) -> Vec<GpuInfo> {
    let mut result = Vec::new();
    for line in csv.lines() {
        let trimmed = line.trim();
        if trimmed.is_empty() {
            continue;
        }
        let cols: Vec<&str> = trimmed.split(',').map(|s| s.trim()).collect();
        if cols.len() < 6 {
            continue;
        }
        result.push(GpuInfo {
            name: cols[0].to_string(),
            usage_pct: parse_opt_f32(cols[1]),
            vram_used_mb: parse_opt_u64(cols[2]),
            vram_total_mb: parse_opt_u64(cols[3]),
            temp_c: parse_opt_f32(cols[4]),
            power_w: parse_opt_f32(cols[5]),
        });
    }
    result
}

fn parse_opt_f32(s: &str) -> Option<f32> {
    if s.is_empty() || s.contains("N/A") {
        return None;
    }
    s.parse::<f32>().ok().filter(|v| v.is_finite())
}

fn parse_opt_u64(s: &str) -> Option<u64> {
    if s.is_empty() || s.contains("N/A") {
        return None;
    }
    s.parse::<f64>()
        .ok()
        .filter(|v| v.is_finite() && *v >= 0.0)
        .map(|v| v.round() as u64)
}

#[cfg(windows)]
async fn query_static_fallback() -> Vec<GpuInfo> {
    let mut cmd = Command::new("powershell");
    cmd.args([
        "-NoProfile",
        "-NonInteractive",
        "-Command",
        "Get-CimInstance Win32_VideoController | ForEach-Object { \"$($_.Name)|$($_.AdapterRAM)\" }",
    ])
    .stdin(Stdio::null())
    .stdout(Stdio::piped())
    .stderr(Stdio::null())
    .creation_flags(CREATE_NO_WINDOW);

    let Ok(Ok(output)) = tokio::time::timeout(Duration::from_secs(3), cmd.output()).await else {
        return Vec::new();
    };
    if !output.status.success() {
        return Vec::new();
    }
    let text = String::from_utf8_lossy(&output.stdout);
    let mut gpus = Vec::new();
    for line in text.lines() {
        let trimmed = line.trim();
        if trimmed.is_empty() {
            continue;
        }
        let mut parts = trimmed.splitn(2, '|');
        let name = parts.next().unwrap_or("").trim();
        if name.is_empty() {
            continue;
        }
        let ram_bytes = parts.next().and_then(|s| s.trim().parse::<u64>().ok());
        let vram_total_mb = ram_bytes
            .filter(|b| *b > 0)
            .map(|b| b / (1024 * 1024));
        gpus.push(GpuInfo {
            name: name.to_string(),
            usage_pct: None,
            vram_used_mb: None,
            vram_total_mb,
            temp_c: None,
            power_w: None,
        });
    }
    gpus
}

#[cfg(not(windows))]
async fn query_static_fallback() -> Vec<GpuInfo> {
    Vec::new()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_nvidia_smi_output() {
        let csv = "NVIDIA GeForce RTX 3070, 42, 3120, 8192, 56, 112.45\n\
                   NVIDIA Quadro P400, 5, 128, 2048, 39, [N/A]\n";
        let gpus = parse_nvidia_smi_csv(csv);
        assert_eq!(gpus.len(), 2);
        assert_eq!(gpus[0].name, "NVIDIA GeForce RTX 3070");
        assert_eq!(gpus[0].usage_pct, Some(42.0));
        assert_eq!(gpus[0].vram_used_mb, Some(3120));
        assert_eq!(gpus[0].vram_total_mb, Some(8192));
        assert_eq!(gpus[0].temp_c, Some(56.0));
        assert_eq!(gpus[0].power_w, Some(112.45));
        assert_eq!(gpus[1].power_w, None);
    }
}
