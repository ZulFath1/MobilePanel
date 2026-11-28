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
    val audio: AudioInfo? = null,
    val media: MediaInfo? = null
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
data class AudioInfo(
    @SerialName("volume_pct") val volumePct: Int = 0,
    val muted: Boolean = false
)

@Serializable
data class MediaInfo(
    val title: String = "",
    val artist: String = "",
    val playing: Boolean = false,
    val app: String = ""
)

object Formatters {
    fun bytesCompact(bytes: Long): String {
        val b = bytes.coerceAtLeast(0L).toDouble()
        val gb = 1024.0 * 1024.0 * 1024.0
        val tb = gb * 1024.0
        val mb = 1024.0 * 1024.0
        return when {
            b >= tb -> String.format(Locale.US, "%.1fT", b / tb)
            b >= gb -> String.format(Locale.US, "%.1fG", b / gb)
            b >= mb -> String.format(Locale.US, "%.0fM", b / mb)
            else -> "${bytes}B"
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
            else -> String.format(Locale.US, "%02d:%02d", hours, mins)
        }
    }

    fun shortGpuName(raw: String): String {
        return raw
            .replace("NVIDIA GeForce ", "", ignoreCase = true)
            .replace("AMD Radeon ", "", ignoreCase = true)
            .replace(" Laptop GPU", "", ignoreCase = true)
            .trim()
    }
}
