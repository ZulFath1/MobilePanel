package com.rustpanel.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable
data class MetricsSnapshot(
    val ts: Long = 0L,
    val host: HostInfo = HostInfo(),
    val cpu: CpuInfo = CpuInfo(),
    val memory: MemoryInfo = MemoryInfo(),
    val gpus: List<GpuInfo> = emptyList(),
    val disks: List<DiskInfo> = emptyList(),
    val network: NetworkInfo = NetworkInfo(),
    val battery: BatteryInfo? = null,
    @SerialName("top_processes") val topProcesses: List<ProcessInfo> = emptyList(),
    val audio: AudioInfo? = null,
    @SerialName("audio_sessions") val audioSessions: List<AudioSessionInfo> = emptyList(),
    val media: MediaInfo? = null,
    val lyrics: LyricsInfo? = null,
    val clipboard: ClipboardInfo? = null,
    @SerialName("brightness_pct") val brightnessPct: Int? = null,
    @SerialName("power_timer") val powerTimer: PowerTimerInfo? = null
)

@Serializable
data class HostInfo(
    val name: String = "PC",
    val os: String = "",
    @SerialName("uptime_secs") val uptimeSecs: Long = 0L
)

@Serializable
data class CpuInfo(
    val brand: String = "CPU",
    @SerialName("usage_pct") val usagePct: Float = 0f,
    @SerialName("freq_mhz") val freqMhz: Long = 0L,
    @SerialName("cores_pct") val coresPct: List<Float> = emptyList()
)

@Serializable
data class MemoryInfo(
    @SerialName("used_bytes") val usedBytes: Long = 0L,
    @SerialName("total_bytes") val totalBytes: Long = 0L,
    @SerialName("swap_used_bytes") val swapUsedBytes: Long = 0L,
    @SerialName("swap_total_bytes") val swapTotalBytes: Long = 0L
) {
    val usagePct: Float
        get() = if (totalBytes > 0L) (usedBytes.toDouble() / totalBytes.toDouble() * 100.0).toFloat() else 0f
}

@Serializable
data class GpuInfo(
    val name: String = "GPU",
    @SerialName("usage_pct") val usagePct: Float? = null,
    @SerialName("vram_used_mb") val vramUsedMb: Long? = null,
    @SerialName("vram_total_mb") val vramTotalMb: Long? = null,
    @SerialName("temp_c") val tempC: Float? = null,
    @SerialName("power_w") val powerW: Float? = null
)

@Serializable
data class DiskInfo(
    val name: String = "",
    @SerialName("used_bytes") val usedBytes: Long = 0L,
    @SerialName("total_bytes") val totalBytes: Long = 0L,
    @SerialName("read_bps") val readBps: Long = 0L,
    @SerialName("write_bps") val writeBps: Long = 0L
) {
    val usagePct: Float
        get() = if (totalBytes > 0L) (usedBytes.toDouble() / totalBytes.toDouble() * 100.0).toFloat() else 0f
}

@Serializable
data class NetworkInfo(
    @SerialName("rx_bps") val rxBps: Long = 0L,
    @SerialName("tx_bps") val txBps: Long = 0L,
    @SerialName("rx_total_bytes") val rxTotalBytes: Long = 0L,
    @SerialName("tx_total_bytes") val txTotalBytes: Long = 0L
)

@Serializable
data class BatteryInfo(
    val percent: Int = 0,
    @SerialName("plugged_in") val pluggedIn: Boolean = false,
    val charging: Boolean = false,
    @SerialName("remaining_mins") val remainingMins: Int? = null
)

@Serializable
data class ProcessInfo(
    val pid: Int = 0,
    val name: String = "",
    @SerialName("cpu_pct") val cpuPct: Float = 0f,
    @SerialName("memory_bytes") val memoryBytes: Long = 0L,
    val killable: Boolean = false
)

@Serializable
data class AudioInfo(
    @SerialName("volume_pct") val volumePct: Int = 0,
    val muted: Boolean = false,
    @SerialName("mic_muted") val micMuted: Boolean? = null
)

