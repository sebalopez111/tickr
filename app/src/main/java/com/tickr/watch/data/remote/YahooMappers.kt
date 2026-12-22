package com.tickr.watch.data.remote

import com.tickr.watch.domain.model.DailyClose
import com.tickr.watch.domain.model.PricePoint
import com.tickr.watch.domain.model.Quote

/** Throws [YahooException] when the envelope reports an error or contains no result. */
fun ChartResponseDto.requireResult(): ChartResultDto {
    val envelope = chart
    envelope.error?.let { error ->
        throw YahooException(error.code, error.description ?: "Yahoo Finance error ${error.code}")
    }
    return envelope.result?.firstOrNull()
        ?: throw YahooException(null, "Yahoo Finance returned no result")
}

/**
 * Maps a `range=1d&interval=15m` response to a [Quote].
 *
 * @param displayName display name from the local watchlist; when present it wins over the
 *   name Yahoo reports, so the user's own labeling is always respected.
 */
fun ChartResultDto.toIntradayQuote(
    symbol: String,
    fetchedAt: Long,
    displayName: String? = null,
): Quote {
    val bars = indicators?.quote?.firstOrNull()
    val closes = bars?.close.orEmpty()
    val timestamps = timestamp.orEmpty()

    val points = timestamps
        .zip(closes) { epochSeconds, close -> close?.let { PricePoint(epochSeconds, it) } }
        .filterNotNull()

    val price = meta.regularMarketPrice ?: points.lastOrNull()?.price
        ?: throw YahooException(null, "No price available for $symbol")

    // chartPreviousClose is the previous trading day close; previousClose is the same
    // value Yahoo repeats in the meta. Prefer the explicit chart field.
    val previousClose = meta.chartPreviousClose ?: meta.previousClose

    return Quote(
        symbol = meta.symbol ?: symbol,
        name = displayName ?: meta.longName ?: meta.shortName ?: symbol,
        price = price,
        previousClose = previousClose,
        currency = meta.currency,
        marketState = meta.marketState,
        points = points,
        fetchedAt = fetchedAt,
        stale = false,
    )
}

/** Maps a `range=6mo&interval=1d` response to daily closes, newest last. */
fun ChartResultDto.toDailyCloses(): List<DailyClose> {
    val bars = indicators?.quote?.firstOrNull()
    val closes = bars?.close.orEmpty()
    val timestamps = timestamp.orEmpty()
    return timestamps
        .zip(closes) { epochSeconds, close -> close?.let { DailyClose(epochSeconds, it) } }
        .filterNotNull()
}
