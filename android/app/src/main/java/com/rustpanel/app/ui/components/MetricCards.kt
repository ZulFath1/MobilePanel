package com.rustpanel.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rustpanel.app.data.AudioInfo
import com.rustpanel.app.data.BatteryInfo
import com.rustpanel.app.data.CpuInfo
import com.rustpanel.app.data.DiskInfo
import com.rustpanel.app.data.Formatters
import com.rustpanel.app.data.GpuInfo
import com.rustpanel.app.data.LyricsInfo
import com.rustpanel.app.data.MediaInfo
import com.rustpanel.app.data.MemoryInfo
import com.rustpanel.app.data.NetworkInfo
import com.rustpanel.app.data.TransportMode
import com.rustpanel.app.ui.PaytechColors
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val PanelRadius = RoundedCornerShape(18.dp)

@Composable
fun CharcoalCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .clip(PanelRadius)
            .background(PaytechColors.CardDark)
            .border(1.dp, PaytechColors.CardBorder, PanelRadius)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        content = content
    )
}

/**
 * Hero Two-Tone Desk Clock tile (tap to open hidden Quick Settings sheet).
 */
@Composable
fun DeskClockTile(
    hostName: String,
    transport: TransportMode,
    isLive: Boolean,
    compact: Boolean,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var nowMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(1000L)
        }
    }
    val date = remember(nowMillis / 1000L) { Date(nowMillis) }
    val hourStr = remember(date) { SimpleDateFormat("HH", Locale.getDefault()).format(date) }
    val minStr = remember(date) { SimpleDateFormat("mm", Locale.getDefault()).format(date) }
    val dateStr = remember(date) { SimpleDateFormat("EEE, dd MMM", Locale.getDefault()).format(date) }
    val linkLabel = when (transport) {
        TransportMode.USB -> "USB"
        TransportMode.WIFI -> "WI-FI"
        TransportMode.NONE -> "OFFLINE"
    }

    CharcoalCard(
        modifier = modifier.clickable(onClick = onOpenSettings)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (isLive) PaytechColors.Crimson else PaytechColors.InkMuted)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "$linkLabel · ${hostName.uppercase()}",
                    color = PaytechColors.InkDim,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = dateStr,
                color = PaytechColors.InkMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium
            )
        }

        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.Start
        ) {
            Text(
                text = hourStr,
                color = PaytechColors.White,
                fontSize = if (compact) 48.sp else 58.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-2.5).sp,
                lineHeight = if (compact) 50.sp else 60.sp
            )
            Text(
                text = ":$minStr",
                color = PaytechColors.InkDim,
                fontSize = if (compact) 48.sp else 58.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = (-2.5).sp,
                lineHeight = if (compact) 50.sp else 60.sp
            )
        }
    }
}

/**
 * Compact Media + Volume cockpit tile for Screen 1 (always reachable without switching pages).
 */
@Composable
fun CockpitMediaTile(
    media: MediaInfo?,
    lyrics: LyricsInfo?,
    livePositionMs: Long,
    audio: AudioInfo?,
    onMediaAction: (String) -> Unit,
    onVolumeChange: (Int, Boolean) -> Unit,
    onToggleMute: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val playing = media?.playing == true
    val volume = audio?.volumePct ?: 0
    val muted = audio?.muted == true
    val activeLyric = remember(lyrics, livePositionMs, playing) {
        if (lyrics == null || !playing) null
        else {
            val idx = lyrics.activeIndex(livePositionMs)
            if (idx in lyrics.lines.indices) lyrics.lines[idx].text else null
        }
    }

    CharcoalCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LiveEqualizerBars(
                        playing = playing,
                        color = if (playing) PaytechColors.Crimson else PaytechColors.InkMuted,
                        modifier = Modifier.size(width = 13.dp, height = 11.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = media?.title?.ifBlank { "Idle" } ?: "Idle",
                        color = if (media != null) PaytechColors.White else PaytechColors.InkMuted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val subtitle = activeLyric ?: media?.artist.orEmpty()
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        color = if (activeLyric != null) PaytechColors.AmberGold else PaytechColors.InkDim,
                        fontSize = 11.sp,
                        fontWeight = if (activeLyric != null) FontWeight.Medium else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BouncyButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onMediaAction("prev")
                    },
                    background = PaytechColors.CardElevated,
                    modifier = Modifier.size(34.dp)
                ) {
                    PrevIcon(color = PaytechColors.White, size = 14.dp)
                }
                val playBg by animateColorAsState(
                    targetValue = if (playing) PaytechColors.Crimson else PaytechColors.White,
                    label = "miniPlay"
                )
                BouncyButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onMediaAction("play_pause")
                    },
                    background = playBg,
                    modifier = Modifier.size(38.dp)
                ) {
                    if (playing) {
                        PauseIcon(color = PaytechColors.White, size = 15.dp)
                    } else {
                        PlayIcon(color = PaytechColors.BlackInk, size = 15.dp)
                    }
                }
                BouncyButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onMediaAction("next")
                    },
                    background = PaytechColors.CardElevated,
                    modifier = Modifier.size(34.dp)
                ) {
                    NextIcon(color = PaytechColors.White, size = 14.dp)
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        VolumeCapsuleSlider(
            value = volume,
            muted = muted,
            onValueChange = onVolumeChange,
            onToggleMute = onToggleMute,
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
        )
    }
}