@Serializable
data class AudioSessionInfo(
    val pid: Int = 0,
    val name: String = "",
    @SerialName("volume_pct") val volumePct: Int = 100,
    val muted: Boolean = false,
    val active: Boolean = false
)

@Serializable
data class ClipboardInfo(
    val seq: Long = 0L,
    val text: String = ""
)

@Serializable
data class PowerTimerInfo(
    val action: String = "",
    @SerialName("remaining_secs") val remainingSecs: Long = 0L
)

@Serializable
data class MediaInfo(
    val title: String = "",
    val artist: String = "",
    val playing: Boolean = false,
    val app: String = "",
    @SerialName("position_ms") val positionMs: Long? = null,
    @SerialName("duration_ms") val durationMs: Long? = null
)

@Serializable
data class LyricLine(
    @SerialName("time_ms") val timeMs: Long? = null,
    val text: String = ""
)

@Serializable
data class LyricsInfo(
    @SerialName("track_key") val trackKey: String = "",
    val synced: Boolean = false,
    val lines: List<LyricLine> = emptyList()
) {
    fun activeIndex(positionMs: Long): Int {
        if (!synced || lines.isEmpty()) return -1
        val target = positionMs + 250L
        var active = -1
        for (i in lines.indices) {
            val t = lines[i].timeMs ?: continue
            if (t <= target) active = i else break
        }
        return active
    }
}

object Formatters {
    fun bytesCompact(bytes: Long): String {
        val b = bytes.coerceAtLeast(0L).toDouble()
        val gb = 1024.0 * 1024.0 * 1024.0
        val tb = gb * 1024.0
        val mb = 1024.0 * 1024.0
        return when {
            b >= tb -> String.format(Locale.US, "%.1f TB", b / tb)
            b >= gb -> String.format(Locale.US, "%.1f GB", b / gb)
            b >= mb -> String.format(Locale.US, "%.0f MB", b / mb)
            else -> "${bytes} B"
        }
    }

    fun rateCompact(bytesPerSec: Long): String {
        val b = bytesPerSec.coerceAtLeast(0L).toDouble()
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            b >= gb -> String.format(Locale.US, "%.1f GB/s", b / gb)
            b >= mb -> String.format(Locale.US, "%.1f MB/s", b / mb)
            b >= kb -> String.format(Locale.US, "%.0f KB/s", b / kb)
            else -> "$bytesPerSec B/s"
        }
    }

    fun uptimeCompact(totalSecs: Long): String {
        val secs = totalSecs.coerceAtLeast(0L)
        val days = secs / 86400
        val hours = (secs % 86400) / 3600
        val mins = (secs % 3600) / 60
        return when {
            days > 0 -> String.format(Locale.US, "%dd %02dh", days, hours)
            else -> String.format(Locale.US, "%dh %02dm", hours, mins)
        }
    }

    fun remainingTime(mins: Int?): String {
        if (mins == null || mins <= 0) return ""
        val h = mins / 60
        val m = mins % 60
        return if (h > 0) "${h}h ${m}m left" else "${m}m left"
    }

    fun shortGpuName(raw: String): String {
        return raw
            .replace("NVIDIA GeForce ", "", ignoreCase = true)
            .replace("AMD Radeon ", "", ignoreCase = true)
            .replace(" Laptop GPU", "", ignoreCase = true)
            .trim()
    }

    fun cleanProcessName(raw: String): String {
        return raw.removeSuffix(".exe").removeSuffix(".EXE")
    }

    fun formatDurationMs(ms: Long?): String {
        if (ms == null || ms < 0L) return "0:00"
        val totalSecs = ms / 1000L
        val mins = totalSecs / 60L
        val secs = totalSecs % 60L
        return String.format(Locale.US, "%d:%02d", mins, secs)
    }

    fun formatCountdownSecs(totalSecs: Long): String {
        val s = totalSecs.coerceAtLeast(0L)
        val h = s / 3600L
        val m = (s % 3600L) / 60L
        val sec = s % 60L
        return if (h > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
        } else {
            String.format(Locale.US, "%02d:%02d", m, sec)
        }
    }
}
