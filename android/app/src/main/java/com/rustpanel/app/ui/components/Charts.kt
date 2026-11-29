package com.rustpanel.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rustpanel.app.ui.PaytechColors
import kotlin.math.roundToInt

/**
 * Signature Paytech chart: dense subtle vertical histogram bars overlaid with a smooth cubic-Bezier curve.
 * On Crimson hero cards: deep-red vertical bars + Amber Gold curve.
 * On Charcoal cards: subtle dark vertical bars + crisp White curve.
 */
@Composable
fun PaytechBarWaveChart(
    values: List<Float>,
    lineColor: Color,
    barColor: Color,
    modifier: Modifier = Modifier,
    maxValue: Float? = 100f,
    secondaryValues: List<Float>? = null,
    secondaryLineColor: Color = PaytechColors.AmberGold
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val scaleMax = maxValue ?: run {
            val m1 = values.maxOrNull() ?: 0f
            val m2 = secondaryValues?.maxOrNull() ?: 0f
            maxOf(m1, m2, 1f) * 1.15f
        }

        // Dense editorial vertical bar texture
        val barCount = (w / 6.dp.toPx()).toInt().coerceIn(12, 40)
        val gap = w / barCount
        val barW = 2.dp.toPx()
        val padY = 4.dp.toPx()
        val usableH = (h - padY * 2f).coerceAtLeast(1f)

        for (i in 0 until barCount) {
            val x = i * gap + gap * 0.5f
            val sampleRatio = if (values.isNotEmpty()) {
                val idx = ((i.toFloat() / (barCount - 1).coerceAtLeast(1)) * (values.size - 1)).roundToInt()
                    .coerceIn(0, values.lastIndex)
                (values[idx] / scaleMax).coerceIn(0.08f, 1f)
            } else {
                0.22f + ((i * 7) % 5) * 0.07f
            }
            val bh = usableH * (0.20f + sampleRatio * 0.72f)
            drawRoundRect(
                color = barColor,
                topLeft = Offset(x - barW / 2f, h - bh),
                size = Size(barW, bh),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }

        fun drawSmooth(series: List<Float>, strokeCol: Color, showTip: Boolean) {
            if (series.size < 2) return
            val stepX = (w - 4.dp.toPx()) / (series.size - 1).coerceAtLeast(1)
            val pts = series.mapIndexed { idx, v ->
                val x = idx * stepX
                val ratio = (v / scaleMax).coerceIn(0f, 1f)
                val y = (h - padY) - (ratio * usableH)
                Offset(x, y)
            }
            val path = Path().apply {
                moveTo(pts.first().x, pts.first().y)
                for (i in 1 until pts.size) {
                    val prev = pts[i - 1]
                    val curr = pts[i]
                    val midX = (prev.x + curr.x) / 2f
                    cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                }
            }
            drawPath(
                path = path,
                color = strokeCol,
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            if (showTip) {
                val last = pts.last()
                drawCircle(color = strokeCol.copy(alpha = 0.28f), radius = 5.dp.toPx(), center = last)
                drawCircle(color = strokeCol, radius = 2.6.dp.toPx(), center = last)
            }
        }

        if (!secondaryValues.isNullOrEmpty()) {
            drawSmooth(secondaryValues, secondaryLineColor, showTip = false)
        }
        drawSmooth(values, lineColor, showTip = true)
    }
}

/**
 * Subtle vertical bar backdrop for Hero Crimson Media card (echoing Paytech hero backdrop).
 */
@Composable
fun VerticalBarBackdrop(
    barColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val count = (size.width / 8.dp.toPx()).toInt().coerceIn(14, 48)
        val step = size.width / count
        val barW = 2.dp.toPx()
        for (i in 0 until count) {
            val hFrac = 0.22f + (((i * 13 + 5) % 9) / 11f) * 0.65f
            val bh = size.height * hFrac
            drawRect(
                color = barColor,
                topLeft = Offset(i * step + step * 0.5f, size.height - bh),
                size = Size(barW, bh)
            )
        }
    }
}

/**
 * Spring-animated slim rounded progress bar.
 */
