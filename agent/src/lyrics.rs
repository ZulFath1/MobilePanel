use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::process::Stdio;
use std::sync::{Arc, Mutex};
use std::time::Duration;
use tokio::process::Command;
use tracing::debug;

#[cfg(windows)]
const CREATE_NO_WINDOW: u32 = 0x0800_0000;

const MAX_CACHE_ENTRIES: usize = 64;
const MAX_LYRIC_LINES: usize = 220;

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct LyricLine {
    pub time_ms: Option<u64>,
    pub text: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct LyricsInfo {
    pub track_key: String,
    pub synced: bool,
    pub lines: Vec<LyricLine>,
}

#[derive(Clone, Default)]
pub struct LyricsService {
    inner: Arc<Mutex<LyricsCache>>,
}

#[derive(Default)]
struct LyricsCache {
    /// track_key -> Some(LyricsInfo) if found, None if looked up and not found
    entries: HashMap<String, Option<LyricsInfo>>,
    in_flight: Option<String>,
}

impl LyricsService {
    /// Returns cached lyrics for `(title, artist)` immediately, or triggers a single background fetch.
    pub fn get_or_fetch(&self, title: &str, artist: &str, duration_ms: Option<u64>) -> Option<LyricsInfo> {
        let clean_title = clean_track_title(title);
        let clean_artist = artist.trim();
        if clean_title.is_empty() {
            return None;
        }
        let key = format!(
            "{}|{}",
            clean_title.to_ascii_lowercase(),
            clean_artist.to_ascii_lowercase()
        );

        let should_spawn = {
            let Ok(mut guard) = self.inner.lock() else {
                return None;
            };
            if let Some(cached) = guard.entries.get(&key) {
                return cached.clone();
            }
            if guard.in_flight.as_deref() == Some(key.as_str()) {
                return None;
            }
            guard.in_flight = Some(key.clone());
            true
        };

        if should_spawn {
            let inner = self.inner.clone();
            let t = clean_title.to_string();
            let a = clean_artist.to_string();
            let k = key.clone();
            tokio::spawn(async move {
                let fetched = fetch_lrclib(&t, &a, duration_ms, &k).await;
                if let Ok(mut guard) = inner.lock() {
                    if guard.entries.len() >= MAX_CACHE_ENTRIES {
                        guard.entries.clear();
                    }
                    guard.entries.insert(k.clone(), fetched);
                    if guard.in_flight.as_deref() == Some(k.as_str()) {
                        guard.in_flight = None;
                    }
                }
            });
        }
        None
    }
}

#[derive(Deserialize)]
struct LrcLibItem {
    #[serde(rename = "syncedLyrics")]
    synced_lyrics: Option<String>,
    #[serde(rename = "plainLyrics")]
    plain_lyrics: Option<String>,
}

async fn fetch_lrclib(
    title: &str,
    artist: &str,
    duration_ms: Option<u64>,
    key: &str,
) -> Option<LyricsInfo> {
    // 1. Exact lookup when artist is known
    if !artist.is_empty() {
        let mut args = vec![
            "-fsSL".to_string(),
            "--max-time".to_string(),
            "5".to_string(),
            "-A".to_string(),
            "RustPanel/0.6 (local-desktop-panel)".to_string(),
            "--get".to_string(),
            "https://lrclib.net/api/get".to_string(),
            "--data-urlencode".to_string(),
            format!("track_name={title}"),
            "--data-urlencode".to_string(),
            format!("artist_name={artist}"),
        ];
        if let Some(dur) = duration_ms.filter(|d| *d > 5_000 && *d < 3_600_000) {
            args.push("--data-urlencode".to_string());
            args.push(format!("duration={}", dur / 1000));
        }
        if let Some(body) = run_curl(&args).await {
            if let Ok(item) = serde_json::from_str::<LrcLibItem>(&body) {
                if let Some(info) = build_lyrics_info(key, item) {
                    debug!(track = %title, synced = info.synced, lines = info.lines.len(), "lyrics fetched (exact)");
                    return Some(info);
                }
            }
        }
    }

    // 2. Fallback search (works great for YouTube / browser titles)
    let query = if artist.is_empty() {
        title.to_string()
    } else {
        format!("{title} {artist}")
    };
    let args = vec![
        "-fsSL".to_string(),
        "--max-time".to_string(),
        "5".to_string(),
        "-A".to_string(),
        "RustPanel/0.6 (local-desktop-panel)".to_string(),
        "--get".to_string(),
        "https://lrclib.net/api/search".to_string(),
        "--data-urlencode".to_string(),
        format!("q={query}"),
    ];
    let body = run_curl(&args).await?;
    let items: Vec<LrcLibItem> = serde_json::from_str(&body).ok()?;
    // Prefer an item that has synced lyrics
    if let Some(synced_item) = items.iter().find(|i| i.synced_lyrics.as_deref().is_some_and(|s| !s.trim().is_empty())) {
        if let Some(info) = build_lyrics_info(
            key,
            LrcLibItem {
                synced_lyrics: synced_item.synced_lyrics.clone(),
                plain_lyrics: synced_item.plain_lyrics.clone(),
            },
        ) {
            debug!(track = %title, synced = info.synced, lines = info.lines.len(), "lyrics fetched (search synced)");
            return Some(info);
        }
    }
    for item in items {
        if let Some(info) = build_lyrics_info(key, item) {
            debug!(track = %title, synced = info.synced, lines = info.lines.len(), "lyrics fetched (search plain)");
            return Some(info);
        }
    }
    None
}

async fn run_curl(args: &[String]) -> Option<String> {
    let exe = if cfg!(windows) { "curl.exe" } else { "curl" };
    let mut cmd = Command::new(exe);
    cmd.args(args)
        .stdin(Stdio::null())
        .stdout(Stdio::piped())
        .stderr(Stdio::null());
    #[cfg(windows)]
    cmd.creation_flags(CREATE_NO_WINDOW);

    let output = tokio::time::timeout(Duration::from_secs(6), cmd.output())
        .await
        .ok()?
        .ok()?;
    if !output.status.success() {
        return None;
    }
    String::from_utf8(output.stdout).ok()
}

fn build_lyrics_info(key: &str, item: LrcLibItem) -> Option<LyricsInfo> {
    if let Some(raw_lrc) = item.synced_lyrics.as_deref() {
        let lines = parse_lrc(raw_lrc);
        if !lines.is_empty() {
            return Some(LyricsInfo {
                track_key: key.to_string(),
                synced: true,
                lines,
            });
        }
    }
    if let Some(plain) = item.plain_lyrics.as_deref() {
        let lines: Vec<LyricLine> = plain
            .lines()
            .map(str::trim)
            .filter(|l| !l.is_empty())
            .take(MAX_LYRIC_LINES)
            .map(|l| LyricLine {
                time_ms: None,
                text: l.to_string(),
            })
            .collect();
        if !lines.is_empty() {
            return Some(LyricsInfo {
                track_key: key.to_string(),
                synced: false,
                lines,
            });
        }
    }
    None
}

/// Parses standard LRC timestamps like `[01:23.45] Some lyric line` (including multiple tags per line).
pub fn parse_lrc(raw: &str) -> Vec<LyricLine> {
    let mut out = Vec::new();
    for line in raw.lines() {
        let mut rest = line.trim();
        let mut timestamps = Vec::new();
        while rest.starts_with('[') {
            let Some(end) = rest.find(']') else {
                break;
            };
            let tag = &rest[1..end];
            if let Some(ms) = parse_lrc_timestamp(tag) {
                timestamps.push(ms);
            }
            rest = rest[end + 1..].trim_start();
        }
        let text = rest.trim();
        if timestamps.is_empty() || text.is_empty() {
            continue;
        }
        for ts in timestamps {
            out.push(LyricLine {
                time_ms: Some(ts),
                text: text.to_string(),
            });
        }
    }
    out.sort_by_key(|l| l.time_ms.unwrap_or(0));
    out.truncate(MAX_LYRIC_LINES);
    out
}

fn parse_lrc_timestamp(tag: &str) -> Option<u64> {
    let (mm, ss_part) = tag.split_once(':')?;
    let mins: u64 = mm.trim().parse().ok()?;
    let (ss, frac_ms) = if let Some((s, frac)) = ss_part.split_once('.') {
        let secs: u64 = s.trim().parse().ok()?;
        let frac_clean = frac.trim();
        let ms: u64 = match frac_clean.len() {
            0 => 0,
            1 => frac_clean.parse::<u64>().ok()? * 100,
            2 => frac_clean.parse::<u64>().ok()? * 10,
            _ => frac_clean[..3].parse::<u64>().ok()?,
        };
        (secs, ms)
    } else {
        (ss_part.trim().parse().ok()?, 0)
    };
    Some(mins * 60_000 + ss * 1_000 + frac_ms)
}

/// Strips common YouTube / video noise suffixes so lyrics lookup succeeds for browser tabs too.
pub fn clean_track_title(raw: &str) -> &str {
    let s = raw.trim();
    for marker in [
        " (Official Video)",
        " (Official Music Video)",
        " [Official Video]",
        " [Official Music Video]",
        " (Official Audio)",
        " (Lyric Video)",
        " (Lyrics)",
        " - YouTube",
    ] {
        if let Some(idx) = s.to_ascii_lowercase().find(&marker.to_ascii_lowercase()) {
            return s[..idx].trim();
        }
    }
    s
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_synced_lrc_lines() {
        let sample = "[ti:Test]\n[00:12.40] First line\n[01:05.5] Second line\n[00:05.00] Intro\n";
        let lines = parse_lrc(sample);
        assert_eq!(lines.len(), 3);
        assert_eq!(lines[0].time_ms, Some(5_000));
        assert_eq!(lines[0].text, "Intro");
        assert_eq!(lines[1].time_ms, Some(12_400));
        assert_eq!(lines[2].time_ms, Some(65_500));
    }

    #[test]
    fn cleans_youtube_video_title_suffixes() {
        assert_eq!(
            clean_track_title("Midnight City (Official Video) - YouTube"),
            "Midnight City"
        );
    }
}
