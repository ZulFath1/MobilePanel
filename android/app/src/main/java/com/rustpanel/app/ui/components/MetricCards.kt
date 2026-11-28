package com.rustpanel.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rustpanel.app.data.AudioInfo
import com.rustpanel.app.data.CpuInfo
import com.rustpanel.app.data.DiskInfo
import com.rustpanel.app.data.Formatters
import com.rustpanel.app.data.GpuInfo
import com.rustpanel.app.data.MediaInfo
import com.rustpanel.app.data.MemoryInfo
import com.rustpanel.app.data.NetworkInfo
import com.rustpanel.app.ui.InstrumentColors
import java.util.Locale

@Composable
private fun CellHeader(
    index: String,
    label: String,
    meta: String = ""
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = index,
                color = InstrumentColors.InkMuted,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.sp
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                color = InstrumentColors.InkSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.4.sp
            )
        }
        if (meta.isNotEmpty()) {
            Text(
                text = meta,
                color = InstrumentColors.InkMuted,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}

@Composable
fun CpuCell(
    cpu: CpuInfo,
    history: List<Float>,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val freq = if (cpu.freqMhz > 0L) String.format(Locale.US, "%.1fGHz", cpu.freqMhz / 1000.0) else ""
    val valueColor = if (cpu.usagePct >= 85f) InstrumentColors.Signal else InstrumentColors.Ink

    Column(
        modifier = modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        CellHeader("01", "CPU", freq)

        Spacer(Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = String.format(Locale.US, "%02.0f", cpu.usagePct),
                    color = valueColor,
                    fontSize = if (compact) 38.sp else 46.sp,
                    fontWeight = FontWeight.Light,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = (-2).sp,
                    lineHeight = if (compact) 40.sp else 48.sp
                )
                Text(
                    text = "%",
                    color = InstrumentColors.InkMuted,
                    fontSize = 15.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(start = 2.dp, bottom = 6.dp)
                )
            }

            OscilloscopeTrace(
                values = history,
                color = InstrumentColors.Ink,
                maxValue = 100f,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp)
                    .height(if (compact) 34.dp else 44.dp)
            )
        }

        if (cpu.coresPct.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            val cores = cpu.coresPct.take(16)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                cores.forEach { core ->
                    val frac = (core / 100f).coerceIn(0.06f, 1f)
                    val c = if (core >= 80f) InstrumentColors.Signal else InstrumentColors.InkSecondary
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(12.dp)
                            .background(InstrumentColors.Track),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height((12f * frac).dp)
                                .background(c)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun GpuCell(
    gpus: List<GpuInfo>,
    history: List<Float>,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val primary = gpus.firstOrNull()
    val modelTag = primary?.let { Formatters.shortGpuName(it.name) } ?: "NONE"

    Column(
        modifier = modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        CellHeader("02", "GPU", modelTag)

        if (primary == null) {
            Spacer(Modifier.height(12.dp))
            Text("--", color = InstrumentColors.InkMuted, fontSize = 36.sp, fontFamily = FontFamily.Monospace)
            return@Column
        }

        Spacer(Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = primary.usagePct?.let { String.format(Locale.US, "%02.0f", it) } ?: "--",
                    color = if ((primary.usagePct ?: 0f) >= 90f) InstrumentColors.Signal else InstrumentColors.Ink,
                    fontSize = if (compact) 38.sp else 46.sp,
                    fontWeight = FontWeight.Light,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = (-2).sp,
                    lineHeight = if (compact) 40.sp else 48.sp
                )
                Text(
                    text = "%",
                    color = InstrumentColors.InkMuted,
                    fontSize = 15.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(start = 2.dp, bottom = 6.dp)
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                primary.tempC?.let { temp ->
                    Text(
                        text = String.format(Locale.US, "%.0f°C", temp),
                        color = if (temp >= 78f) InstrumentColors.Signal else InstrumentColors.Ink,
                        fontSize = if (compact) 18.sp else 20.sp,
                        fontWeight = FontWeight.Normal,
                        fontFamily = FontFamily.Monospace
                    )
                }
                primary.powerW?.let { w ->
                    Text(
                        text = String.format(Locale.US, "%.1fW", w),
                        color = InstrumentColors.InkMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        if (primary.vramTotalMb != null && primary.vramTotalMb > 0L) {
            Spacer(Modifier.height(8.dp))
            val used = primary.vramUsedMb ?: 0L
            val vramPct = if (primary.vramUsedMb != null) (used.toFloat() / primary.vramTotalMb * 100f) else 0f
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("VRAM", color = InstrumentColors.InkMuted, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                Text(
                    text = if (primary.vramUsedMb != null) "${used} / ${primary.vramTotalMb}M" else "${primary.vramTotalMb}M",
                    color = InstrumentColors.InkSecondary,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Spacer(Modifier.height(4.dp))
            SegmentedMeter(percent = vramPct, segments = 18, modifier = Modifier.fillMaxWidth().height(6.dp))
        }
    }
}

@Composable
fun MemoryCell(
    memory: MemoryInfo,
    modifier: Modifier = Modifier
) {
    val pct = memory.usagePct
    Column(
        modifier = modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        CellHeader("03", "MEM", String.format(Locale.US, "%.0f%%", pct))
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = Formatters.bytesCompact(memory.usedBytes),
                color = if (pct >= 88f) InstrumentColors.Signal else InstrumentColors.Ink,
                fontSize = 24.sp,
                fontWeight = FontWeight.Light,
                fontFamily = FontFamily.Monospace,
                letterSpacing = (-1).sp
            )
            Text(
                text = " / ${Formatters.bytesCompact(memory.totalBytes)}",
                color = InstrumentColors.InkMuted,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(bottom = 3.dp)
            )
        }
        Spacer(Modifier.height(8.dp))
        SegmentedMeter(percent = pct, segments = 16, modifier = Modifier.fillMaxWidth().height(6.dp))
    }
}

@Composable
fun NetworkCell(
    network: NetworkInfo,
    rxHistory: List<Float>,
    txHistory: List<Float>,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        CellHeader("04", "NET")
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("RX", color = InstrumentColors.InkMuted, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                Text(
                    text = Formatters.rateCompact(network.rxBps),
                    color = InstrumentColors.Ink,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("TX", color = InstrumentColors.Signal, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                Text(
                    text = Formatters.rateCompact(network.txBps),
                    color = InstrumentColors.InkSecondary,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        OscilloscopeTrace(
            values = rxHistory,
            color = InstrumentColors.Ink,
            maxValue = null,
            secondaryValues = txHistory,
            secondaryColor = InstrumentColors.Signal,
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
        )
    }
}

@Composable
fun DiskCell(
    disks: List<DiskInfo>,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        CellHeader("05", "STORAGE", "${disks.size} VOL")
        Spacer(Modifier.height(6.dp))
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            disks.take(3).forEach { disk ->
                val pct = disk.usagePct
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = disk.name.trimEnd('\\'),
                            color = InstrumentColors.Ink,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "${Formatters.bytesCompact(disk.usedBytes)}/${Formatters.bytesCompact(disk.totalBytes)}",
                            color = InstrumentColors.InkSecondary,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    SegmentedMeter(percent = pct, segments = 14, modifier = Modifier.fillMaxWidth().height(4.dp))
                }
            }
        }
    }
}

/**
 * Tactile Teenage Engineering-inspired Media Transport + Master Volume Studio Console.
 */
@Composable
fun MediaAudioConsole(
    media: MediaInfo?,
    audio: AudioInfo?,
    onMediaAction: (String) -> Unit,
    onVolumeChange: (Int, Boolean) -> Unit,
    onToggleMute: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playing = media?.playing == true
    val volume = audio?.volumePct ?: 0
    val muted = audio?.muted == true

    Column(modifier = modifier) {
        // Section 06: Now Playing + Tactile Transport Keys
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            CellHeader(
                index = "06",
                label = if (playing) "PLAYING" else "MEDIA",
                meta = media?.app.orEmpty()
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = media?.title?.ifBlank { "No active media" } ?: "No active media",
                color = if (media != null) InstrumentColors.Ink else InstrumentColors.InkMuted,
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 21.sp
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = media?.artist?.ifBlank { "Windows Media Session" } ?: "Play audio on PC to control",
                color = InstrumentColors.InkSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(14.dp))

            // 3 Tactile Matte Hardware Transport Keys
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HardwareKey(
                    onClick = { onMediaAction("prev") },
                    highlighted = false,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    PrevIcon(color = InstrumentColors.Ink)
                }

                HardwareKey(
                    onClick = { onMediaAction("play_pause") },
                    highlighted = playing,
                    modifier = Modifier
                        .weight(1.4f)
                        .height(48.dp)
                ) {
                    if (playing) {
                        PauseIcon(color = InstrumentColors.Black)
                    } else {
                        PlayIcon(color = InstrumentColors.Ink)
                    }
                }

                HardwareKey(
                    onClick = { onMediaAction("next") },
                    highlighted = false,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    NextIcon(color = InstrumentColors.Ink)
                }
            }
        }

        HairlineH()

        // Section 07: Master Volume Studio Fader + Mute Key
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CellHeader("07", "MASTER VOL")
            }

            Spacer(Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = if (muted) "MUTE" else String.format(Locale.US, "%02d", volume),
                        color = if (muted) InstrumentColors.Signal else InstrumentColors.Ink,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Light,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = (-1.5).sp
                    )
                    if (!muted) {
                        Text(
                            text = "%",
                            color = InstrumentColors.InkMuted,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(start = 2.dp, bottom = 5.dp)
                        )
                    }
                }

                HardwareKey(
                    onClick = onToggleMute,
                    highlighted = false,
                    outlined = muted,
                    modifier = Modifier
                        .width(52.dp)
                        .height(36.dp)
                ) {
                    SpeakerIcon(
                        muted = muted,
                        color = if (muted) InstrumentColors.InkSecondary else InstrumentColors.Ink
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            StudioFader(
                value = volume,
                muted = muted,
                onValueChange = onVolumeChange
            )
        }
    }
}

@Composable
private fun HardwareKey(
    onClick: () -> Unit,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
    outlined: Boolean = false,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(4.dp)
    val bg = when {
        highlighted -> InstrumentColors.Signal
        else -> InstrumentColors.Keycap
    }
    val border = when {
        highlighted -> InstrumentColors.Signal
        outlined -> InstrumentColors.Signal
        else -> InstrumentColors.Hairline
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(0.75.dp, border, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}
