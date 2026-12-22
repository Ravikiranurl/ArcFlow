package com.arcflow.archiver.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Smooth Material You bezier sparkline showing live MB/s throughput over time.
 */
@Composable
fun ThroughputSparkline(
    samples: List<Float>,
    modifier: Modifier = Modifier,
    height: Dp = 64.dp,
    lineColor: Color = MaterialTheme.colorScheme.primary
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // Subtle baseline guides
        drawLine(
            color = gridColor,
            start = Offset(0f, h * 0.5f),
            end = Offset(w, h * 0.5f),
            strokeWidth = 1.dp.toPx()
        )
        drawLine(
            color = gridColor,
            start = Offset(0f, h - 1.dp.toPx()),
            end = Offset(w, h - 1.dp.toPx()),
            strokeWidth = 1.dp.toPx()
        )

        if (samples.size < 2) return@Canvas

        val maxVal = (samples.maxOrNull() ?: 1f).coerceAtLeast(1f) * 1.15f
        val stepX = w / (samples.size - 1).coerceAtLeast(1)

        val points = samples.mapIndexed { idx, value ->
            val x = idx * stepX
            val normalized = (value / maxVal).coerceIn(0f, 1f)
            val y = h - (normalized * (h * 0.85f)) - (h * 0.06f)
            Offset(x, y)
        }

        val linePath = Path().apply {
            moveTo(points.first().x, points.first().y)
            for (i in 1 until points.size) {
                val prev = points[i - 1]
                val curr = points[i]
                val ctrlX = (prev.x + curr.x) * 0.5f
                cubicTo(ctrlX, prev.y, ctrlX, curr.y, curr.x, curr.y)
            }
        }

        val fillPath = Path().apply {
            addPath(linePath)
            lineTo(points.last().x, h)
            lineTo(points.first().x, h)
            close()
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    lineColor.copy(alpha = 0.28f),
                    lineColor.copy(alpha = 0.02f)
                )
            )
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(
                width = 2.5.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        // Highlight latest throughput point
        val last = points.last()
        drawCircle(color = lineColor.copy(alpha = 0.24f), radius = 7.dp.toPx(), center = last)
        drawCircle(color = lineColor, radius = 3.5.dp.toPx(), center = last)
    }
}
