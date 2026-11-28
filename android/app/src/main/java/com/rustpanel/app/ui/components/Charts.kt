package com.rustpanel.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rustpanel.app.ui.PanelColors

@Composable
fun SparklineChart(
    values: List<Float>,
    color: Color,
    modifier: Modifier = Modifier,
    maxValue: Float? = 100f,
    secondaryValues: List<Float>? = null,
    secondaryColor: Color = PanelColors.Violet
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // Subtle horizontal guide lines
        for (i in 1..2) {
            val y = h * (i / 3f)
            drawLine(
                color = PanelColors.CardBorder.copy(alpha = 0.6f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1f
            )
        }

        val combinedMax = maxValue ?: run {
            val m1 = values.maxOrNull() ?: 0f
            val m2 = secondaryValues?.maxOrNull() ?: 0f
            maxOf(m1, m2, 1f) * 1.15f
        }

        fun drawSeries(series: List<Float>, lineColor: Color, fill: Boolean) {
            if (series.size < 2) return
            val stepX = w / (series.size - 1).coerceAtLeast(1)
            val linePath = Path()
            val fillPath = Path()

            series.forEachIndexed { idx, raw ->
                val x = idx * stepX
                val ratio = (raw / combinedMax).coerceIn(0f, 1f)
                val y = h - (ratio * (h - 6f)) - 3f
                if (idx == 0) {
                    linePath.moveTo(x, y)
                    if (fill) {
                        fillPath.moveTo(x, h)
                        fillPath.lineTo(x, y)
                    }
                } else {
                    linePath.lineTo(x, y)
                    if (fill) fillPath.lineTo(x, y)
                }
            }

            if (fill) {
                fillPath.lineTo(w, h)
                fillPath.close()
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(lineColor.copy(alpha = 0.28f), Color.Transparent),
                        startY = 0f,
                        endY = h
                    )
                )
            }

            drawPath(
                path = linePath,
                color = lineColor,
                style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        drawSeries(values, color, fill = true)
        if (!secondaryValues.isNullOrEmpty()) {
            drawSeries(secondaryValues, secondaryColor, fill = false)
        }
    }
}

@Composable
fun RingGauge(
    percent: Float,
    color: Color,
    label: String,
    size: Dp = 74.dp
) {
    val clamped = percent.coerceIn(0f, 100f)
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 10.dp.toPx().coerceAtMost(this.size.minDimension * 0.14f)
            val inset = strokePx / 2f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            drawArc(
                color = PanelColors.Track,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            drawArc(
                color = color,
                startAngle = 135f,
                sweepAngle = 270f * (clamped / 100f),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }
        Text(
            text = label,
            color = PanelColors.TextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
fun LinearBar(
    percent: Float,
    color: Color,
    modifier: Modifier = Modifier
        .fillMaxWidth()
        .height(7.dp)
) {
    val ratio = (percent / 100f).coerceIn(0f, 1f)
    Canvas(modifier = modifier) {
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(color = PanelColors.Track, cornerRadius = radius)
        if (ratio > 0f) {
            drawRoundRect(
                color = color,
                size = Size(size.width * ratio, size.height),
                cornerRadius = radius
            )
        }
    }
}
