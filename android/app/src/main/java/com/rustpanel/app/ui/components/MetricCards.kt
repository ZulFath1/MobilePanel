package com.rustpanel.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rustpanel.app.data.CpuInfo
import com.rustpanel.app.data.DiskInfo
import com.rustpanel.app.data.Formatters
import com.rustpanel.app.data.GpuInfo
import com.rustpanel.app.data.MemoryInfo
import com.rustpanel.app.data.NetworkInfo
import com.rustpanel.app.ui.PanelColors
import java.util.Locale

@Composable
fun PanelCard(
    title: String,
    accent: Color,
    subtitle: String = "",
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(PanelColors.Card)
            .border(1.dp, PanelColors.CardBorder, RoundedCornerShape(14.dp))
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(14.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accent)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = title,
                    color = PanelColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.6.sp
                )
            }
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    color = PanelColors.TextMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
fun CpuCard(
    cpu: CpuInfo,
    history: List<Float>,
    modifier: Modifier = Modifier
) {
    val freqLabel = if (cpu.freqMhz > 0L) String.format(Locale.US, "%.2f GHz", cpu.freqMhz / 1000.0) else ""
    PanelCard(
        title = "CPU",
        accent = PanelColors.Cyan,
        subtitle = freqLabel,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = String.format(Locale.US, "%.1f%%", cpu.usagePct),
                    color = PanelColors.Cyan,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = cpu.brand,
                    color = PanelColors.TextMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            SparklineChart(
                values = history,
                color = PanelColors.Cyan,
                maxValue = 100f,
                modifier = Modifier
                    .width(120.dp)
                    .height(48.dp)
            )
        }
        if (cpu.coresPct.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            val displayCores = cpu.coresPct.take(16)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                displayCores.forEach { core ->
                    val frac = (core / 100f).coerceIn(0.08f, 1f)
                    val barColor = when {
                        core >= 85f -> PanelColors.Rose
                        core >= 60f -> PanelColors.Amber
                        else -> PanelColors.Cyan
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(22.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(PanelColors.Track),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height((22f * frac).dp)
                                .background(barColor)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun GpuCard(
    gpus: List<GpuInfo>,
    history: List<Float>,
    modifier: Modifier = Modifier
) {
    val primary = gpus.firstOrNull()
    val tempLabel = primary?.tempC?.let { String.format(Locale.US, "%.0f°C", it) } ?: ""
    PanelCard(
        title = "GPU",
        accent = PanelColors.Emerald,
        subtitle = tempLabel,
        modifier = modifier
    ) {
        if (primary == null) {
            Text(
                text = "No GPU telemetry detected",
                color = PanelColors.TextMuted,
                fontSize = 12.sp
            )
            return@PanelCard
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = primary.usagePct?.let { String.format(Locale.US, "%.0f%%", it) } ?: "Active",
                    color = PanelColors.Emerald,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = primary.name,
                    color = PanelColors.TextMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (history.size >= 2) {
                SparklineChart(
                    values = history,
                    color = PanelColors.Emerald,
                    maxValue = 100f,
                    modifier = Modifier
                        .width(110.dp)
                        .height(44.dp)
                )
            }
        }

        if (primary.vramTotalMb != null && primary.vramTotalMb > 0L) {
            Spacer(Modifier.height(10.dp))
            val used = primary.vramUsedMb ?: 0L
            val pct = if (primary.vramUsedMb != null) (used.toFloat() / primary.vramTotalMb.toFloat() * 100f) else 0f
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (primary.vramUsedMb != null) "VRAM $used / ${primary.vramTotalMb} MB" else "VRAM ${primary.vramTotalMb} MB",
                    color = PanelColors.TextMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
                primary.powerW?.let { w ->
                    Text(
                        text = String.format(Locale.US, "%.1f W", w),
                        color = PanelColors.Amber,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
            if (primary.vramUsedMb != null) {
                Spacer(Modifier.height(5.dp))
                LinearBar(percent = pct, color = PanelColors.Emerald)
            }
        }
    }
}

@Composable
fun MemoryCard(
    memory: MemoryInfo,
    modifier: Modifier = Modifier
) {
    val pct = memory.usagePct
    val accent = if (pct >= 85f) PanelColors.Rose else PanelColors.Violet
    PanelCard(
        title = "RAM",
        accent = accent,
        subtitle = Formatters.bytes(memory.totalBytes),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RingGauge(
                percent = pct,
                color = accent,
                label = String.format(Locale.US, "%.0f%%", pct)
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${Formatters.bytes(memory.usedBytes)} / ${Formatters.bytes(memory.totalBytes)}",
                    color = PanelColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(Modifier.height(4.dp))
                val free = (memory.totalBytes - memory.usedBytes).coerceAtLeast(0L)
                Text(
                    text = "Free: ${Formatters.bytes(free)}",
                    color = PanelColors.TextMuted,
                    fontSize = 11.sp
                )
                if (memory.swapTotalBytes > 0L) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Swap: ${Formatters.bytes(memory.swapUsedBytes)} / ${Formatters.bytes(memory.swapTotalBytes)}",
                        color = PanelColors.TextMuted,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

@Composable
fun NetworkCard(
    network: NetworkInfo,
    rxHistory: List<Float>,
    txHistory: List<Float>,
    modifier: Modifier = Modifier
) {
    PanelCard(
        title = "NETWORK",
        accent = PanelColors.Amber,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("↓ DOWN", color = PanelColors.TextMuted, fontSize = 10.sp)
                Text(
                    text = Formatters.rate(network.rxBps),
                    color = PanelColors.Cyan,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("↑ UP", color = PanelColors.TextMuted, fontSize = 10.sp)
                Text(
                    text = Formatters.rate(network.txBps),
                    color = PanelColors.Amber,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        SparklineChart(
            values = rxHistory,
            color = PanelColors.Cyan,
            maxValue = null,
            secondaryValues = txHistory,
            secondaryColor = PanelColors.Amber,
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
        )
    }
}

@Composable
fun DisksCard(
    disks: List<DiskInfo>,
    modifier: Modifier = Modifier
) {
    PanelCard(
        title = "DISKS",
        accent = PanelColors.Rose,
        subtitle = "${disks.size} vol",
        modifier = modifier
    ) {
        if (disks.isEmpty()) {
            Text("No disks reported", color = PanelColors.TextMuted, fontSize = 12.sp)
            return@PanelCard
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            disks.take(4).forEach { disk ->
                val barColor = when {
                    disk.usagePct >= 90f -> PanelColors.Rose
                    disk.usagePct >= 75f -> PanelColors.Amber
                    else -> PanelColors.Cyan
                }
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = disk.name,
                            color = PanelColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "${Formatters.bytes(disk.usedBytes)} / ${Formatters.bytes(disk.totalBytes)} (${String.format(Locale.US, "%.0f%%", disk.usagePct)})",
                            color = PanelColors.TextMuted,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    LinearBar(percent = disk.usagePct, color = barColor)
                    if (disk.readBps > 0L || disk.writeBps > 0L) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "R ${Formatters.rate(disk.readBps)}  •  W ${Formatters.rate(disk.writeBps)}",
                            color = PanelColors.TextMuted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
    }
}
