package com.tickr.watch.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tickr.watch.domain.model.PricePoint
import com.tickr.watch.ui.theme.TickrColors

/**
 * Intraday sparkline: line + soft gradient fill, colored by the day trend.
 * Flat series (single point or zero range) draw as a straight mid-line.
 */
@Composable
fun Sparkline(
    points: List<PricePoint>,
    positive: Boolean,
    modifier: Modifier = Modifier,
    referencePrice: Double? = null,
) {
    val lineColor = if (positive) TickrColors.gain else TickrColors.loss
    Canvas(
        modifier
            .fillMaxWidth()
            .height(30.dp)
            .semantics {
                contentDescription = if (points.isEmpty()) {
                    "No intraday data"
                } else {
                    "Intraday chart, ${points.size} points, " +
                        "from ${points.first().price} to ${points.last().price}"
                }
            },
    ) {
        if (points.isEmpty()) return@Canvas

        val inset = 2.dp.toPx()
        val width = (size.width - 2 * inset).coerceAtLeast(1f)
        val height = (size.height - 2 * inset).coerceAtLeast(1f)

        val prices = points.map { it.price }
        val min = prices.min()
        val max = prices.max()
        val range = (max - min).takeIf { it > 0.0 } ?: 1.0

        fun yFor(value: Double): Float =
            (inset + height - ((value - min) / range) * height).toFloat()

        // Reference line (previous close) when it falls inside the visible range.
        referencePrice?.takeIf { it in min..max }?.let { ref ->
            drawLine(
                color = Color(0x66FFFFFF),
                start = Offset(inset, yFor(ref)),
                end = Offset(inset + width, yFor(ref)),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())),
            )
        }

        val stepX = if (points.size > 1) width / (points.size - 1) else 0f
        val line = Path()
        points.forEachIndexed { index, point ->
            val x = inset + index * stepX
            val y = yFor(point.price)
            if (index == 0) line.moveTo(x, y) else line.lineTo(x, y)
        }

        if (points.size == 1) {
            drawCircle(lineColor, radius = 2.5.dp.toPx(), center = Offset(inset, yFor(points[0].price)))
            return@Canvas
        }

        // Gradient fill under the line.
        val fill = Path().apply {
            addPath(line)
            lineTo(inset + width, inset + height)
            lineTo(inset, inset + height)
            close()
        }
        drawPath(
            path = fill,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.35f), lineColor.copy(alpha = 0.02f)),
            ),
        )
        drawPath(
            path = line,
            color = lineColor,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
        )

        // Dot on the latest point.
        drawCircle(
            color = lineColor,
            radius = 2.5.dp.toPx(),
            center = Offset(inset + width, yFor(points.last().price)),
        )
    }
}
