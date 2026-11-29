package com.rustpanel.app.ui.components

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rustpanel.app.ui.PaytechColors
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.truncate

/**
 * Full-bleed precision Virtual Trackpad for Page 3:
 * - 1-finger drag: smooth relative cursor movement with subtle acceleration
 * - 1-finger tap: Left Click
 * - 2-finger tap: Right Click
 * - 2-finger vertical/horizontal drag: smooth scrolling
 * - Bottom tactile buttons: Holdable Left Click, Drag Lock toggle, Holdable Right Click
 */
@Composable
fun VirtualTrackpadScreen(
    isLive: Boolean,
    onExitTrackpad: () -> Unit,
    onMouseMove: (Int, Int) -> Unit,
    onMouseClick: (String) -> Unit,
    onMouseButton: (String, Boolean) -> Unit,
    onMouseScroll: (Int, Int) -> Unit,
    onKeyText: (String) -> Unit,
    onKeyPress: (String) -> Unit,
    onHotkey: (List<String>) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current.density

    val sensitivities = remember { listOf(1.1f, 1.7f, 2.5f) }
    val sensitivityLabels = remember { listOf("1.0×", "1.6×", "2.4×") }
    var sensIdx by remember { mutableIntStateOf(1) }
    val currentSens by rememberUpdatedState(sensitivities[sensIdx])

    var showKeyboard by remember { mutableStateOf(false) }
    var kbInput by remember { mutableStateOf("") }
    var dragLocked by remember { mutableStateOf(false) }
    var activePointers by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var gestureBadge by remember { mutableStateOf("1F Move · Tap Click · 2F Scroll / Right Click") }

    val latestMove by rememberUpdatedState(onMouseMove)
    val latestClick by rememberUpdatedState(onMouseClick)
    val latestButton by rememberUpdatedState(onMouseButton)
    val latestScroll by rememberUpdatedState(onMouseScroll)
    val latestDragLocked by rememberUpdatedState(dragLocked)

    // Ensure left mouse button is never left stuck when navigating away
    DisposableEffect(Unit) {
        onDispose {
            if (latestDragLocked) {
                latestButton("left", false)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 2.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Ultra-slim top control strip (exit button + live status + sensitivity toggle)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(PaytechColors.CardDark)
                    .border(1.dp, PaytechColors.CardBorder, RoundedCornerShape(10.dp))
                    .clickable(onClick = {
                        if (dragLocked) {
                            dragLocked = false
                            onMouseButton("left", false)
                        }
                        onExitTrackpad()
                    })
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("←", color = PaytechColors.Crimson, fontSize = 13.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.width(6.dp))
                Text("PANEL", color = PaytechColors.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                dragLocked -> PaytechColors.AmberGold
                                isLive -> PaytechColors.Crimson
                                else -> PaytechColors.InkMuted
                            }
                        )
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (dragLocked) "DRAG LOCKED" else "TRACKPAD",
                    color = if (dragLocked) PaytechColors.AmberGold else PaytechColors.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (showKeyboard) PaytechColors.Crimson else PaytechColors.CardDark)
                        .border(
                            1.dp,
                            if (showKeyboard) PaytechColors.Crimson else PaytechColors.CardBorder,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable {
                            showKeyboard = !showKeyboard
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        .padding(horizontal = 11.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = if (showKeyboard) "KEY ON" else "KEY",
                        color = PaytechColors.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(PaytechColors.CardDark)
                        .border(1.dp, PaytechColors.CardBorder, RoundedCornerShape(10.dp))
                        .clickable {
                            sensIdx = (sensIdx + 1) % sensitivities.size
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        .padding(horizontal = 11.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "SPD ${sensitivityLabels[sensIdx]}",
                        color = PaytechColors.AmberGold,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp
                    )
                }
            }
        }

        // Integrated Remote Keyboard Dock (toggled from top bar)
        if (showKeyboard) {
            val kbShape = RoundedCornerShape(16.dp)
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
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(kbShape)
                    .background(PaytechColors.CardDark)
                    .border(1.dp, PaytechColors.CardBorder, kbShape)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = kbInput,
                        onValueChange = { kbInput = it },
                        placeholder = { Text("Type text to PC cursor...", fontSize = 12.sp) },
                        singleLine = true,
                        colors = fieldColors,
                        shape = RoundedCornerShape(12.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (kbInput.isNotEmpty()) {
                                    onKeyText(kbInput)
                                    kbInput = ""
                                }
                                onKeyPress("enter")
                            }
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(PaytechColors.White)
                            .clickable {
                                if (kbInput.isNotEmpty()) {
                                    onKeyText(kbInput)
                                    kbInput = ""
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 14.dp)
                    ) {
                        Text("SEND", color = PaytechColors.BlackInk, fontSize = 11.sp, fontWeight = FontWeight.Black)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(PaytechColors.Crimson)
                            .clickable {
                                if (kbInput.isNotEmpty()) {
                                    onKeyText(kbInput)
                                    kbInput = ""
                                }
                                onKeyPress("enter")
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            .padding(horizontal = 12.dp, vertical = 14.dp)
                    ) {
                        Text("↵", color = PaytechColors.White, fontSize = 13.sp, fontWeight = FontWeight.Black)
                    }
                }

                // Quick PC special keys row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    listOf(
                        "ESC" to { onKeyPress("esc") },
                        "TAB" to { onKeyPress("tab") },
                        "⌫" to { onKeyPress("backspace") },
                        "←" to { onKeyPress("left") },
                        "↑" to { onKeyPress("up") },
                        "↓" to { onKeyPress("down") },
                        "→" to { onKeyPress("right") },
                        "^C" to { onHotkey(listOf("ctrl", "c")) },
                        "^V" to { onHotkey(listOf("ctrl", "v")) }
                    ).forEach { (label, fire) ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(PaytechColors.CardElevated)
                                .border(1.dp, PaytechColors.CardBorder, RoundedCornerShape(8.dp))
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    fire()
                                }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = PaytechColors.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Precision Matte Obsidian Multi-Touch Pad Surface
        val padShape = RoundedCornerShape(22.dp)
        val isTouching = activePointers.isNotEmpty()
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(padShape)
                .background(PaytechColors.CardDark)
                .border(
                    width = if (isTouching || dragLocked) 1.5.dp else 1.dp,
                    color = when {
                        dragLocked -> PaytechColors.AmberGold
                        isTouching -> PaytechColors.Crimson
                        else -> PaytechColors.CardBorder
                    },
                    shape = padShape
                )
                .pointerInput(density) {
                    awaitPointerEventScope {
                        var inGesture = false
                        var maxFingers = 0
                        var prevFingerCount = 0
                        var downAtMs = 0L
                        var totalTravelPx = 0f
                        var prevPositions = mapOf<Long, Offset>()

                        var moveAccX = 0f
                        var moveAccY = 0f
                        var scrollAccX = 0f
                        var scrollAccY = 0f

                        val tapSlopPx = 18f * density

                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            val count = pressed.size

                            // Always consume events inside trackpad surface
                            event.changes.forEach { it.consume() }

                            if (count > 0) {
                                activePointers = pressed.map { it.position }
                                if (!inGesture) {
                                    inGesture = true
                                    maxFingers = count
                                    prevFingerCount = count
                                    downAtMs = SystemClock.elapsedRealtime()
                                    totalTravelPx = 0f
                                    moveAccX = 0f
                                    moveAccY = 0f
                                    scrollAccX = 0f
                                    scrollAccY = 0f
                                    prevPositions = pressed.associate { it.id.value to it.position }
                                    gestureBadge = if (count >= 2) "2-Finger Scroll / Right Click" else "Cursor Active"
                                } else {
                                    if (count > maxFingers) maxFingers = count

                                    if (count == prevFingerCount) {
                                        if (count == 1 && maxFingers == 1) {
                                            val p = pressed[0]
                                            val prev = prevPositions[p.id.value]
                                            if (prev != null) {
                                                val dxPx = p.position.x - prev.x
                                                val dyPx = p.position.y - prev.y
                                                val stepPx = hypot(dxPx, dyPx)
                                                totalTravelPx += stepPx

                                                if (stepPx > 0.25f) {
                                                    val stepDp = stepPx / density
                                                    val accel = 1f + (stepDp * 0.045f).coerceAtMost(1.45f)
                                                    val scale = (currentSens * accel) / (density * 0.55f)
                                                    moveAccX += dxPx * scale
                                                    moveAccY += dyPx * scale

                                                    val sendX = truncate(moveAccX).toInt()
                                                    val sendY = truncate(moveAccY).toInt()
                                                    if (sendX != 0 || sendY != 0) {
                                                        moveAccX -= sendX
                                                        moveAccY -= sendY
                                                        latestMove(sendX, sendY)
                                                    }
                                                }
                                            }
                                        } else if (count >= 2) {
                                            var sumDx = 0f
                                            var sumDy = 0f
                                            var matched = 0
                                            for (p in pressed) {
                                                val prev = prevPositions[p.id.value]
                                                if (prev != null) {
                                                    sumDx += (p.position.x - prev.x)
                                                    sumDy += (p.position.y - prev.y)
                                                    matched++
                                                }
                                            }
                                            if (matched > 0) {
                                                val avgDx = sumDx / matched
                                                val avgDy = sumDy / matched
                                                val stepPx = hypot(avgDx, avgDy)
                                                totalTravelPx += stepPx
                                                gestureBadge = "2-Finger Scrolling"

                                                // Natural vertical scroll (drag up = scroll down = negative WHEEL_DELTA)
                                                val scrollFactor = 2.6f / (density * 0.5f)
                                                scrollAccY += avgDy * scrollFactor
                                                scrollAccX -= avgDx * scrollFactor

                                                val emitY = if (abs(scrollAccY) >= 18f) {
                                                    val v = truncate(scrollAccY).toInt()
                                                    scrollAccY -= v
                                                    v
                                                } else 0

                                                val emitX = if (abs(scrollAccX) >= 32f) {
                                                    val v = truncate(scrollAccX).toInt()
                                                    scrollAccX -= v
                                                    v
                                                } else 0

                                                if (emitX != 0 || emitY != 0) {
                                                    latestScroll(emitX, emitY)
                                                }
                                            }
                                        }
                                    } else {
                                        // Finger count changed mid-gesture: reset anchor to avoid cursor jump
                                        prevFingerCount = count
                                        moveAccX = 0f
                                        moveAccY = 0f
                                        scrollAccX = 0f
                                        scrollAccY = 0f
                                    }
                                    prevPositions = pressed.associate { it.id.value to it.position }
                                }
                            } else if (inGesture) {
                                // All fingers lifted: evaluate tap gestures
                                val elapsed = SystemClock.elapsedRealtime() - downAtMs
                                if (elapsed <= 240L && totalTravelPx <= tapSlopPx) {
                                    if (maxFingers >= 2) {
                                        latestClick("right")
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        gestureBadge = "Right Click"
                                    } else {
                                        if (latestDragLocked) {
                                            dragLocked = false
                                            latestButton("left", false)
                                            gestureBadge = "Drag Released"
                                        } else {
                                            latestClick("left")
                                            gestureBadge = "Left Click"
                                        }
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                } else {
                                    gestureBadge = "1F Move · Tap Click · 2F Scroll / Right Click"
                                }
                                inGesture = false
                                maxFingers = 0
                                prevFingerCount = 0
                                prevPositions = emptyMap()
                                activePointers = emptyList()
                            }
                        }
                    }
                }
        ) {
            // Precision dot-matrix grid + live touch rings
            Canvas(modifier = Modifier.fillMaxSize()) {
                val spacing = 26.dp.toPx()
                val dotRadius = 1.1.dp.toPx()
                var y = spacing
                while (y < size.height - spacing * 0.4f) {
                    var x = spacing
                    while (x < size.width - spacing * 0.4f) {
                        drawCircle(
                            color = Color(0xFF222228),
                            radius = dotRadius,
                            center = Offset(x, y)
                        )
                        x += spacing
                    }
                    y += spacing
                }

                // Live finger telemetry rings
                activePointers.forEach { pos ->
                    drawCircle(
                        color = PaytechColors.Crimson.copy(alpha = 0.22f),
                        radius = 34.dp.toPx(),
                        center = pos
                    )
                    drawCircle(
                        color = PaytechColors.Crimson.copy(alpha = 0.85f),
                        radius = 18.dp.toPx(),
                        center = pos,
                        style = Stroke(width = 1.6.dp.toPx())
                    )
                }
            }

            // Minimalist centered hint watermark at bottom of pad
            Text(
                text = gestureBadge,
                color = PaytechColors.InkMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp)
            )
        }

        // Tactile Mouse Button Bar: Holdable Left | Drag Lock | Holdable Right
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HoldableMouseButton(
                label = "LEFT CLICK",
                button = "left",
                onButtonEvent = { down ->
                    if (down) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (dragLocked) dragLocked = false
                    }
                    onMouseButton("left", down)
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
            )

            val dragShape = RoundedCornerShape(14.dp)
            Box(
                modifier = Modifier
                    .width(86.dp)
                    .fillMaxSize()
                    .clip(dragShape)
                    .background(if (dragLocked) PaytechColors.Crimson else PaytechColors.CardDark)
                    .border(
                        1.dp,
                        if (dragLocked) PaytechColors.Crimson else PaytechColors.CardBorder,
                        dragShape
                    )
                    .clickable {
                        val next = !dragLocked
                        dragLocked = next
                        onMouseButton("left", next)
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (dragLocked) "HOLDING" else "DRAG",
                    color = if (dragLocked) PaytechColors.White else PaytechColors.InkDim,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
            }

            HoldableMouseButton(
                label = "RIGHT CLICK",
                button = "right",
                onButtonEvent = { down ->
                    if (down) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onMouseButton("right", down)
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
            )
        }
    }
}

@Composable
private fun HoldableMouseButton(
    label: String,
    button: String,
    onButtonEvent: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var pressed by remember { mutableStateOf(false) }
    val latestCallback by rememberUpdatedState(onButtonEvent)
    val shape = RoundedCornerShape(14.dp)

    DisposableEffect(button) {
        onDispose {
            if (pressed) {
                latestCallback(false)
            }
        }
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(if (pressed) PaytechColors.CardElevated else PaytechColors.CardDark)
            .border(
                1.dp,
                if (pressed) PaytechColors.Crimson else PaytechColors.CardBorder,
                shape
            )
            .pointerInput(button) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val anyPressed = event.changes.any { it.pressed }
                        event.changes.forEach { it.consume() }
                        if (anyPressed && !pressed) {
                            pressed = true
                            latestCallback(true)
                        } else if (!anyPressed && pressed) {
                            pressed = false
                            latestCallback(false)
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (pressed) PaytechColors.White else PaytechColors.InkDim,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp
        )
    }
}