@Composable
fun PaytechProgressBar(
    percent: Float,
    activeColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier
        .fillMaxWidth()
        .height(6.dp)
) {
    val animated by animateFloatAsState(
        targetValue = (percent / 100f).coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow),
        label = "bar"
    )
    Canvas(modifier = modifier) {
        val r = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(color = trackColor, cornerRadius = r)
        if (animated > 0.005f) {
            drawRoundRect(
                color = activeColor,
                size = Size((size.width * animated).coerceAtLeast(size.height), size.height),
                cornerRadius = r
            )
        }
    }
}

/**
 * Signature Paytech Floating Solid-White Pill Navigation Dock with Crimson active circular indicator.
 */
@Composable
fun FloatingWhitePillDock(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val pillShape = RoundedCornerShape(999.dp)

    Row(
        modifier = modifier
            .shadow(elevation = 16.dp, shape = pillShape, clip = false)
            .clip(pillShape)
            .background(PaytechColors.White)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (index in 0..3) {
            val active = selectedTab == index
            val circleBg by animateColorAsState(
                targetValue = if (active) PaytechColors.Crimson else Color.Transparent,
                label = "dockBg"
            )
            val iconTint by animateColorAsState(
                targetValue = if (active) PaytechColors.White else PaytechColors.BlackInkDim,
                label = "dockIcon"
            )
            BouncyButton(
                onClick = {
                    if (!active) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectTab(index)
                    }
                },
                background = circleBg,
                modifier = Modifier.size(44.dp)
            ) {
                when (index) {
                    0 -> NavGridIcon(color = iconTint)
                    1 -> NavProcessIcon(color = iconTint)
                    2 -> NavMediaIcon(color = iconTint)
                    else -> NavClockIcon(color = iconTint)
                }
            }
        }
    }
}

/**
 * Tactile thick capsule Volume Slider with smooth spring fill and circular Mute key.
 */
@Composable
fun VolumeCapsuleSlider(
    value: Int,
    muted: Boolean,
    onValueChange: (Int, Boolean) -> Unit,
    onToggleMute: () -> Unit,
    modifier: Modifier = Modifier
        .fillMaxWidth()
        .height(50.dp)
) {
    val haptics = LocalHapticFeedback.current
    val currentChange by rememberUpdatedState(onValueChange)
    var widthPx by remember { mutableFloatStateOf(1f) }
    val clamped = value.coerceIn(0, 100)
    val animatedRatio by animateFloatAsState(
        targetValue = if (muted) 0f else clamped / 100f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium),
        label = "volFill"
    )

    fun xToLevel(x: Float): Int = ((x / widthPx).coerceIn(0f, 1f) * 100f).roundToInt()

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BouncyButton(
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onToggleMute()
            },
            background = if (muted) PaytechColors.Crimson else PaytechColors.CardElevated,
            modifier = Modifier.size(50.dp)
        ) {
            SpeakerIcon(muted = muted, color = PaytechColors.White, size = 19.dp)
        }

        val capsuleShape = RoundedCornerShape(25.dp)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(capsuleShape)
                .background(PaytechColors.CardElevated)
                .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        currentChange(xToLevel(offset.x), true)
                    }
                }
                .pointerInput(Unit) {
                    var lastX = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { start ->
                            lastX = start.x
                            currentChange(xToLevel(lastX), false)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            lastX = change.position.x
                            currentChange(xToLevel(lastX), false)
                        },
                        onDragEnd = {
                            currentChange(xToLevel(lastX), true)
                        }
                    )
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(animatedRatio)
                    .background(if (muted) PaytechColors.InkMuted else PaytechColors.White)
            )
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (muted) "Muted" else "Master Volume",
                    color = if (!muted && animatedRatio > 0.36f) PaytechColors.BlackInkDim else PaytechColors.InkDim,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = if (muted) "0%" else "$clamped%",
                    color = if (!muted && animatedRatio > 0.80f) PaytechColors.BlackInk else PaytechColors.Ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun BouncyButton(
    onClick: () -> Unit,
    background: Color,
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = CircleShape,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.91f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "btnScale"
    )
    Box(
        modifier = modifier
            .scale(scale)
            .clip(shape)
            .background(background)
            .pointerInput(onClick) {
                detectTapGestures(
                    onPress = {
                        val press = androidx.compose.foundation.interaction.PressInteraction.Press(it)
                        interactionSource.emit(press)
                        val released = tryAwaitRelease()
                        interactionSource.emit(
                            if (released) androidx.compose.foundation.interaction.PressInteraction.Release(press)
                            else androidx.compose.foundation.interaction.PressInteraction.Cancel(press)
                        )
                        if (released) onClick()
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
fun LiveEqualizerBars(
    playing: Boolean,
    color: Color = PaytechColors.AmberGold,
    modifier: Modifier = Modifier.size(width = 16.dp, height = 14.dp)
) {
    val transition = rememberInfiniteTransition(label = "eq")
    val b1 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(420, easing = LinearEasing), RepeatMode.Reverse),
        label = "b1"
    )
    val b2 by transition.animateFloat(
        initialValue = 0.9f,
        targetValue = 0.2f,
        animationSpec = infiniteRepeatable(tween(340, easing = LinearEasing), RepeatMode.Reverse),
        label = "b2"
    )
    val b3 by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(510, easing = LinearEasing), RepeatMode.Reverse),
        label = "b3"
    )
    val heights = if (playing) listOf(b1, b2, b3) else listOf(0.28f, 0.28f, 0.28f)
    Canvas(modifier = modifier) {
        val barW = 3.dp.toPx()
        val gap = (size.width - barW * 3f) / 2f
        val r = CornerRadius(barW / 2f, barW / 2f)
        heights.forEachIndexed { i, frac ->
            val bh = (size.height * frac).coerceAtLeast(barW)
            drawRoundRect(
                color = if (playing) color else color.copy(alpha = 0.4f),
                topLeft = Offset(i * (barW + gap), size.height - bh),
                size = Size(barW, bh),
                cornerRadius = r
            )
        }
    }
}

