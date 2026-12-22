package com.tickr.watch.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Number and time formatting for the watch UI. English labels, USD amounts. */

private val timeFormat = SimpleDateFormat("HH:mm", Locale.US)

/** 2184.5 → "2,184.50"; 0.0123 → "0.0123" (small prices need more precision). */
fun priceText(value: Double): String = when {
    !value.isFinite() -> "—"
    abs(value) < 1.0 -> "%.4f".format(Locale.US, value)
    else -> "%,.2f".format(Locale.US, value)
}

/** Signed absolute delta: 45.9 → "+45.90", -0.96 → "-0.96". */
fun deltaText(value: Double): String = when {
    !value.isFinite() -> "—"
    value >= 0 -> "+${priceText(value)}"
    else -> "-${priceText(abs(value))}"
}

/** Signed percentage: 2.14 → "+2.14%", -0.42 → "-0.42%". */
fun percentText(value: Double): String =
    if (!value.isFinite()) "—" else "%+.2f%%".format(Locale.US, value)

/** Wall-clock time of a fetch timestamp: "14:32". */
fun timeText(epochMillis: Long): String =
    if (epochMillis <= 0L) "—" else timeFormat.format(Date(epochMillis))
