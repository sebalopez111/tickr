package com.tickr.watch.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme

/** Palette tuned for an AMOLED watch face: pure black background, high-contrast cards. */
object TickrColors {
    val background = Color.Black
    val card = Color(0xFF19191C)
    val cardBorder = Color(0xFF2A2A2E)

    val gain = Color(0xFF30D158)
    val loss = Color(0xFFFF453A)
    val neutral = Color(0xFFA1A1AA)

    val accent = Color(0xFF60A5FA)
    val ltrp = Color(0xFFFFD60A)

    /** Positive/negative color for a signed delta. */
    fun trend(value: Double): Color = when {
        value > 0 -> gain
        value < 0 -> loss
        else -> neutral
    }
}

private fun tickrColorScheme(): ColorScheme = ColorScheme(
    background = TickrColors.background,
    onBackground = Color.White,
    surfaceContainerLow = TickrColors.card,
    surfaceContainer = TickrColors.card,
    surfaceContainerHigh = Color(0xFF232326),
    onSurface = Color.White,
    onSurfaceVariant = TickrColors.neutral,
    outline = Color(0xFF3F3F46),
    outlineVariant = Color(0xFF27272A),
    primary = TickrColors.accent,
    onPrimary = Color.Black,
    secondary = TickrColors.neutral,
    error = TickrColors.loss,
)

@androidx.compose.runtime.Composable
fun TickrTheme(content: @androidx.compose.runtime.Composable () -> Unit) {
    MaterialTheme(colorScheme = tickrColorScheme(), content = content)
}
