package com.rustpanel.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import com.rustpanel.app.data.Formatters
import com.rustpanel.app.data.LyricsInfo
import com.rustpanel.app.data.MediaInfo
import com.rustpanel.app.data.MetricsSnapshot
import com.rustpanel.app.data.ProcessInfo
import com.rustpanel.app.ui.PaytechColors
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Smoothly interpolates live playback position every 250ms between 1-second PC snapshots
 * so synced lyrics highlight right on the beat.
 */
@Composable
fun rememberLivePlaybackPositionMs(media: MediaInfo?): Long {
    val basePos = media?.positionMs ?: 0L
    val playing = media?.playing == true
    val dur = media?.durationMs
    var pos by remember(basePos, playing, media?.title) { mutableLongStateOf(basePos) }

    LaunchedEffect(basePos, playing, media?.title) {
        pos = basePos
        if (!playing) return@LaunchedEffect
        val startElapsed = android.os.SystemClock.elapsedRealtime()
        while (true) {
            delay(250L)
            val next = basePos + (android.os.SystemClock.elapsedRealtime() - startElapsed)
            pos = if (dur != null && dur > 0L) next.coerceAtMost(dur) else next
        }
    }
    return pos
}

/**
 * Tab 2: Top 5 Heaviest PC Processes with safe 2-tap End Task confirmation.
 */
