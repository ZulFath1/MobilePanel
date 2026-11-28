package com.rustpanel.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import com.rustpanel.app.ui.components.AwakeIcon
import com.rustpanel.app.ui.components.CpuCell
import com.rustpanel.app.ui.components.DimIcon
import com.rustpanel.app.ui.components.DiskCell
import com.rustpanel.app.ui.components.GpuCell
import com.rustpanel.app.ui.components.HairlineH
import com.rustpanel.app.ui.components.HairlineV
import com.rustpanel.app.ui.components.MediaAudioConsole
import com.rustpanel.app.ui.components.MemoryCell
import com.rustpanel.app.ui.components.NetworkCell

@Composable
fun DashboardScreen(
    state: DashboardState,
    keepScreenOn: Boolean,
    dimmed: Boolean,
    onToggleKeepScreenOn: () -> Unit,
    onToggleDim: () -> Unit,
    onMediaAction: (String) -> Unit,
    onVolumeChange: (Int, Boolean) -> Unit,
    onToggleMute: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(InstrumentColors.Black)
            .systemBarsPadding()
    ) {
        InstrumentHeader(
            state = state,
            keepScreenOn = keepScreenOn,
            dimmed = dimmed,
            onToggleKeepScreenOn = onToggleKeepScreenOn,
            onToggleDim = onToggleDim
        )
        HairlineH()

        val snap = state.snapshot
        if (snap == null) {
            StandbyScreen(state)
            return@Column
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isLandscape = maxWidth >= 600.dp
            if (isLandscape) {
                // Asymmetric 2-Column Swiss Instrument Grid (fills viewport edge-to-edge)
                Row(modifier = Modifier.fillMaxSize()) {
                    // Left 62%: Hardware Telemetry Matrix
                    Column(
                        modifier = Modifier
                            .weight(0.62f)
                            .fillMaxHeight()
                    ) {
                        // Top Row: CPU | GPU
                        Row(
                            modifier = Modifier
                                .weight(0.56f)
                                .fillMaxWidth()
                        ) {
                            CpuCell(
                                cpu = snap.cpu,
                                history = state.cpuHistory,
                                compact = false,
                                modifier = Modifier
                                    .weight(1.1f)
                                    .fillMaxHeight()
                            )
                            HairlineV()
                            GpuCell(
                                gpus = snap.gpus,
                                history = state.gpuHistory,
                                compact = false,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }

                        HairlineH()

                        // Bottom Row: MEM | NET | STORAGE
                        Row(
                            modifier = Modifier
                                .weight(0.44f)
                                .fillMaxWidth()
                        ) {
                            MemoryCell(
                                memory = snap.memory,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                            HairlineV()
                            NetworkCell(
                                network = snap.network,
                                rxHistory = state.rxHistory,
                                txHistory = state.txHistory,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                            HairlineV()
                            DiskCell(
                                disks = snap.disks,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }
                    }

                    HairlineV()

                    // Right 38%: Media & Master Volume Console
                    Box(
                        modifier = Modifier
                            .weight(0.38f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        contentAlignment = Alignment.Center
                    ) {
                        MediaAudioConsole(
                            media = snap.media,
                            audio = snap.audio,
                            onMediaAction = onMediaAction,
                            onVolumeChange = onVolumeChange,
                            onToggleMute = onToggleMute,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            } else {
                // Portrait Swiss Vertical Instrument Stack
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                    ) {
                        CpuCell(
                            cpu = snap.cpu,
                            history = state.cpuHistory,
                            compact = true,
                            modifier = Modifier.weight(1f)
                        )
                        HairlineV()
                        GpuCell(
                            gpus = snap.gpus,
                            history = state.gpuHistory,
                            compact = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    HairlineH()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                    ) {
                        MemoryCell(memory = snap.memory, modifier = Modifier.weight(1f))
                        HairlineV()
                        NetworkCell(
                            network = snap.network,
                            rxHistory = state.rxHistory,
                            txHistory = state.txHistory,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    HairlineH()

                    DiskCell(disks = snap.disks, modifier = Modifier.fillMaxWidth())

                    HairlineH()

                    MediaAudioConsole(
                        media = snap.media,
                        audio = snap.audio,
                        onMediaAction = onMediaAction,
                        onVolumeChange = onVolumeChange,
                        onToggleMute = onToggleMute,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun InstrumentHeader(
    state: DashboardState,
    keepScreenOn: Boolean,
    dimmed: Boolean,
    onToggleKeepScreenOn: () -> Unit,
    onToggleDim: () -> Unit
) {
    val isLive = state.status == ConnectionStatus.CONNECTED
    val dotColor = if (isLive) InstrumentColors.Signal else InstrumentColors.InkMuted
    val statusText = when (state.status) {
        ConnectionStatus.CONNECTED -> "LIVE"
        ConnectionStatus.CONNECTING -> "SYNC"
        ConnectionStatus.UNAUTHORIZED -> "AUTH"
        ConnectionStatus.WAITING_USB -> "STANDBY"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = statusText,
                color = if (isLive) InstrumentColors.Ink else InstrumentColors.InkMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.6.sp
            )
            state.snapshot?.let { snap ->
                Text(
                    text = "  ·  ${snap.host.name.uppercase()}  ·  UP ${Formatters.uptimeCompact(snap.host.uptimeSecs)}",
                    color = InstrumentColors.InkMuted,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 0.8.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .clickable(onClick = onToggleKeepScreenOn)
                    .padding(4.dp)
            ) {
                AwakeIcon(active = keepScreenOn)
            }
            Box(
                modifier = Modifier
                    .clickable(onClick = onToggleDim)
                    .padding(4.dp)
            ) {
                DimIcon(active = dimmed)
            }
        }
    }
}

@Composable
private fun StandbyScreen(state: DashboardState) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "00 // STANDBY",
            color = InstrumentColors.Signal,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 2.sp
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Waiting for USB host",
            color = InstrumentColors.Ink,
            fontSize = 26.sp,
            fontWeight = FontWeight.Light,
            letterSpacing = (-0.5).sp
        )
        Spacer(Modifier.height(16.dp))
        HairlineH()
        Spacer(Modifier.height(16.dp))
        Text(
            text = "01  CONNECT USB DATA CABLE\n02  ENABLE USB DEBUGGING\n03  RUSTPANEL AGENT RUNNING ON PC",
            color = InstrumentColors.InkMuted,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            lineHeight = 20.sp,
            letterSpacing = 0.8.sp
        )
        state.lastError?.let { err ->
            Spacer(Modifier.height(14.dp))
            Text(
                text = err,
                color = InstrumentColors.InkSecondary,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}
