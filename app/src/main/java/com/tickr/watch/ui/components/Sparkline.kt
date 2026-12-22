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

/**
 * Generic sparkline: line + soft gradient fill, plus an optional dashed reference line
 * (previous close). Works for any already-ordered series — intraday prices or the LTRP
 * evolution — so callers pick the color that matches their meaning.
 *
 * A single value draws as a dot; a flat series draws a straight mid-line.
 */
@Composable
fun Sparkline(
    values: List<Double>,
    color: Color,
    modifier: Modifier = Modifier,
    referenceValue: Double? = null,
    label: String = "chart",
) {
    Canvas(
        modifier
            .fillMaxWidth()
            .height(30.dp)
            .semantics {
                contentDescription = if (values.isEmpty()) {
                    "No $label data"
                } else {
                    "$label, ${values.size} points, from ${values.min()} to ${values.max()}"
                }
            },
    ) {
        if (values.isEmpty()) return@Canvas

        val inset = 2.dp.toPx()
        val width = (size.width - 2 * inset).coerceAtLeast(1f)
        val height = (size.height - 2 * inset).coerceAtLeast(1f)

        val reference = referenceValue?.takeIf { it.isFinite() }
        val min = minOf(values.min(), reference ?: values.min())
        val max = maxOf(values.max(), reference ?: values.max())
        val range = (max - min).takeIf { it > 0.0 } ?: 1.0

        fun yFor(value: Double): Float =
            (inset + height - ((value - min) / range) * height).toFloat()

        // Reference line (previous close) when it falls inside the visible range.
        reference?.let { ref ->
            drawLine(
                color = Color(0x66FFFFFF),
                start = Offset(inset, yFor(ref)),
                end = Offset(inset + width, yFor(ref)),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())),
            )
        }

        if (values.size == 1) {
            drawCircle(color, radius = 2.5.dp.toPx(), center = Offset(inset, yFor(values[0])))
            return@Canvas
        }

        val stepX = width / (values.size - 1)
        val line = Path()
        values.forEachIndexed { index, value ->
            val x = inset + index * stepX
            val y = yFor(value)
            if (index == 0) line.moveTo(x, y) else line.lineTo(x, y)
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
                colors = listOf(color.copy(alpha = 0.35f), color.copy(alpha = 0.02f)),
            ),
        )
        drawPath(
            path = line,
            color = color,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
        )

        // Dot on the latest point.
        drawCircle(
            color = color,
            radius = 2.5.dp.toPx(),
            center = Offset(inset + width, yFor(values.last())),
        )
    }
}