// --------------------------------------------------------------------------- Dock & Control Icons

@Composable
fun NavGridIcon(color: Color, size: Dp = 19.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val gap = 2.5.dp.toPx()
        val cell = (this.size.width - gap) / 2f
        val r = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())
        drawRoundRect(color, Offset(0f, 0f), Size(cell, cell), r)
        drawRoundRect(color, Offset(cell + gap, 0f), Size(cell, cell), r)
        drawRoundRect(color, Offset(0f, cell + gap), Size(cell, cell), r)
        drawRoundRect(color, Offset(cell + gap, cell + gap), Size(cell, cell), r)
    }
}

@Composable
fun NavProcessIcon(color: Color, size: Dp = 19.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(0f, h * 0.56f)
            lineTo(w * 0.24f, h * 0.56f)
            lineTo(w * 0.40f, h * 0.16f)
            lineTo(w * 0.60f, h * 0.84f)
            lineTo(w * 0.76f, h * 0.50f)
            lineTo(w, h * 0.50f)
        }
        drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun NavMediaIcon(color: Color, size: Dp = 19.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val barW = 2.6.dp.toPx()
        val r = CornerRadius(barW / 2f, barW / 2f)
        val specs = listOf(0.45f, 0.90f, 0.62f, 0.80f)
        val step = (w - barW) / (specs.size - 1)
        specs.forEachIndexed { idx, frac ->
            val bh = h * frac
            drawRoundRect(color, Offset(idx * step, (h - bh) / 2f), Size(barW, bh), r)
        }
    }
}

@Composable
fun NavClockIcon(color: Color, size: Dp = 19.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val stroke = 2.dp.toPx()
        val r = (this.size.minDimension - stroke) / 2f
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        drawCircle(color, r, Offset(cx, cy), style = Stroke(stroke))
        drawLine(color, Offset(cx, cy), Offset(cx, cy - r * 0.55f), stroke, StrokeCap.Round)
        drawLine(color, Offset(cx, cy), Offset(cx + r * 0.45f, cy + r * 0.18f), stroke, StrokeCap.Round)
    }
}

@Composable
fun PlayIcon(color: Color, size: Dp = 20.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.26f, h * 0.16f)
            lineTo(w * 0.86f, h * 0.50f)
            lineTo(w * 0.26f, h * 0.84f)
            close()
        }
        drawPath(path, color = color)
    }
}

@Composable
fun PauseIcon(color: Color, size: Dp = 20.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val barW = w * 0.22f
        val barH = h * 0.68f
        val top = h * 0.16f
        val r = CornerRadius(barW / 2f, barW / 2f)
        drawRoundRect(color, Offset(w * 0.22f, top), Size(barW, barH), r)
        drawRoundRect(color, Offset(w * 0.56f, top), Size(barW, barH), r)
    }
}

