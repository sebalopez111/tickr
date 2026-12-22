package com.tickr.watch.domain.model

import kotlinx.serialization.Serializable

/** A single price observation in an intraday series (epoch seconds + price). */
@Serializable
data class PricePoint(val epochSeconds: Long, val price: Double)

/** Daily close of an instrument (epoch seconds of the session + closing price). */
@Serializable
data class DailyClose(val epochSeconds: Long, val close: Double)

/**
 * Snapshot of an instrument quote.
 *
 * @property previousClose close of the previous trading day; null when Yahoo omits it,
 *   in which case [change] and [changePercent] are also null (UI hides the deltas).
 * @property stale true when this value was served from the local cache because the
 *   network refresh failed.
 */
@Serializable
data class Quote(
    val symbol: String,
    val name: String,
    val price: Double,
    val previousClose: Double? = null,
    val currency: String? = null,
    val marketState: String? = null,
    val points: List<PricePoint> = emptyList(),
    val fetchedAt: Long = 0L,
    val stale: Boolean = false,
) {
    val change: Double?
        get() = previousClose?.let { price - it }

    val changePercent: Double?
        get() = previousClose?.takeIf { it != 0.0 }?.let { (price - it) / it * 100.0 }
}
