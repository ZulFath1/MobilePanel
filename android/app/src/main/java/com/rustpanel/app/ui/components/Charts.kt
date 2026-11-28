package com.rustpanel.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rustpanel.app.ui.InstrumentColors
import kotlin.math.roundToInt

@Composable
fun HairlineH(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(0.75.dp)
            .background(InstrumentColors.Hairline)
    )
}

@Composable
fun HairlineV(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(0.75.dp)
            .background(InstrumentColors.Hairline)
    )
}

/**
 * Crisp oscilloscope-style hairline waveform on a subtle dot-matrix grid.
 * No neon gradient fills — pure technical legibility.
 */
@Composable
fun OscilloscopeTrace(
    values: List<Float>,
    modifier: Modifier = Modifier,
    color: Color = InstrumentColors.Ink,
    maxValue: Float? = 100f,
    secondaryValues: List<Float>? = null,
    secondaryColor: Color = InstrumentColors.Signal
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // Subtle dotted reference grid (4 cols x 2 rows)
        val dotColor = InstrumentColors.Hairline
        for (row in 1..2) {
            val y = h * (row / 3f)
            var x = 0f
            while (x <= w) {
                drawCircle(color = dotColor, radius = 1.1f, center = Offset(x, y))
                x += 12.dp.toPx()
            }
        }

        val scaleMax = maxValue ?: run {
            val m1 = values.maxOrNull() ?: 0f
            val m2 = secondaryValues?.maxOrNull() ?: 0f
            maxOf(m1, m2, 1f) * 1.15f
        }

        fun drawTrace(series: List<Float>, strokeColor: Color, drawLiveDot: Boolean) {
            if (series.size < 2) return
            val padY = 4.dp.toPx()
            val usableH = (h - padY * 2f).coerceAtLeast(1f)
            val stepX = (w - 4.dp.toPx()) / (series.size - 1).coerceAtLeast(1)
            val path = Path()
            var lastX = 0f
            var lastY = h - padY

            series.forEachIndexed { idx, v ->
                val x = idx * stepX
                val ratio = (v / scaleMax).coerceIn(0f, 1f)
                val y = (h - padY) - (ratio * usableH)
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                lastX = x
                lastY = y
            }

            drawPath(
                path = path,
                color = strokeColor,
                style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Square, join = StrokeJoin.Miter)
            )
            if (drawLiveDot) {
                drawCircle(
                    color = InstrumentColors.Signal,
                    radius = 2.6.dp.toPx(),
                    center = Offset(lastX, lastY)
                )
            }
        }

        if (!secondaryValues.isNullOrEmpty()) {
            drawTrace(secondaryValues, secondaryColor, drawLiveDot = false)
        }
        drawTrace(values, color, drawLiveDot = true)
    }
}

/**
 * Braun / Teenage Engineering segmented precision meter.
 * Crisp discrete ticks; segments above 80% light up in Signal Orange.
 */
@Composable
fun SegmentedMeter(
    percent: Float,
    modifier: Modifier = Modifier
        .fillMaxWidth()
        .height(8.dp),
    segments: Int = 24,
    activeColor: Color = InstrumentColors.Ink,
    peakColor: Color = InstrumentColors.Signal
) {
    val ratio = (percent / 100f).coerceIn(0f, 1f)
    val litCount = (ratio * segments).roundToInt().coerceIn(0, segments)
    Canvas(modifier = modifier) {
        val gap = 2.dp.toPx()
        val totalGap = gap * (segments - 1)
        val segW = ((size.width - totalGap) / segments).coerceAtLeast(1f)
        for (i in 0 until segments) {
            val isLit = i < litCount
            val isPeak = i >= (segments * 0.8f).toInt()
            val color = when {
                !isLit -> InstrumentColors.Track
                isPeak -> peakColor
                else -> activeColor
            }
            drawRect(
                color = color,
                topLeft = Offset(i * (segW + gap), 0f),
                size = Size(segW, size.height)
            )
        }
    }
}

/**
 * Precision studio volume fader with ruler tick marks and tactile white/orange fader cap.
 */
