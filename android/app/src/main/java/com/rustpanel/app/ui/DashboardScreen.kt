package com.rustpanel.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import com.rustpanel.app.data.ConnectionStatus
import com.rustpanel.app.data.DashboardState
import com.rustpanel.app.data.Formatters
import com.rustpanel.app.ui.components.CpuCard
import com.rustpanel.app.ui.components.DisksCard
import com.rustpanel.app.ui.components.GpuCard
import com.rustpanel.app.ui.components.MemoryCard
import com.rustpanel.app.ui.components.NetworkCard

@Composable
fun DashboardScreen(
    state: DashboardState,
    keepScreenOn: Boolean,
    dimmed: Boolean,
    onToggleKeepScreenOn: () -> Unit,
    onToggleDim: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PanelColors.Background)
            .systemBarsPadding()
            .padding(12.dp)
    ) {
        TopStatusBar(
            state = state,
            keepScreenOn = keepScreenOn,
            dimmed = dimmed,
            onToggleKeepScreenOn = onToggleKeepScreenOn,
            onToggleDim = onToggleDim
        )

        Spacer(Modifier.height(10.dp))

        val snap = state.snapshot
        if (snap == null) {
            WaitingForUsbView(state)
            return@Column
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            val isWide = maxWidth >= 600.dp
            if (isWide) {
                // Landscape / Tablet grid: 2 balanced rows
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CpuCard(
                            cpu = snap.cpu,
                            history = state.cpuHistory,
                            modifier = Modifier.weight(1.2f)
                        )
                        GpuCard(
                            gpus = snap.gpus,
                            history = state.gpuHistory,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MemoryCard(
                            memory = snap.memory,
                            modifier = Modifier.weight(1f)
                        )
                        NetworkCard(
                            network = snap.network,
                            rxHistory = state.rxHistory,
                            txHistory = state.txHistory,
                            modifier = Modifier.weight(1f)
                        )
                        DisksCard(
                            disks = snap.disks,
                            modifier = Modifier.weight(1.1f)
                        )
                    }
                }
            } else {
                // Portrait stack
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CpuCard(cpu = snap.cpu, history = state.cpuHistory, modifier = Modifier.fillMaxWidth())
                    GpuCard(gpus = snap.gpus, history = state.gpuHistory, modifier = Modifier.fillMaxWidth())
                    MemoryCard(memory = snap.memory, modifier = Modifier.fillMaxWidth())
                    NetworkCard(
                        network = snap.network,
                        rxHistory = state.rxHistory,
                        txHistory = state.txHistory,
                        modifier = Modifier.fillMaxWidth()
                    )
                    DisksCard(disks = snap.disks, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun TopStatusBar(
    state: DashboardState,
    keepScreenOn: Boolean,
    dimmed: Boolean,
    onToggleKeepScreenOn: () -> Unit,
    onToggleDim: () -> Unit
) {
    val (dotColor, statusLabel) = when (state.status) {
        ConnectionStatus.CONNECTED -> PanelColors.Emerald to "USB Live"
        ConnectionStatus.CONNECTING -> PanelColors.Amber to "Connecting..."
        ConnectionStatus.UNAUTHORIZED -> PanelColors.Amber to "Syncing token..."
        ConnectionStatus.WAITING_USB -> PanelColors.Rose to "Waiting for PC"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(PanelColors.Card)
            .border(1.dp, PanelColors.CardBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = state.snapshot?.host?.name ?: "RustPanel",
                color = PanelColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = state.snapshot?.let { "up ${Formatters.uptime(it.host.uptimeSecs)}" } ?: statusLabel,
                color = PanelColors.TextMuted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(
                label = if (keepScreenOn) "AWAKE ON" else "AWAKE OFF",
                active = keepScreenOn,
                onClick = onToggleKeepScreenOn
            )
            PillButton(
                label = if (dimmed) "DIM" else "BRIGHT",
                active = dimmed,
                onClick = onToggleDim
            )
        }
    }
}

@Composable
private fun PillButton(label: String, active: Boolean, onClick: () -> Unit) {
    val bg = if (active) PanelColors.Cyan.copy(alpha = 0.18f) else PanelColors.Track
    val border = if (active) PanelColors.Cyan else PanelColors.CardBorder
    val fg = if (active) PanelColors.Cyan else PanelColors.TextMuted
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun WaitingForUsbView(state: DashboardState) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(PanelColors.Card)
                .border(1.dp, PanelColors.CardBorder, RoundedCornerShape(16.dp))
                .padding(24.dp)
        ) {
            Text(
                text = "Waiting for RustPanel PC Agent",
                color = PanelColors.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "1. Connect this phone to your PC via USB cable\n" +
                    "2. Enable Developer options → USB debugging\n" +
                    "3. Run `rustpanel-agent` on your PC",
                color = PanelColors.TextMuted,
                fontSize = 13.sp,
                lineHeight = 20.sp
            )
            state.lastError?.let { err ->
                Spacer(Modifier.height(12.dp))
                Text(
                    text = err,
                    color = PanelColors.Amber,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}
