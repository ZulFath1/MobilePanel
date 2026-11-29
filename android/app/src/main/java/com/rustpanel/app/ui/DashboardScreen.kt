package com.rustpanel.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.rustpanel.app.data.ConnectionStatus
import com.rustpanel.app.data.DashboardState
import com.rustpanel.app.data.MetricsSnapshot
import com.rustpanel.app.ui.components.AppVolumeMixerCard
import com.rustpanel.app.ui.components.AwakeIcon
import com.rustpanel.app.ui.components.BouncyButton
import com.rustpanel.app.ui.components.BrightnessAndTimerCard
import com.rustpanel.app.ui.components.CharcoalCpuCard
import com.rustpanel.app.ui.components.CharcoalStorageCard
import com.rustpanel.app.ui.components.ClipboardSyncCard
import com.rustpanel.app.ui.components.CockpitMediaTile
import com.rustpanel.app.ui.components.CrimsonGpuHeroCard
import com.rustpanel.app.ui.components.DeskClockTile
import com.rustpanel.app.ui.components.DimIcon
import com.rustpanel.app.ui.components.FocusTab
import com.rustpanel.app.ui.components.HardwareAlertStrip
import com.rustpanel.app.ui.components.MediaTab
import com.rustpanel.app.ui.components.PomodoroState
import com.rustpanel.app.ui.components.ProcessesTab
import com.rustpanel.app.ui.components.StreamDeckCard
import com.rustpanel.app.ui.components.SyncedLyricsCard
import com.rustpanel.app.ui.components.SystemVitalsTile
import com.rustpanel.app.ui.components.VirtualTrackpadScreen
import com.rustpanel.app.ui.components.WhitePowerCard
import com.rustpanel.app.ui.components.WifiIcon
import com.rustpanel.app.ui.components.rememberLivePlaybackPositionMs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * True Zero-Chrome 2nd-Screen Desk Display:
 * - No AppBar header, no bottom navigation bar.
 * - Full-bleed edge-to-edge swipeable pages (HorizontalPager):
 *     Page 0: Cockpit (Clock + GPU + CPU + Battery + RAM/Net/Disk + Media/Vol — zero scroll!)
 *     Page 1: Full Media Stage + Pomodoro Focus Timer
 *     Page 2: Top 5 Heavy Processes (Safe End Task) + Storage Details
 * - Tap the Clock tile anytime to open the Quick Settings overlay (Wi-Fi / Keep Awake / Dim).
 */