@Composable
fun StudioFader(
    value: Int,
    muted: Boolean,
    onValueChange: (Int, Boolean) -> Unit,
    modifier: Modifier = Modifier
        .fillMaxWidth()
        .height(42.dp)
) {
    val currentCallback by rememberUpdatedState(onValueChange)
    var widthPx by remember { mutableFloatStateOf(1f) }
    val clamped = value.coerceIn(0, 100)

    fun posToLevel(x: Float): Int {
        val pad = 8f
        val usable = (widthPx - pad * 2f).coerceAtLeast(1f)
        return (((x - pad) / usable).coerceIn(0f, 1f) * 100f).roundToInt()
    }

    Box(
        modifier = modifier
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    currentCallback(posToLevel(offset.x), true)
                }
            }
            .pointerInput(Unit) {
                var lastX = 0f
                detectHorizontalDragGestures(
                    onDragStart = { start ->
                        lastX = start.x
                        currentCallback(posToLevel(lastX), false)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        lastX = change.position.x
                        currentCallback(posToLevel(lastX), false)
                    },
                    onDragEnd = {
                        currentCallback(posToLevel(lastX), true)
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val padX = 6.dp.toPx()
            val trackW = (size.width - padX * 2f).coerceAtLeast(1f)
            val centerY = size.height * 0.56f
            val trackH = 4.dp.toPx()

            // Precision ruler ticks above track (every 10%)
            for (i in 0..10) {
                val tx = padX + trackW * (i / 10f)
                val major = i % 5 == 0
                val tickTop = if (major) 2.dp.toPx() else 5.dp.toPx()
                val tickBottom = 9.dp.toPx()
                drawLine(
                    color = if (major) InstrumentColors.InkMuted else InstrumentColors.Hairline,
                    start = Offset(tx, tickTop),
                    end = Offset(tx, tickBottom),
                    strokeWidth = 1.dp.toPx()
                )
            }

            // Base rail
            drawRect(
                color = InstrumentColors.Track,
                topLeft = Offset(padX, centerY - trackH / 2f),
                size = Size(trackW, trackH)
            )

            // Active fill
            val ratio = clamped / 100f
            val activeW = trackW * ratio
            if (activeW > 0f) {
                drawRect(
                    color = if (muted) InstrumentColors.InkMuted else InstrumentColors.Signal,
                    topLeft = Offset(padX, centerY - trackH / 2f),
                    size = Size(activeW, trackH)
                )
            }

            // Tactile studio fader cap
            val capW = 8.dp.toPx()
            val capH = 22.dp.toPx()
            val capX = (padX + activeW - capW / 2f).coerceIn(0f, size.width - capW)
            val capY = centerY - capH / 2f
            drawRect(
                color = if (muted) InstrumentColors.InkSecondary else InstrumentColors.Ink,
                topLeft = Offset(capX, capY),
                size = Size(capW, capH)
            )
            // Center indicator groove on fader cap
            drawLine(
                color = if (muted) InstrumentColors.Black else InstrumentColors.Signal,
                start = Offset(capX + capW / 2f, capY + 4.dp.toPx()),
                end = Offset(capX + capW / 2f, capY + capH - 4.dp.toPx()),
                strokeWidth = 1.5.dp.toPx()
            )
        }
    }
}

// --------------------------------------------------------------------------- Minimal Geometric Canvas Icons

@Composable
fun PlayIcon(color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.22f, h * 0.14f)
            lineTo(w * 0.86f, h * 0.50f)
            lineTo(w * 0.22f, h * 0.86f)
            close()
        }
        drawPath(path, color = color)
    }
}

@Composable
fun PauseIcon(color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val barW = w * 0.22f
        val barH = h * 0.72f
        val top = h * 0.14f
        drawRect(color = color, topLeft = Offset(w * 0.22f, top), size = Size(barW, barH))
        drawRect(color = color, topLeft = Offset(w * 0.56f, top), size = Size(barW, barH))
    }
}

@Composable
fun PrevIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawRect(color = color, topLeft = Offset(w * 0.16f, h * 0.20f), size = Size(w * 0.12f, h * 0.60f))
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
fun NextIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawRect(color = color, topLeft = Offset(w * 0.72f, h * 0.20f), size = Size(w * 0.12f, h * 0.60f))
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
fun SpeakerIcon(muted: Boolean, color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val speaker = Path().apply {
            moveTo(w * 0.12f, h * 0.36f)
            lineTo(w * 0.34f, h * 0.36f)
            lineTo(w * 0.60f, h * 0.16f)
            lineTo(w * 0.60f, h * 0.84f)
            lineTo(w * 0.34f, h * 0.64f)
            lineTo(w * 0.12f, h * 0.64f)
            close()
        }
        drawPath(speaker, color = color)
        if (muted) {
            drawLine(
                color = InstrumentColors.Signal,
                start = Offset(w * 0.70f, h * 0.34f),
                end = Offset(w * 0.94f, h * 0.66f),
                strokeWidth = 1.8.dp.toPx(),
                cap = StrokeCap.Square
            )
            drawLine(
                color = InstrumentColors.Signal,
                start = Offset(w * 0.94f, h * 0.34f),
                end = Offset(w * 0.70f, h * 0.66f),
                strokeWidth = 1.8.dp.toPx(),
                cap = StrokeCap.Square
            )
        } else {
            drawArc(
                color = color,
                startAngle = -45f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(w * 0.48f, h * 0.28f),
                size = Size(w * 0.36f, h * 0.44f),
                style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Square)
            )
        }
    }
}

@Composable
fun AwakeIcon(active: Boolean, size: Dp = 14.dp) {
    val c = if (active) InstrumentColors.Signal else InstrumentColors.InkMuted
    Canvas(modifier = Modifier.size(size)) {
        val r = this.size.minDimension * 0.26f
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        drawCircle(color = c, radius = r, center = Offset(cx, cy), style = Stroke(width = 1.5.dp.toPx()))
        if (active) {
            drawCircle(color = c, radius = r * 0.45f, center = Offset(cx, cy))
        }
    }
}

@Composable
fun DimIcon(active: Boolean, size: Dp = 14.dp) {
    val c = if (active) InstrumentColors.Signal else InstrumentColors.InkMuted
    Canvas(modifier = Modifier.size(size)) {
        val pad = 2.dp.toPx()
        val d = this.size.minDimension - pad * 2f
        drawArc(
            color = c,
            startAngle = 90f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(pad, pad),
            size = Size(d, d)
        )
        drawCircle(
            color = c,
            radius = d / 2f,
            center = Offset(this.size.width / 2f, this.size.height / 2f),
            style = Stroke(width = 1.3.dp.toPx())
        )
    }
}
