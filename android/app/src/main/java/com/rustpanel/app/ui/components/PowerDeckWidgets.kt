package com.rustpanel.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.rustpanel.app.data.AudioInfo
import com.rustpanel.app.data.AudioSessionInfo
import com.rustpanel.app.data.ClipboardInfo
import com.rustpanel.app.data.Formatters
import com.rustpanel.app.data.MetricsSnapshot
import com.rustpanel.app.data.PowerTimerInfo
import com.rustpanel.app.ui.PaytechColors

/**
 * Slim hardware thermal/RAM/battery guard banner for Cockpit Page 0.
 * Renders zero space when all vitals are healthy.
 */
@Composable
fun HardwareAlertStrip(
    snap: MetricsSnapshot,
    modifier: Modifier = Modifier
) {
    val alerts = remember(snap.gpus, snap.memory, snap.battery) {
        buildList {
            val gpuTemp = snap.gpus.firstOrNull()?.tempC
            if (gpuTemp != null && gpuTemp >= 85f) {
                add(Pair("GPU ${gpuTemp.toInt()}°C · HOT", true))
            }
            val bat = snap.battery
            if (bat != null && !bat.pluggedIn && bat.percent <= 20) {
                add(Pair("BATTERY ${bat.percent}% · PLUG IN", true))
            }
            if (snap.memory.usagePct >= 90f) {
                add(Pair("RAM ${snap.memory.usagePct.toInt()}% · HIGH", false))
            }
        }
    }
    if (alerts.isEmpty()) return

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        alerts.forEach { (label, critical) ->
            val bg = if (critical) PaytechColors.Crimson else PaytechColors.AmberGold
            val fg = if (critical) PaytechColors.White else PaytechColors.BlackInk
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(bg)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(fg)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = label,
                    color = fg,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.7.sp
                )
            }
        }
    }
}

/**
 * Per-App Windows Volume Mixer + Global Mic Mute toggle.
 */