@Composable
fun ProcessesTab(
    processes: List<ProcessInfo>,
    onKillProcess: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    var armedPid by remember { mutableStateOf<Int?>(null) }

    // Auto-disarm confirmation after 3.5 seconds so accidental kills cannot happen
    LaunchedEffect(armedPid) {
        if (armedPid != null) {
            delay(3500L)
            armedPid = null
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (processes.isEmpty()) {
            CharcoalCard(modifier = Modifier.fillMaxWidth()) {
                Text("No active processes reported", color = PaytechColors.InkDim, fontSize = 13.sp)
            }
            return
        }

        processes.forEachIndexed { idx, proc ->
            val isArmed = armedPid == proc.pid
            val cardBg = if (idx == 0) PaytechColors.CardElevated else PaytechColors.CardDark
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(cardBg)
                    .border(1.dp, PaytechColors.CardBorder, RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (idx == 0) PaytechColors.Crimson else PaytechColors.TrackDark),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = String.format(Locale.US, "%02d", idx + 1),
                            color = PaytechColors.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = Formatters.cleanProcessName(proc.name),
                            color = PaytechColors.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "CPU ${String.format(Locale.US, "%.1f%%", proc.cpuPct)}  ·  RAM ${Formatters.bytesCompact(proc.memoryBytes)}  ·  PID ${proc.pid}",
                            color = PaytechColors.InkDim,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(Modifier.width(10.dp))

                if (proc.killable) {
                    val btnBg by animateColorAsState(
                        targetValue = if (isArmed) PaytechColors.Crimson else PaytechColors.TrackDark,
                        label = "killBg"
                    )
                    BouncyButton(
                        onClick = {
                            if (isArmed) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onKillProcess(proc.pid)
                                armedPid = null
                            } else {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                armedPid = proc.pid
                            }
                        },
                        background = btnBg,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.padding(0.dp)
                    ) {
                        Text(
                            text = if (isArmed) "Confirm" else "End",
                            color = PaytechColors.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(PaytechColors.TrackDark.copy(alpha = 0.6f))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "System",
                            color = PaytechColors.InkMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

/**
 * Tab 3: Paytech Hero Media & Audio Console.
 */
@Composable
fun MediaTab(
    media: MediaInfo?,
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

    val heroBg by animateColorAsState(
        targetValue = if (playing) PaytechColors.Crimson else PaytechColors.CardDark,
        label = "mediaHeroBg"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(heroBg)
                .then(
                    if (!playing) Modifier.border(1.dp, PaytechColors.CardBorder, RoundedCornerShape(22.dp))
                    else Modifier
                )
        ) {
            VerticalBarBackdrop(
                barColor = if (playing) PaytechColors.CrimsonDeep.copy(alpha = 0.65f) else PaytechColors.TrackDark.copy(alpha = 0.55f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LiveEqualizerBars(
                            playing = playing,
                            color = if (playing) PaytechColors.AmberGold else PaytechColors.InkDim
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = media?.app?.ifBlank { "NOW PLAYING" } ?: "NOW PLAYING",
                            color = if (playing) PaytechColors.White.copy(alpha = 0.85f) else PaytechColors.InkDim,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.sp
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(PaytechColors.BlackInk.copy(alpha = 0.25f))
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (playing) "Playing" else if (media != null) "Paused" else "Idle",
                            color = PaytechColors.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                Text(
                    text = media?.title?.ifBlank { "Nothing playing" } ?: "Nothing playing",
                    color = PaytechColors.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 27.sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = media?.artist?.ifBlank { "Play Spotify, YouTube, or any media on PC" }
                        ?: "Play Spotify, YouTube, or any media on PC",
                    color = if (playing) PaytechColors.White.copy(alpha = 0.78f) else PaytechColors.InkDim,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (media?.durationMs != null && media.durationMs > 0L) {
                    Spacer(Modifier.height(14.dp))
                    val pct = (livePositionMs.toFloat() / media.durationMs.toFloat() * 100f).coerceIn(0f, 100f)
                    PaytechProgressBar(
                        percent = pct,
                        activeColor = if (playing) PaytechColors.AmberGold else PaytechColors.White,
                        trackColor = if (playing) PaytechColors.CrimsonDeep else PaytechColors.TrackDark,
                        modifier = Modifier.fillMaxWidth().height(4.dp)
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = Formatters.formatDurationMs(livePositionMs),
                            color = if (playing) PaytechColors.White.copy(alpha = 0.75f) else PaytechColors.InkMuted,
                            fontSize = 10.sp
                        )
                        Text(
                            text = Formatters.formatDurationMs(media.durationMs),
                            color = if (playing) PaytechColors.White.copy(alpha = 0.75f) else PaytechColors.InkMuted,
                            fontSize = 10.sp
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BouncyButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onMediaAction("prev")
                        },
                        background = if (playing) PaytechColors.BlackInk.copy(alpha = 0.25f) else PaytechColors.CardElevated,
                        modifier = Modifier.size(50.dp)
                    ) {
                        PrevIcon(color = PaytechColors.White)
                    }

                    BouncyButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onMediaAction("play_pause")
                        },
                        background = PaytechColors.White,
                        modifier = Modifier.size(66.dp)
                    ) {
                        if (playing) {
                            PauseIcon(color = PaytechColors.Crimson, size = 24.dp)
                        } else {
                            PlayIcon(color = PaytechColors.BlackInk, size = 24.dp)
                        }
                    }

                    BouncyButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onMediaAction("next")
                        },
                        background = if (playing) PaytechColors.BlackInk.copy(alpha = 0.25f) else PaytechColors.CardElevated,
                        modifier = Modifier.size(50.dp)
                    ) {
                        NextIcon(color = PaytechColors.White)
                    }
                }
            }
        }

        CharcoalCard(modifier = Modifier.fillMaxWidth()) {
            VolumeCapsuleSlider(
                value = volume,
                muted = muted,
                onValueChange = onVolumeChange,
                onToggleMute = onToggleMute
            )
        }
    }
}

/**
 * Auto-scrolling Apple Music / Paytech style Synced Lyrics Panel.
 */
@Composable
fun SyncedLyricsCard(
    media: MediaInfo?,
    lyrics: LyricsInfo?,
    livePositionMs: Long,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val activeIdx = remember(lyrics, livePositionMs) {
        lyrics?.activeIndex(livePositionMs) ?: -1
    }

    LaunchedEffect(lyrics?.trackKey, activeIdx) {
        if (lyrics != null && lyrics.synced && activeIdx >= 0) {
            listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
        }
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(PaytechColors.CardDark)
            .border(1.dp, PaytechColors.CardBorder, RoundedCornerShape(20.dp))
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "LYRICS",
                color = PaytechColors.InkDim,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            val badge = when {
                lyrics?.synced == true -> "SYNCED"
                lyrics != null -> "PLAIN"
                media != null -> "LRCLIB"
                else -> "IDLE"
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (lyrics?.synced == true) PaytechColors.CrimsonSoft else PaytechColors.TrackDark)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = badge,
                    color = if (lyrics?.synced == true) PaytechColors.Crimson else PaytechColors.InkMuted,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        if (media == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Play a song on your PC to see live lyrics", color = PaytechColors.InkMuted, fontSize = 13.sp)
            }
        } else if (lyrics == null || lyrics.lines.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = media.title,
                        color = PaytechColors.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Searching synced lyrics (or instrumental)...",
                        color = PaytechColors.InkMuted,
                        fontSize = 12.sp
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(lyrics.lines) { idx, line ->
                    val isActive = lyrics.synced && idx == activeIdx
                    val isPast = lyrics.synced && activeIdx >= 0 && idx < activeIdx
                    val textColor by animateColorAsState(
                        targetValue = when {
                            isActive -> PaytechColors.White
                            isPast -> PaytechColors.InkMuted
                            else -> PaytechColors.InkDim
                        },
                        label = "lyricCol"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isActive) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(22.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(PaytechColors.Crimson)
                            )
                            Spacer(Modifier.width(10.dp))
                        }
                        Text(
                            text = line.text,
                            color = textColor,
                            fontSize = if (isActive) 19.sp else 15.sp,
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                            lineHeight = if (isActive) 25.sp else 21.sp
                        )
                    }
                }
            }
        }
    }
}