/**
 * Hero Crimson Red Card (Paytech signature featured tile):
 * Solid Crimson surface + dark crimson vertical bar histogram + warm Amber-Gold smooth wave.
 */
@Composable
fun CrimsonGpuHeroCard(
    gpus: List<GpuInfo>,
    history: List<Float>,
    modifier: Modifier = Modifier
) {
    val primary = gpus.firstOrNull()
    Column(
        modifier = modifier
            .clip(PanelRadius)
            .background(PaytechColors.Crimson)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = primary?.let { Formatters.shortGpuName(it.name) } ?: "GPU",
                color = PaytechColors.White.copy(alpha = 0.85f),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            primary?.tempC?.let { temp ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(PaytechColors.BlackInk.copy(alpha = 0.28f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = String.format(Locale.US, "%.0f°C", temp),
                        color = PaytechColors.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        PaytechBarWaveChart(
            values = history,
            lineColor = PaytechColors.AmberGold,
            barColor = PaytechColors.CrimsonDeep,
            maxValue = 100f,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .height(42.dp)
        )

        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = primary?.usagePct?.let { String.format(Locale.US, "%.0f%%", it) } ?: "—",
                    color = PaytechColors.White,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-1.5).sp,
                    lineHeight = 36.sp
                )
                primary?.powerW?.let { w ->
                    Text(
                        text = String.format(Locale.US, "%.1fW", w),
                        color = PaytechColors.BlackInk.copy(alpha = 0.72f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
            }
            if (primary?.vramTotalMb != null && primary.vramTotalMb > 0L) {
                val used = primary.vramUsedMb ?: 0L
                Text(
                    text = if (primary.vramUsedMb != null) "VRAM ${used}/${primary.vramTotalMb} MB" else "VRAM ${primary.vramTotalMb} MB",
                    color = PaytechColors.White.copy(alpha = 0.78f),
                    fontSize = 10.sp
                )
            }
        }
    }
}

/**
 * High-contrast Crisp Solid White Card (Battery / Power pop-out).
 */
@Composable
fun WhitePowerCard(
    battery: BatteryInfo?,
    memory: MemoryInfo,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(PanelRadius)
            .background(PaytechColors.White)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        if (battery != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("BATTERY", color = PaytechColors.BlackInkDim, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                if (battery.charging || battery.pluggedIn) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(PaytechColors.Crimson)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BoltIcon(color = PaytechColors.White, size = 9.dp)
                            Spacer(Modifier.width(2.dp))
                            Text(
                                text = if (battery.charging) "CHG" else "AC",
                                color = PaytechColors.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Column {
                Text(
                    text = "${battery.percent}%",
                    color = PaytechColors.BlackInk,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-1.5).sp
                )
                val sub = when {
                    battery.charging -> "Charging"
                    battery.pluggedIn -> "Plugged in"
                    else -> Formatters.remainingTime(battery.remainingMins).ifEmpty { "On battery" }
                }
                Text(text = sub, color = PaytechColors.BlackInkDim, fontSize = 10.sp, maxLines = 1)
            }

            PaytechProgressBar(
                percent = battery.percent.toFloat(),
                activeColor = if (battery.percent <= 20 && !battery.pluggedIn) PaytechColors.Crimson else PaytechColors.BlackInk,
                trackColor = PaytechColors.WhiteTrack,
                modifier = Modifier.fillMaxWidth().height(6.dp)
            )
        } else {
            Text("MEMORY", color = PaytechColors.BlackInkDim, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
            Column {
                Text(
                    text = String.format(Locale.US, "%.0f%%", memory.usagePct),
                    color = PaytechColors.BlackInk,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-1.5).sp
                )
                Text(
                    text = "${Formatters.bytesCompact(memory.usedBytes)} / ${Formatters.bytesCompact(memory.totalBytes)}",
                    color = PaytechColors.BlackInkDim,
                    fontSize = 10.sp
                )
            }
            PaytechProgressBar(
                percent = memory.usagePct,
                activeColor = if (memory.usagePct >= 85f) PaytechColors.Crimson else PaytechColors.BlackInk,
                trackColor = PaytechColors.WhiteTrack,
                modifier = Modifier.fillMaxWidth().height(6.dp)
            )
        }
    }
}

@Composable
fun CharcoalCpuCard(
    cpu: CpuInfo,
    history: List<Float>,
    modifier: Modifier = Modifier
) {
    val freq = if (cpu.freqMhz > 0L) String.format(Locale.US, "%.1f GHz", cpu.freqMhz / 1000.0) else ""
    CharcoalCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("CPU", color = PaytechColors.InkDim, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
            if (freq.isNotEmpty()) Text(freq, color = PaytechColors.InkMuted, fontSize = 10.sp)
        }

        PaytechBarWaveChart(
            values = history,
            lineColor = PaytechColors.White,
            barColor = PaytechColors.TrackDark,
            maxValue = 100f,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .height(40.dp)
        )

        Column {
            Text(
                text = String.format(Locale.US, "%.0f%%", cpu.usagePct),
                color = if (cpu.usagePct >= 85f) PaytechColors.Crimson else PaytechColors.White,
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-1.5).sp,
                lineHeight = 36.sp
            )
            Text(
                text = cpu.brand,
                color = PaytechColors.InkMuted,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Combined compact RAM + Network + Storage tile for zero-scroll Cockpit view.
 */
@Composable
fun SystemVitalsTile(
    memory: MemoryInfo,
    network: NetworkInfo,
    disks: List<DiskInfo>,
    modifier: Modifier = Modifier
) {
    CharcoalCard(modifier = modifier) {
        // RAM
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("RAM", color = PaytechColors.InkDim, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                Text(
                    text = "${Formatters.bytesCompact(memory.usedBytes)} / ${Formatters.bytesCompact(memory.totalBytes)}",
                    color = PaytechColors.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(4.dp))
            PaytechProgressBar(
                percent = memory.usagePct,
                activeColor = if (memory.usagePct >= 85f) PaytechColors.Crimson else PaytechColors.White,
                trackColor = PaytechColors.TrackDark,
                modifier = Modifier.fillMaxWidth().height(5.dp)
            )
        }

        // Network
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("DOWN", color = PaytechColors.InkMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = Formatters.rateCompact(network.rxBps),
                    color = PaytechColors.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("UP", color = PaytechColors.AmberGold, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = Formatters.rateCompact(network.txBps),
                    color = PaytechColors.InkDim,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Compact Disks strip
        if (disks.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                disks.take(2).forEach { disk ->
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(disk.name.trimEnd('\\'), color = PaytechColors.InkDim, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = String.format(Locale.US, "%.0f%%", disk.usagePct),
                                color = if (disk.usagePct >= 90f) PaytechColors.Crimson else PaytechColors.InkMuted,
                                fontSize = 10.sp
                            )
                        }
                        Spacer(Modifier.height(3.dp))
                        PaytechProgressBar(
                            percent = disk.usagePct,
                            activeColor = if (disk.usagePct >= 90f) PaytechColors.Crimson else PaytechColors.White,
                            trackColor = PaytechColors.TrackDark,
                            modifier = Modifier.fillMaxWidth().height(4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CharcoalStorageCard(
    disks: List<DiskInfo>,
    modifier: Modifier = Modifier
) {
    CharcoalCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("STORAGE", color = PaytechColors.InkDim, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
            Text("${disks.size} vol", color = PaytechColors.InkMuted, fontSize = 10.sp)
        }
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            disks.take(3).forEach { disk ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(disk.name.trimEnd('\\'), color = PaytechColors.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "${Formatters.bytesCompact(disk.usedBytes)} / ${Formatters.bytesCompact(disk.totalBytes)}",
                            color = PaytechColors.InkDim,
                            fontSize = 10.sp
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    PaytechProgressBar(
                        percent = disk.usagePct,
                        activeColor = if (disk.usagePct >= 90f) PaytechColors.Crimson else PaytechColors.White,
                        trackColor = PaytechColors.TrackDark,
                        modifier = Modifier.fillMaxWidth().height(5.dp)
                    )
                }
            }
        }
    }
}
