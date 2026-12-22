package com.tickr.watch.data.remote

import com.tickr.watch.domain.model.DailyClose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Parsing tests against real payloads captured from Yahoo Finance (see
 * src/test/resources/yahoo/). The 1d fixture has 27 fifteen-minute bars; the 6mo
 * fixture has 128 daily sessions.
 */
class YahooParsingTest {

    private fun fixture(name: String): String =
        requireNotNull(javaClass.getResourceAsStream("/yahoo/$name")) { "missing fixture $name" }
            .bufferedReader().readText()

    private fun parse(name: String): ChartResultDto =
        yahooJson.decodeFromString<ChartResponseDto>(fixture(name)).requireResult()

    @Test
    fun `intraday quote maps price, previous close and deltas`() {
        val quote = parse("chart_1d_15m.json").toIntradayQuote("MELI", fetchedAt = 1_000L)

        assertEquals("MELI", quote.symbol)
        assertEquals("MercadoLibre, Inc.", quote.name)
        assertEquals(1488.75, quote.price, 0.0001)
        assertEquals(1456.64, quote.previousClose!!, 0.0001)
        assertEquals("USD", quote.currency)
        assertEquals(1_000L, quote.fetchedAt)
        assertEquals(false, quote.stale)

        // Deltas vs the previous close, computed by the domain model.
        assertEquals(1488.75 - 1456.64, quote.change!!, 0.0001)
        assertEquals((1488.75 - 1456.64) / 1456.64 * 100.0, quote.changePercent!!, 0.0001)
        assertTrue(quote.change!! > 0)
    }

    @Test
    fun `intraday series keeps timestamps aligned with non-null closes`() {
        val quote = parse("chart_1d_15m.json").toIntradayQuote("MELI", fetchedAt = 1_000L)

        assertEquals(27, quote.points.size)
        // Chronological and strictly increasing timestamps.
        assertTrue(quote.points.zipWithNext().all { (a, b) -> a.epochSeconds < b.epochSeconds })
        // First and last closes of the captured session.
        assertEquals(1473.02, quote.points.first().price, 0.0001)
        assertEquals(1488.75, quote.points.last().price, 0.0001)
    }

    @Test
    fun `display name from watchlist wins over yahoo name`() {
        val quote = parse("chart_1d_15m.json")
            .toIntradayQuote("MELI", fetchedAt = 1_000L, displayName = "My MELI label")

        assertEquals("My MELI label", quote.name)
    }

    @Test
    fun `daily closes drop null entries and keep order`() {
        val closes = parse("chart_6mo_1d.json").toDailyCloses()

        assertEquals(128, closes.size)
        assertTrue(closes.zipWithNext().all { (a, b) -> a.epochSeconds < b.epochSeconds })
        assertEquals(1488.75, closes.last().close, 0.0001)
        // Enough history for a 60-session average.
        assertTrue(closes.size >= 60)
    }

    @Test
    fun `daily closes tolerate nulls in the series`() {
        val dto = ChartResultDto(
            meta = ChartMetaDto(symbol = "X"),
            timestamp = listOf(10L, 20L, 30L),
            indicators = IndicatorsDto(
                quote = listOf(QuoteBarsDto(close = listOf(1.0, null, 3.0))),
            ),
        )

        val closes = dto.toDailyCloses()

        assertEquals(listOf(DailyClose(10L, 1.0), DailyClose(30L, 3.0)), closes)
    }

    @Test
    fun `missing price throws YahooException instead of crashing`() {
        val dto = ChartResultDto(
            meta = ChartMetaDto(symbol = "X"),
            timestamp = emptyList(),
            indicators = IndicatorsDto(quote = listOf(QuoteBarsDto(close = emptyList()))),
        )

        assertThrows(YahooException::class.java) { dto.toIntradayQuote("X", fetchedAt = 0L) }
    }

    @Test
    fun `error envelope surfaces yahoo code and description`() {
        val response = yahooJson.decodeFromString<ChartResponseDto>(
            """{"chart":{"result":null,"error":{"code":"Not Found","description":"No data found, symbol may be delisted"}}}""",
        )

        val error = assertThrows(YahooException::class.java) { response.requireResult() }
        assertEquals("Not Found", error.code)
        assertTrue(error.message!!.contains("delisted"))
    }

    @Test
    fun `empty result throws rather than returning null`() {
        val response = ChartResponseDto(ChartEnvelopeDto(result = emptyList(), error = null))

        assertThrows(YahooException::class.java) { response.requireResult() }
    }

    @Test
    fun `unknown fields in real payload are ignored`() {
        // The real fixture contains many fields the DTOs do not declare (fiftyTwoWeekHigh,
        // tradingPeriods, currentTradingPeriod, ...). Parsing must not fail on them.
        val quote = parse("chart_1d_15m.json").toIntradayQuote("MELI", fetchedAt = 1L)

        assertNotNull(quote.price)
        assertNull(quote.stale.takeIf { it })
    }
}