data class PomodoroState(
    val isBreak: Boolean = false,
    val running: Boolean = false,
    val remainingSecs: Int = 25 * 60
) {
    val totalSecs: Int get() = if (isBreak) 5 * 60 else 25 * 60
    val progressPct: Float get() = ((totalSecs - remainingSecs).toFloat() / totalSecs.toFloat() * 100f).coerceIn(0f, 100f)
}

/**
 * Tab 4: Editorial Two-Tone Desk Clock + Pomodoro Focus Timer + Mini PC Stat Strip.
 */
@Composable
fun FocusTab(
    snapshot: MetricsSnapshot,
    pomodoro: PomodoroState,
    onToggleRun: () -> Unit,
    onReset: () -> Unit,
    onSwitchMode: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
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
    val dateStr = remember(date) { SimpleDateFormat("EEEE, dd MMM", Locale.getDefault()).format(date) }

    val pomoMins = pomodoro.remainingSecs / 60
    val pomoSecs = pomodoro.remainingSecs % 60
    val pomoActiveFocus = pomodoro.running && !pomodoro.isBreak
    val pomoBg by animateColorAsState(
        targetValue = if (pomoActiveFocus) PaytechColors.Crimson else PaytechColors.CardDark,
        label = "pomoBg"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Two-Tone Editorial Desk Clock (White hours + Dim gray minutes, matching Paytech typography)
        CharcoalCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = hourStr,
                            color = PaytechColors.White,
                            fontSize = 58.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-2).sp
                        )
                        Text(
                            text = ":$minStr",
                            color = PaytechColors.InkDim,
                            fontSize = 58.sp,
                            fontWeight = FontWeight.Light,
                            letterSpacing = (-2).sp
                        )
                    }
                    Text(
                        text = dateStr,
                        color = PaytechColors.InkDim,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                // Compact Live PC Status column on the right
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MiniStatBadge("CPU", "${snapshot.cpu.usagePct.roundToInt()}%")
                    snapshot.gpus.firstOrNull()?.tempC?.let { t ->
                        MiniStatBadge("GPU", "${t.roundToInt()}°C")
                    }
                    snapshot.battery?.let { b ->
                        MiniStatBadge("BAT", "${b.percent}%")
                    }
                }
            }
        }

        // Pomodoro Focus Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(pomoBg)
                .then(
                    if (!pomoActiveFocus) Modifier.border(1.dp, PaytechColors.CardBorder, RoundedCornerShape(22.dp))
                    else Modifier
                )
                .padding(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (pomodoro.isBreak) "Short Break" else "Focus Session",
                    color = if (pomoActiveFocus) PaytechColors.White else PaytechColors.InkDim,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ModeChip("25m", !pomodoro.isBreak, pomoActiveFocus) { onSwitchMode(false) }
                    ModeChip("5m", pomodoro.isBreak, pomoActiveFocus) { onSwitchMode(true) }
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = String.format(Locale.US, "%02d:%02d", pomoMins, pomoSecs),
                    color = PaytechColors.White,
                    fontSize = 44.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-1.5).sp
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BouncyButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onReset()
                        },
                        background = if (pomoActiveFocus) PaytechColors.BlackInk.copy(alpha = 0.25f) else PaytechColors.CardElevated,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = "Reset",
                            color = PaytechColors.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }

                    BouncyButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onToggleRun()
                        },
                        background = PaytechColors.White,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = if (pomodoro.running) "Pause" else "Start",
                            color = if (pomoActiveFocus) PaytechColors.Crimson else PaytechColors.BlackInk,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            PaytechProgressBar(
                percent = pomodoro.progressPct,
                activeColor = if (pomoActiveFocus) PaytechColors.AmberGold else PaytechColors.Crimson,
                trackColor = if (pomoActiveFocus) PaytechColors.CrimsonDeep else PaytechColors.TrackDark,
                modifier = Modifier.fillMaxWidth().height(6.dp)
            )
        }
    }
}

@Composable
private fun MiniStatBadge(label: String, value: String) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(PaytechColors.CardElevated)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = PaytechColors.InkMuted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        Text(value, color = PaytechColors.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ModeChip(label: String, selected: Boolean, onCrimson: Boolean, onClick: () -> Unit) {
    val bg = when {
        selected && onCrimson -> PaytechColors.White
        selected -> PaytechColors.Crimson
        onCrimson -> PaytechColors.BlackInk.copy(alpha = 0.22f)
        else -> PaytechColors.CardElevated
    }
    val fg = when {
        selected && onCrimson -> PaytechColors.Crimson
        else -> PaytechColors.White
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(label, color = fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun Float.roundToInt(): Int = kotlin.math.round(this).toInt()