@Composable
fun AppVolumeMixerCard(
    audio: AudioInfo?,
    sessions: List<AudioSessionInfo>,
    onToggleMicMute: () -> Unit,
    onAppVolume: (Int, Int, Boolean) -> Unit,
    onToggleAppMute: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(22.dp)
    val micMuted = audio?.micMuted == true

    Column(
        modifier = modifier
            .clip(shape)
            .background(PaytechColors.CardDark)
            .border(1.dp, PaytechColors.CardBorder, shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "APP VOLUME MIXER",
                    color = PaytechColors.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp
                )
                Text(
                    text = "${sessions.size} audio app(s) detected",
                    color = PaytechColors.InkDim,
                    fontSize = 11.sp
                )
            }

            if (audio?.micMuted != null) {
                val pillShape = RoundedCornerShape(10.dp)
                Box(
                    modifier = Modifier
                        .clip(pillShape)
                        .background(if (micMuted) PaytechColors.Crimson else PaytechColors.CardElevated)
                        .border(
                            1.dp,
                            if (micMuted) PaytechColors.Crimson else PaytechColors.CardBorder,
                            pillShape
                        )
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onToggleMicMute()
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = if (micMuted) "MIC MUTED" else "MIC LIVE",
                        color = if (micMuted) PaytechColors.White else PaytechColors.AmberGold,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                }
            }
        }

        if (sessions.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(PaytechColors.CardElevated)
                    .padding(18.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Play audio in Spotify, Chrome, Discord, or games to adjust each app here.",
                    color = PaytechColors.InkDim,
                    fontSize = 12.sp
                )
            }
        } else {
            sessions.forEach { sess ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(PaytechColors.CardElevated)
                        .border(1.dp, PaytechColors.CardBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            sess.muted -> PaytechColors.InkMuted
                                            sess.active -> PaytechColors.Crimson
                                            else -> PaytechColors.AmberGold
                                        }
                                    )
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = sess.name,
                                color = PaytechColors.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (sess.muted) "MUTE" else "${sess.volumePct}%",
                                color = if (sess.muted) PaytechColors.Crimson else PaytechColors.InkDim,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (sess.muted) PaytechColors.Crimson else PaytechColors.CardDark)
                                    .border(1.dp, PaytechColors.CardBorder, RoundedCornerShape(8.dp))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onToggleAppMute(sess.pid)
                                    }
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (sess.muted) "UNMUTE" else "MUTE",
                                    color = PaytechColors.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    CompactCapsuleSlider(
                        value = if (sess.muted) 0 else sess.volumePct,
                        fillColor = if (sess.muted) PaytechColors.InkMuted else PaytechColors.Crimson,
                        onValueChange = { v, force -> onAppVolume(sess.pid, v, force) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

/**
 * Mini Stream Deck / Macro Pad + Quick App Launcher.
 */
@Composable
fun StreamDeckCard(
    micMuted: Boolean,
    onQuickAction: (String) -> Unit,
    onLaunchApp: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(22.dp)

    val actions = listOf(
        Triple("SNIP", "Screenshot", "screenshot"),
        Triple("LOCK", "Lock PC", "lock"),
        Triple(if (micMuted) "MUTED" else "MIC", "Mic Toggle", "mic_mute"),
        Triple("DESK", "Desktop", "desktop"),
        Triple("SWITCH", "Alt+Tab", "alt_tab"),
        Triple("VIEW", "Task View", "task_view"),
        Triple("UNDO", "Ctrl+Z", "undo"),
        Triple("SAVE", "Ctrl+S", "save")
    )

    val apps = listOf(
        Pair("Chrome", "chrome"),
        Pair("Spotify", "spotify"),
        Pair("VS Code", "vscode"),
        Pair("Terminal", "terminal"),
        Pair("Files", "explorer"),
        Pair("Calc", "calc")
    )

    Column(
        modifier = modifier
            .clip(shape)
            .background(PaytechColors.CardDark)
            .border(1.dp, PaytechColors.CardBorder, shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "MACRO DECK",
            color = PaytechColors.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp
        )

        actions.chunked(4).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowItems.forEach { (badge, title, cmd) ->
                    val highlighted = cmd == "mic_mute" && micMuted
                    val tileShape = RoundedCornerShape(14.dp)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(tileShape)
                            .background(if (highlighted) PaytechColors.Crimson else PaytechColors.CardElevated)
                            .border(
                                1.dp,
                                if (highlighted) PaytechColors.Crimson else PaytechColors.CardBorder,
                                tileShape
                            )
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onQuickAction(cmd)
                            }
                            .padding(horizontal = 8.dp, vertical = 11.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = badge,
                            color = if (highlighted) PaytechColors.White else PaytechColors.AmberGold,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.8.sp
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = title,
                            color = PaytechColors.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(2.dp))
        Text(
            text = "LAUNCH APP",
            color = PaytechColors.InkDim,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.0.sp
        )

        apps.chunked(3).forEach { rowApps ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowApps.forEach { (label, appKey) ->
                    val pillShape = RoundedCornerShape(12.dp)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(pillShape)
                            .background(PaytechColors.Canvas)
                            .border(1.dp, PaytechColors.CardBorder, pillShape)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onLaunchApp(appKey)
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = PaytechColors.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

/**
 * Laptop Brightness Slider + PC Sleep / Shutdown Countdown Timer.
 */
@Composable
fun BrightnessAndTimerCard(
    brightnessPct: Int?,
    powerTimer: PowerTimerInfo?,
    onBrightness: (Int, Boolean) -> Unit,
    onPowerTimer: (String, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(22.dp)
    var selectedAction by remember { mutableStateOf("sleep") }

    Column(
        modifier = modifier
            .clip(shape)
            .background(PaytechColors.CardDark)
            .border(1.dp, PaytechColors.CardBorder, shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Laptop Display Brightness
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "PC BRIGHTNESS",
                    color = PaytechColors.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp
                )
                Text(
                    text = if (brightnessPct != null) "$brightnessPct%" else "—",
                    color = PaytechColors.AmberGold,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            CompactCapsuleSlider(
                value = brightnessPct ?: 50,
                fillColor = PaytechColors.AmberGold,
                onValueChange = { v, force -> onBrightness(v, force) },
                modifier = Modifier.fillMaxWidth()
            )
        }

        // PC Sleep / Shutdown Timer
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "POWER TIMER",
                    color = PaytechColors.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp
                )
                if (powerTimer != null) {
                    Text(
                        text = "${powerTimer.action.uppercase()} IN ${Formatters.formatCountdownSecs(powerTimer.remainingSecs)}",
                        color = PaytechColors.Crimson,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }

            if (powerTimer != null) {
                val cancelShape = RoundedCornerShape(12.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cancelShape)
                        .background(PaytechColors.Crimson)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onPowerTimer("cancel", 0)
                        }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "CANCEL ${powerTimer.action.uppercase()} TIMER",
                        color = PaytechColors.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("sleep" to "Sleep", "shutdown" to "Shutdown").forEach { (key, label) ->
                        val active = selectedAction == key
                        val pillShape = RoundedCornerShape(10.dp)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(pillShape)
                                .background(if (active) PaytechColors.White else PaytechColors.CardElevated)
                                .border(1.dp, PaytechColors.CardBorder, pillShape)
                                .clickable { selectedAction = key }
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = if (active) PaytechColors.BlackInk else PaytechColors.InkDim,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(15, 30, 60, 120).forEach { mins ->
                        val btnShape = RoundedCornerShape(10.dp)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(btnShape)
                                .background(PaytechColors.CardElevated)
                                .border(1.dp, PaytechColors.CardBorder, btnShape)
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onPowerTimer(selectedAction, mins)
                                }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (mins >= 60) "${mins / 60}h" else "${mins}m",
                                color = PaytechColors.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 100% Local 2-Way Clipboard Sync (PC <-> Phone).
 */
@Composable
fun ClipboardSyncCard(
    pcClipboard: ClipboardInfo?,
    onSendClipboard: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(22.dp)
    var draft by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<String?>(null) }

    fun readPhoneClipboard(): String? {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        val item = cm.primaryClip?.getItemAt(0) ?: return null
        return item.coerceToText(context)?.toString()?.takeIf { it.isNotBlank() }
    }

    fun copyToPhone(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("RustPanel PC Clipboard", text))
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        feedback = "Copied PC clipboard to phone!"
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = PaytechColors.Crimson,
        unfocusedBorderColor = PaytechColors.CardBorder,
        focusedTextColor = PaytechColors.White,
        unfocusedTextColor = PaytechColors.White,
        focusedPlaceholderColor = PaytechColors.InkMuted,
        unfocusedPlaceholderColor = PaytechColors.InkMuted,
        cursorColor = PaytechColors.Crimson
    )

    Column(
        modifier = modifier
            .clip(shape)
            .background(PaytechColors.CardDark)
            .border(1.dp, PaytechColors.CardBorder, shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "LOCAL CLIPBOARD SYNC",
                color = PaytechColors.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            )
            Text(
                text = "100% LAN · NO CLOUD",
                color = PaytechColors.AmberGold,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            )
        }

        // PC -> Phone block
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(PaytechColors.CardElevated)
                .border(1.dp, PaytechColors.CardBorder, RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("PC CLIPBOARD", color = PaytechColors.InkDim, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                if (!pcClipboard?.text.isNullOrEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(PaytechColors.White)
                            .clickable { copyToPhone(pcClipboard!!.text) }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text("COPY TO PHONE", color = PaytechColors.BlackInk, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Text(
                text = pcClipboard?.text?.takeIf { it.isNotBlank() } ?: "PC clipboard is empty (or non-text)",
                color = if (pcClipboard?.text.isNullOrBlank()) PaytechColors.InkMuted else PaytechColors.White,
                fontSize = 12.sp,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Phone -> PC quick buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(PaytechColors.CardElevated)
                    .border(1.dp, PaytechColors.CardBorder, RoundedCornerShape(12.dp))
                    .clickable {
                        val text = readPhoneClipboard()
                        if (text != null) {
                            onSendClipboard(text, false)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            feedback = "Sent phone clipboard to PC!"
                        } else {
                            feedback = "Phone clipboard is empty"
                        }
                    }
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("PHONE → PC COPY", color = PaytechColors.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(PaytechColors.Crimson)
                    .clickable {
                        val text = readPhoneClipboard()
                        if (text != null) {
                            onSendClipboard(text, true)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            feedback = "Pasted phone clipboard on PC!"
                        } else {
                            feedback = "Phone clipboard is empty"
                        }
                    }
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("PHONE → PASTE PC", color = PaytechColors.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Quick manual send text box
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = { Text("Or type / paste text to send to PC...", fontSize = 12.sp) },
                singleLine = true,
                colors = fieldColors,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(PaytechColors.White)
                    .clickable {
                        if (draft.isNotEmpty()) {
                            onSendClipboard(draft, true)
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            feedback = "Pasted text to PC!"
                            draft = ""
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 15.dp)
            ) {
                Text("PASTE", color = PaytechColors.BlackInk, fontSize = 11.sp, fontWeight = FontWeight.Black)
            }
        }

        feedback?.let { msg ->
            Text(msg, color = PaytechColors.AmberGold, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun CompactCapsuleSlider(
    value: Int,
    fillColor: Color,
    onValueChange: (Int, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestChange by rememberUpdatedState(onValueChange)
    var widthPx by remember { mutableFloatStateOf(1f) }
    val clamped = value.coerceIn(0, 100)
    val shape = RoundedCornerShape(14.dp)

    fun xToPct(x: Float): Int = ((x / widthPx).coerceIn(0f, 1f) * 100f).roundToInt()

    Box(
        modifier = modifier
            .height(26.dp)
            .clip(shape)
            .background(PaytechColors.TrackDark)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    latestChange(xToPct(offset.x), true)
                }
            }
            .pointerInput(Unit) {
                var lastX = 0f
                detectHorizontalDragGestures(
                    onDragStart = { start ->
                        lastX = start.x
                        latestChange(xToPct(lastX), false)
                    },
                    onDragEnd = { latestChange(xToPct(lastX), true) },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        lastX = change.position.x
                        latestChange(xToPct(lastX), false)
                    }
                )
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(clamped / 100f)
                .clip(shape)
                .background(fillColor)
        )
    }
}