@Composable
fun DashboardScreen(
    state: DashboardState,
    keepScreenOn: Boolean,
    autoDimEnabled: Boolean,
    isDimmedNow: Boolean,
    onToggleKeepScreenOn: () -> Unit,
    onToggleAutoDim: () -> Unit,
    onMediaAction: (String) -> Unit,
    onVolumeChange: (Int, Boolean) -> Unit,
    onToggleMute: () -> Unit,
    onToggleMicMute: () -> Unit,
    onAppVolume: (Int, Int, Boolean) -> Unit,
    onToggleAppMute: (Int) -> Unit,
    onKillProcess: (Int) -> Unit,
    onMouseMove: (Int, Int) -> Unit,
    onMouseClick: (String) -> Unit,
    onMouseButton: (String, Boolean) -> Unit,
    onMouseScroll: (Int, Int) -> Unit,
    onKeyText: (String) -> Unit,
    onKeyPress: (String) -> Unit,
    onHotkey: (List<String>) -> Unit,
    onQuickAction: (String) -> Unit,
    onLaunchApp: (String) -> Unit,
    onSendClipboard: (String, Boolean) -> Unit,
    onBrightness: (Int, Boolean) -> Unit,
    onPowerTimer: (String, Int) -> Unit,
    onSaveWifi: (String, Int, String) -> String?,
    onClearWifi: () -> Unit
) {
    var pomodoro by remember { mutableStateOf(PomodoroState()) }
    var showQuickSettings by remember { mutableStateOf(false) }
    var showWifiDialog by remember { mutableStateOf(false) }
    val pagerState = rememberPagerState(pageCount = { 4 })
    val pagerScope = rememberCoroutineScope()
    val contentAlpha by animateFloatAsState(
        targetValue = if (isDimmedNow) 0.58f else 1f,
        animationSpec = tween(durationMillis = 600),
        label = "idleDimAlpha"
    )

    LaunchedEffect(pomodoro.running) {
        while (pomodoro.running) {
            delay(1000L)
            pomodoro = if (pomodoro.remainingSecs > 1) {
                pomodoro.copy(remainingSecs = pomodoro.remainingSecs - 1)
            } else {
                val nextBreak = !pomodoro.isBreak
                PomodoroState(
                    isBreak = nextBreak,
                    running = false,
                    remainingSecs = if (nextBreak) 5 * 60 else 25 * 60
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PaytechColors.Canvas)
            .systemBarsPadding()
    ) {
        val snap = state.snapshot
        if (snap == null) {
            StandbyView(
                state = state,
                onOpenWifi = { showWifiDialog = true }
            )
        } else {
            val livePosMs = rememberLivePlaybackPositionMs(snap.media)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(contentAlpha)
            ) {
                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = pagerState.currentPage != 3,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) { page ->
                    when (page) {
                        0 -> CockpitScreen(
                            state = state,
                            snap = snap,
                            livePosMs = livePosMs,
                            onOpenSettings = { showQuickSettings = true },
                            onMediaAction = onMediaAction,
                            onVolumeChange = onVolumeChange,
                            onToggleMute = onToggleMute
                        )
                        1 -> MediaAndFocusScreen(
                            snap = snap,
                            livePosMs = livePosMs,
                            pomodoro = pomodoro,
                            onMediaAction = onMediaAction,
                            onVolumeChange = onVolumeChange,
                            onToggleMute = onToggleMute,
                            onToggleMicMute = onToggleMicMute,
                            onAppVolume = onAppVolume,
                            onToggleAppMute = onToggleAppMute,
                            onToggleRun = { pomodoro = pomodoro.copy(running = !pomodoro.running) },
                            onReset = {
                                pomodoro = PomodoroState(
                                    isBreak = pomodoro.isBreak,
                                    running = false,
                                    remainingSecs = if (pomodoro.isBreak) 5 * 60 else 25 * 60
                                )
                            },
                            onSwitchMode = { toBreak ->
                                pomodoro = PomodoroState(
                                    isBreak = toBreak,
                                    running = false,
                                    remainingSecs = if (toBreak) 5 * 60 else 25 * 60
                                )
                            }
                        )
                        2 -> CommandCenterScreen(
                            snap = snap,
                            onKillProcess = onKillProcess,
                            onQuickAction = onQuickAction,
                            onLaunchApp = onLaunchApp,
                            onSendClipboard = onSendClipboard,
                            onBrightness = onBrightness,
                            onPowerTimer = onPowerTimer
                        )
                        else -> VirtualTrackpadScreen(
                            isLive = state.status == ConnectionStatus.CONNECTED,
                            onExitTrackpad = {
                                pagerScope.launch { pagerState.animateScrollToPage(0) }
                            },
                            onMouseMove = onMouseMove,
                            onMouseClick = onMouseClick,
                            onMouseButton = onMouseButton,
                            onMouseScroll = onMouseScroll,
                            onKeyText = onKeyText,
                            onKeyPress = onKeyPress,
                            onHotkey = onHotkey
                        )
                    }
                }

                // Ultra-minimal tappable 4-dot page indicator along bottom edge (zero navbar chrome)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(4) { idx ->
                        val active = pagerState.currentPage == idx
                        Box(
                            modifier = Modifier
                                .clickable {
                                    pagerScope.launch { pagerState.animateScrollToPage(idx) }
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .height(4.dp)
                                    .width(if (active) 16.dp else 4.dp)
                                    .clip(CircleShape)
                                    .background(if (active) PaytechColors.Crimson else PaytechColors.CardBorder)
                            )
                        }
                    }
                }
            }
        }

        if (showQuickSettings) {
            QuickSettingsDialog(
                keepScreenOn = keepScreenOn,
                autoDimEnabled = autoDimEnabled,
                wifiHost = state.wifiConfig?.host,
                onDismiss = { showQuickSettings = false },
                onToggleKeepScreenOn = onToggleKeepScreenOn,
                onToggleAutoDim = onToggleAutoDim,
                onOpenTrackpad = {
                    showQuickSettings = false
                    pagerScope.launch { pagerState.animateScrollToPage(3) }
                },
                onOpenWifi = {
                    showQuickSettings = false
                    showWifiDialog = true
                }
            )
        }

        if (showWifiDialog) {
            WifiSettingsDialog(
                initialHost = state.wifiConfig?.host.orEmpty(),
                initialPort = (state.wifiConfig?.port ?: 18765).toString(),
                initialCode = state.wifiConfig?.pairCode.orEmpty(),
                hasSaved = state.wifiConfig != null,
                onDismiss = { showWifiDialog = false },
                onSave = { host, port, code ->
                    val err = onSaveWifi(host, port, code)
                    if (err == null) showWifiDialog = false
                    err
                },
                onClear = {
                    onClearWifi()
                    showWifiDialog = false
                }
            )
        }
    }
}