@Composable
fun PrevIcon(color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val barW = w * 0.13f
        drawRoundRect(color, Offset(w * 0.16f, h * 0.22f), Size(barW, h * 0.56f), CornerRadius(barW / 2f, barW / 2f))
        val path = Path().apply {
            moveTo(w * 0.82f, h * 0.20f)
            lineTo(w * 0.34f, h * 0.50f)
            lineTo(w * 0.82f, h * 0.80f)
            close()
        }
        drawPath(path, color = color)
    }
}

@Composable
fun NextIcon(color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val barW = w * 0.13f
        drawRoundRect(color, Offset(w * 0.71f, h * 0.22f), Size(barW, h * 0.56f), CornerRadius(barW / 2f, barW / 2f))
        val path = Path().apply {
            moveTo(w * 0.18f, h * 0.20f)
            lineTo(w * 0.66f, h * 0.50f)
            lineTo(w * 0.18f, h * 0.80f)
            close()
        }
        drawPath(path, color = color)
    }
}

@Composable
fun SpeakerIcon(muted: Boolean, color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val speaker = Path().apply {
            moveTo(w * 0.12f, h * 0.36f)
            lineTo(w * 0.34f, h * 0.36f)
            lineTo(w * 0.58f, h * 0.18f)
            lineTo(w * 0.58f, h * 0.82f)
            lineTo(w * 0.34f, h * 0.64f)
            lineTo(w * 0.12f, h * 0.64f)
            close()
        }
        drawPath(speaker, color = color)
        if (muted) {
            drawLine(color, Offset(w * 0.68f, h * 0.36f), Offset(w * 0.92f, h * 0.64f), 2.dp.toPx(), StrokeCap.Round)
            drawLine(color, Offset(w * 0.92f, h * 0.36f), Offset(w * 0.68f, h * 0.64f), 2.dp.toPx(), StrokeCap.Round)
        } else {
            drawArc(
                color,
                -45f,
                90f,
                false,
                Offset(w * 0.48f, h * 0.28f),
                Size(w * 0.36f, h * 0.44f),
                style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
fun BoltIcon(color: Color, size: Dp = 14.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.56f, h * 0.06f)
            lineTo(w * 0.18f, h * 0.56f)
            lineTo(w * 0.48f, h * 0.56f)
            lineTo(w * 0.40f, h * 0.94f)
            lineTo(w * 0.82f, h * 0.42f)
            lineTo(w * 0.52f, h * 0.42f)
            close()
        }
        drawPath(path, color = color)
    }
}

@Composable
fun AwakeIcon(active: Boolean, size: Dp = 15.dp) {
    val c = if (active) PaytechColors.Crimson else PaytechColors.InkDim
    Canvas(modifier = Modifier.size(size)) {
        val r = this.size.minDimension * 0.28f
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        drawCircle(color = c, radius = r, center = Offset(cx, cy), style = Stroke(width = 1.6.dp.toPx()))
        if (active) drawCircle(color = c, radius = r * 0.45f, center = Offset(cx, cy))
    }
}

@Composable
fun DimIcon(active: Boolean, size: Dp = 15.dp) {
    val c = if (active) PaytechColors.Crimson else PaytechColors.InkDim
    Canvas(modifier = Modifier.size(size)) {
        val pad = 2.dp.toPx()
        val d = this.size.minDimension - pad * 2f
        drawArc(c, 90f, 180f, true, Offset(pad, pad), Size(d, d))
        drawCircle(c, d / 2f, Offset(this.size.width / 2f, this.size.height / 2f), style = Stroke(1.4.dp.toPx()))
    }
}

@Composable
fun WifiIcon(active: Boolean, size: Dp = 16.dp) {
    val c = if (active) PaytechColors.Crimson else PaytechColors.InkDim
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = 1.6.dp.toPx()
        drawArc(c, 225f, 90f, false, Offset(w * 0.08f, h * 0.18f), Size(w * 0.84f, h * 0.84f), style = Stroke(stroke, cap = StrokeCap.Round))
        drawArc(c, 225f, 90f, false, Offset(w * 0.25f, h * 0.36f), Size(w * 0.50f, h * 0.50f), style = Stroke(stroke, cap = StrokeCap.Round))
        drawCircle(c, 1.8.dp.toPx(), Offset(w * 0.50f, h * 0.78f))
    }
}
