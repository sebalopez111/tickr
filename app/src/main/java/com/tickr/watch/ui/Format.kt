package com.tickr.watch.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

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

/** Whole USD amounts drop the cents: 120000 → "120,000"; anything fractional keeps them. */
fun amountText(value: Double): String = when {
    !value.isFinite() -> "—"
    value == floor(value) && abs(value) < 1e15 -> "%,.0f".format(Locale.US, value)
    else -> priceText(value)
}

/** Round-trips a stored amount into a plain field value: 120000 → "120000", 12.5 → "12.5". */
fun inputNumber(value: Double): String =
    if (value.isFinite() && value == floor(value)) "%.0f".format(Locale.US, value) else "$value"

/**
 * Parses what the user typed into a USD field: strips grouping separators and accepts
 * either a period or a decimal comma, so values such as "1,200.50" and "1200,50" work.
 * Blank/invalid input returns null.
 */
fun parseUsd(raw: String): Double? {
    val value = raw.trim().takeIf { it.isNotEmpty() } ?: return null
    val normalized = when {
        ',' in value && '.' in value -> value.replace(",", "")
        ',' in value && value.count { it == ',' } == 1 &&
            value.substringAfterLast(',').length in 1..2 -> value.replace(',', '.')
        else -> value.replace(",", "")
    }
    return normalized.toDoubleOrNull()?.takeIf { it.isFinite() }
}

/** Wall-clock time of a fetch timestamp: "14:32". */
fun timeText(epochMillis: Long): String =
    if (epochMillis <= 0L) "—" else timeFormat.format(Date(epochMillis))