/**
 * Page 0: Full-bleed zero-scroll 2nd-Screen Cockpit (adapts cleanly to Landscape & Portrait).
 */
@Composable
private fun CockpitScreen(
    state: DashboardState,
    snap: MetricsSnapshot,
    livePosMs: Long,
    onOpenSettings: () -> Unit,
    onMediaAction: (String) -> Unit,
    onVolumeChange: (Int, Boolean) -> Unit,
    onToggleMute: () -> Unit
) {
    val isLive = state.status == ConnectionStatus.CONNECTED
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 2.dp)
    ) {
        HardwareAlertStrip(snap = snap)
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val isLandscape = maxWidth >= 560.dp
        if (isLandscape) {
            // Landscape 2nd Screen: Left (Clock + Media/Vol) | Right (GPU/CPU + Battery/Vitals)
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.39f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DeskClockTile(
                        hostName = snap.host.name,
                        transport = state.transport,
                        isLive = isLive,
                        compact = false,
                        onOpenSettings = onOpenSettings,
                        modifier = Modifier
                            .weight(0.50f)
                            .fillMaxWidth()
                    )
                    CockpitMediaTile(
                        media = snap.media,
                        lyrics = snap.lyrics,
                        livePositionMs = livePosMs,
                        audio = snap.audio,
                        onMediaAction = onMediaAction,
                        onVolumeChange = onVolumeChange,
                        onToggleMute = onToggleMute,
                        modifier = Modifier
                            .weight(0.50f)
                            .fillMaxWidth()
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(0.61f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .weight(0.54f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CrimsonGpuHeroCard(
                            gpus = snap.gpus,
                            history = state.gpuHistory,
                            modifier = Modifier
                                .weight(1.05f)
                                .fillMaxHeight()
                        )
                        CharcoalCpuCard(
                            cpu = snap.cpu,
                            history = state.cpuHistory,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                    Row(
                        modifier = Modifier
                            .weight(0.46f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        WhitePowerCard(
                            battery = snap.battery,
                            memory = snap.memory,
                            modifier = Modifier
                                .weight(0.85f)
                                .fillMaxHeight()
                        )
                        SystemVitalsTile(
                            memory = snap.memory,
                            network = snap.network,
                            disks = snap.disks,
                            modifier = Modifier
                                .weight(1.25f)
                                .fillMaxHeight()
                        )
                    }
                }
            }
        } else {
            // Portrait Full-Viewport 2nd Screen (zero scroll!)
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DeskClockTile(
                    hostName = snap.host.name,
                    transport = state.transport,
                    isLive = isLive,
                    compact = true,
                    onOpenSettings = onOpenSettings,
                    modifier = Modifier
                        .weight(0.20f)
                        .fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .weight(0.30f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CrimsonGpuHeroCard(
                        gpus = snap.gpus,
                        history = state.gpuHistory,
                        modifier = Modifier
                            .weight(1.1f)
                            .fillMaxHeight()
                    )
                    WhitePowerCard(
                        battery = snap.battery,
                        memory = snap.memory,
                        modifier = Modifier
                            .weight(0.9f)
                            .fillMaxHeight()
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(0.28f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CharcoalCpuCard(
                        cpu = snap.cpu,
                        history = state.cpuHistory,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                    SystemVitalsTile(
                        memory = snap.memory,
                        network = snap.network,
                        disks = snap.disks,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }

                CockpitMediaTile(
                    media = snap.media,
                    lyrics = snap.lyrics,
                    livePositionMs = livePosMs,
                    audio = snap.audio,
                    onMediaAction = onMediaAction,
                    onVolumeChange = onVolumeChange,
                    onToggleMute = onToggleMute,
                    modifier = Modifier
                        .weight(0.22f)
                        .fillMaxWidth()
                )
            }
        }
        }
    }
}

/**
 * Page 1: Full Media Stage + Synced Lyrics / Per-App Volume Mixer / Pomodoro Focus.
 */
@Composable
private fun MediaAndFocusScreen(
    snap: MetricsSnapshot,
    livePosMs: Long,
    pomodoro: PomodoroState,
    onMediaAction: (String) -> Unit,
    onVolumeChange: (Int, Boolean) -> Unit,
    onToggleMute: () -> Unit,
    onToggleMicMute: () -> Unit,
    onAppVolume: (Int, Int, Boolean) -> Unit,
    onToggleAppMute: (Int) -> Unit,
    onToggleRun: () -> Unit,
    onReset: () -> Unit,
    onSwitchMode: (Boolean) -> Unit
) {
    // 0 = Synced Lyrics, 1 = Per-App Volume Mixer, 2 = Pomodoro Focus
    var pane by remember { mutableStateOf(0) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        val isLandscape = maxWidth >= 560.dp
        if (isLandscape) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.95f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MediaTab(
                        media = snap.media,
                        livePositionMs = livePosMs,
                        audio = snap.audio,
                        onMediaAction = onMediaAction,
                        onVolumeChange = onVolumeChange,
                        onToggleMute = onToggleMute
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PaneSwitchPill("Lyrics", pane == 0, Modifier.weight(1f)) { pane = 0 }
                        PaneSwitchPill("Mixer", pane == 1, Modifier.weight(1f)) { pane = 1 }
                        PaneSwitchPill("Focus", pane == 2, Modifier.weight(1f)) { pane = 2 }
                    }
                }

                when (pane) {
                    1 -> Column(
                        modifier = Modifier
                            .weight(1.05f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                    ) {
                        AppVolumeMixerCard(
                            audio = snap.audio,
                            sessions = snap.audioSessions,
                            onToggleMicMute = onToggleMicMute,
                            onAppVolume = onAppVolume,
                            onToggleAppMute = onToggleAppMute,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    2 -> Column(
                        modifier = Modifier
                            .weight(1.05f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                    ) {
                        FocusTab(
                            snapshot = snap,
                            pomodoro = pomodoro,
                            onToggleRun = onToggleRun,
                            onReset = onReset,
                            onSwitchMode = onSwitchMode
                        )
                    }
                    else -> SyncedLyricsCard(
                        media = snap.media,
                        lyrics = snap.lyrics,
                        livePositionMs = livePosMs,
                        modifier = Modifier
                            .weight(1.05f)
                            .fillMaxHeight()
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MediaTab(
                    media = snap.media,
                    livePositionMs = livePosMs,
                    audio = snap.audio,
                    onMediaAction = onMediaAction,
                    onVolumeChange = onVolumeChange,
                    onToggleMute = onToggleMute
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PaneSwitchPill("Lyrics", pane == 0, Modifier.weight(1f)) { pane = 0 }
                    PaneSwitchPill("Mixer", pane == 1, Modifier.weight(1f)) { pane = 1 }
                    PaneSwitchPill("Focus", pane == 2, Modifier.weight(1f)) { pane = 2 }
                }
                when (pane) {
                    1 -> Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                    ) {
                        AppVolumeMixerCard(
                            audio = snap.audio,
                            sessions = snap.audioSessions,
                            onToggleMicMute = onToggleMicMute,
                            onAppVolume = onAppVolume,
                            onToggleAppMute = onToggleAppMute,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    2 -> Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                    ) {
                        FocusTab(
                            snapshot = snap,
                            pomodoro = pomodoro,
                            onToggleRun = onToggleRun,
                            onReset = onReset,
                            onSwitchMode = onSwitchMode
                        )
                    }
                    else -> SyncedLyricsCard(
                        media = snap.media,
                        lyrics = snap.lyrics,
                        livePositionMs = livePosMs,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun PaneSwitchPill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) PaytechColors.White else PaytechColors.CardDark)
            .border(1.dp, if (selected) PaytechColors.White else PaytechColors.CardBorder, shape)
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) PaytechColors.BlackInk else PaytechColors.InkDim,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

/**
 * Page 2: Command Center — Mini Stream Deck & Power Controls / Local Clipboard Sync / Processes & Storage.
 */
@Composable
private fun CommandCenterScreen(
    snap: MetricsSnapshot,
    onKillProcess: (Int) -> Unit,
    onQuickAction: (String) -> Unit,
    onLaunchApp: (String) -> Unit,
    onSendClipboard: (String, Boolean) -> Unit,
    onBrightness: (Int, Boolean) -> Unit,
    onPowerTimer: (String, Int) -> Unit
) {
    // 0 = Deck & Power, 1 = Clipboard Sync, 2 = Processes & Storage
    var section by remember { mutableStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PaneSwitchPill("Deck & Power", section == 0, Modifier.weight(1f)) { section = 0 }
            PaneSwitchPill("Clipboard", section == 1, Modifier.weight(1f)) { section = 1 }
            PaneSwitchPill("Processes", section == 2, Modifier.weight(1f)) { section = 2 }
        }

        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val isLandscape = maxWidth >= 560.dp
            when (section) {
                0 -> {
                    if (isLandscape) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            StreamDeckCard(
                                micMuted = snap.audio?.micMuted == true,
                                onQuickAction = onQuickAction,
                                onLaunchApp = onLaunchApp,
                                modifier = Modifier.weight(1.2f)
                            )
                            BrightnessAndTimerCard(
                                brightnessPct = snap.brightnessPct,
                                powerTimer = snap.powerTimer,
                                onBrightness = onBrightness,
                                onPowerTimer = onPowerTimer,
                                modifier = Modifier.weight(0.8f)
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            StreamDeckCard(
                                micMuted = snap.audio?.micMuted == true,
                                onQuickAction = onQuickAction,
                                onLaunchApp = onLaunchApp,
                                modifier = Modifier.fillMaxWidth()
                            )
                            BrightnessAndTimerCard(
                                brightnessPct = snap.brightnessPct,
                                powerTimer = snap.powerTimer,
                                onBrightness = onBrightness,
                                onPowerTimer = onPowerTimer,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
                1 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                    ) {
                        ClipboardSyncCard(
                            pcClipboard = snap.clipboard,
                            onSendClipboard = onSendClipboard,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                else -> {
                    if (isLandscape) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ProcessesTab(
                                processes = snap.topProcesses,
                                onKillProcess = onKillProcess,
                                modifier = Modifier.weight(1.35f)
                            )
                            CharcoalStorageCard(
                                disks = snap.disks,
                                modifier = Modifier.weight(0.65f)
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ProcessesTab(processes = snap.topProcesses, onKillProcess = onKillProcess)
                            CharcoalStorageCard(disks = snap.disks, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickSettingsDialog(
    keepScreenOn: Boolean,
    autoDimEnabled: Boolean,
    wifiHost: String?,
    onDismiss: () -> Unit,
    onToggleKeepScreenOn: () -> Unit,
    onToggleAutoDim: () -> Unit,
    onOpenTrackpad: () -> Unit,
    onOpenWifi: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(PaytechColors.CardDark)
                .border(1.dp, PaytechColors.CardBorder, RoundedCornerShape(22.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Display Controls", color = PaytechColors.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("Swipe left/right or tap bottom dots to switch screens. Tap the clock anytime for controls.", color = PaytechColors.InkDim, fontSize = 12.sp)
            Spacer(Modifier.height(4.dp))

            QuickSettingRow(
                label = "Virtual Trackpad",
                status = "Open →",
                active = true,
                onClick = onOpenTrackpad
            ) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .border(1.5.dp, PaytechColors.Crimson, RoundedCornerShape(4.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(PaytechColors.Crimson)
                    )
                }
            }

            QuickSettingRow(
                label = "Auto-Dim (10s)",
                status = if (autoDimEnabled) "ON" else "OFF",
                active = autoDimEnabled,
                onClick = onToggleAutoDim
            ) { DimIcon(active = autoDimEnabled) }

            QuickSettingRow(
                label = "Keep Screen On",
                status = if (keepScreenOn) "ON" else "OFF",
                active = keepScreenOn,
                onClick = onToggleKeepScreenOn
            ) { AwakeIcon(active = keepScreenOn) }

            QuickSettingRow(
                label = "Local Wi-Fi",
                status = wifiHost ?: "Set up",
                active = wifiHost != null,
                onClick = onOpenWifi
            ) { WifiIcon(active = wifiHost != null) }
        }
    }
}

@Composable
private fun QuickSettingRow(
    label: String,
    status: String,
    active: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) PaytechColors.CrimsonSoft else PaytechColors.CardElevated)
            .border(1.dp, if (active) PaytechColors.Crimson else PaytechColors.CardBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            icon()
            Spacer(Modifier.width(10.dp))
            Text(label, color = PaytechColors.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(
            text = status,
            color = if (active) PaytechColors.Crimson else PaytechColors.InkDim,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun StandbyView(
    state: DashboardState,
    onOpenWifi: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .clip(RoundedCornerShape(24.dp))
                .background(PaytechColors.CardDark)
                .border(1.dp, PaytechColors.CardBorder, RoundedCornerShape(24.dp))
                .padding(24.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(PaytechColors.Crimson)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text("2ND SCREEN STANDBY", color = PaytechColors.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(14.dp))
            Text("Waiting for your PC", color = PaytechColors.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Connect over local Wi-Fi or USB debugging while RustPanel runs in your Windows System Tray.",
                color = PaytechColors.InkDim,
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
            state.lastError?.let { err ->
                Spacer(Modifier.height(10.dp))
                Text(err, color = PaytechColors.AmberGold, fontSize = 11.sp)
            }
            Spacer(Modifier.height(18.dp))
            BouncyButton(
                onClick = onOpenWifi,
                background = PaytechColors.White,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (state.wifiConfig != null) "Edit Local Wi-Fi (${state.wifiConfig.host})" else "Connect via Local Wi-Fi",
                    color = PaytechColors.BlackInk,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun WifiSettingsDialog(
    initialHost: String,
    initialPort: String,
    initialCode: String,
    hasSaved: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, Int, String) -> String?,
    onClear: () -> Unit
) {
    var host by remember { mutableStateOf(initialHost) }
    var portText by remember { mutableStateOf(initialPort) }
    var code by remember { mutableStateOf(initialCode) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = PaytechColors.Crimson,
        unfocusedBorderColor = PaytechColors.CardBorder,
        focusedTextColor = PaytechColors.White,
        unfocusedTextColor = PaytechColors.White,
        focusedLabelColor = PaytechColors.Crimson,
        unfocusedLabelColor = PaytechColors.InkDim,
        cursorColor = PaytechColors.Crimson
    )

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(PaytechColors.CardDark)
                .border(1.dp, PaytechColors.CardBorder, RoundedCornerShape(22.dp))
                .padding(20.dp)
        ) {
            Text("Local Wi-Fi", color = PaytechColors.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text("Right-click RustPanel in Windows Tray → Show Wi-Fi Pair Info.", color = PaytechColors.InkDim, fontSize = 12.sp)
            Spacer(Modifier.height(14.dp))

            OutlinedTextField(
                value = host,
                onValueChange = { host = it; errorMsg = null },
                label = { Text("PC Local IP (e.g. 192.168.1.2)") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = code,
                onValueChange = { code = it; errorMsg = null },
                label = { Text("Pair Code (XXXX-XXXX-XXXX)") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = portText,
                onValueChange = { portText = it.filter { ch -> ch.isDigit() }; errorMsg = null },
                label = { Text("Port (default 18765)") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            errorMsg?.let { err ->
                Spacer(Modifier.height(8.dp))
                Text(err, color = PaytechColors.Crimson, fontSize = 11.sp)
            }

            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (hasSaved) {
                    BouncyButton(
                        onClick = onClear,
                        background = PaytechColors.TrackDark,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "Forget",
                            color = PaytechColors.InkDim,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(vertical = 11.dp)
                        )
                    }
                }
                BouncyButton(
                    onClick = {
                        val p = portText.toIntOrNull() ?: 18765
                        errorMsg = onSave(host, p, code)
                    },
                    background = PaytechColors.Crimson,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1.4f)
                ) {
                    Text(
                        text = "Save & Connect",
                        color = PaytechColors.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(vertical = 11.dp)
                    )
                }
            }
        }
    }
}
