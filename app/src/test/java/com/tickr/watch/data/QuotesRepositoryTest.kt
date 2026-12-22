package com.tickr.watch.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.tickr.watch.data.local.QuotesCache
import com.tickr.watch.data.remote.ChartEnvelopeDto
import com.tickr.watch.data.remote.ChartMetaDto
import com.tickr.watch.data.remote.ChartResponseDto
import com.tickr.watch.data.remote.ChartResultDto
import com.tickr.watch.data.remote.IndicatorsDto
import com.tickr.watch.data.remote.QuoteBarsDto
import com.tickr.watch.data.remote.YahooFinanceApi
import com.tickr.watch.domain.model.Instrument
import com.tickr.watch.domain.model.Quote
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Minimal success payload for a symbol, with two intraday points. */
private fun response(symbol: String, price: Double) = ChartResponseDto(
    ChartEnvelopeDto(
        result = listOf(
            ChartResultDto(
                meta = ChartMetaDto(
                    symbol = symbol,
                    regularMarketPrice = price,
                    chartPreviousClose = price - 10.0,
                    longName = "$symbol Inc.",
                    currency = "USD",
                ),
                timestamp = listOf(1L, 2L),
                indicators = IndicatorsDto(
                    quote = listOf(QuoteBarsDto(close = listOf(price - 5.0, price))),
                ),
            ),
        ),
        error = null,
    ),
)

/**
 * Repository behaviour with a scripted [FakeYahoo]: parallel refresh, per-symbol
 * isolation, cache fallback with the stale flag, and persistence of successes.
 */
class QuotesRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun cache(): QuotesCache {
        val file = File(tmp.newFolder(), "prefs.preferences_pb")
        val store: DataStore<Preferences> = PreferenceDataStoreFactory.create(
            corruptionHandler = null,
            migrations = emptyList(),
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined),
        ) { file }
        return QuotesCache(store)
    }

    private class FakeYahoo(
        private val prices: Map<String, Double>,
        private val failing: Set<String> = emptySet(),
    ) : YahooFinanceApi {
        val requested = mutableListOf<String>()

        override suspend fun chart(symbol: String, range: String, interval: String): ChartResponseDto {
            requested += symbol
            if (symbol in failing) throw java.io.IOException("network down for $symbol")
            val price = prices[symbol] ?: error("unexpected symbol $symbol")
            return response(symbol, price)
        }
    }

    @Test
    fun `refresh returns quotes in requested order with computed deltas`() = runTest {
        val api = FakeYahoo(mapOf("MELI" to 1488.75, "AAPL" to 227.16, "SPY" to 604.88))
        val repo = QuotesRepository(api, cache(), clock = { 42L })

        val result = repo.refresh(
            listOf(
                Instrument("AAPL", "Apple"),
                Instrument("MELI", "MercadoLibre"),
                Instrument("SPY", "S&P 500"),
            ),
        )

        assertEquals(listOf("AAPL", "MELI", "SPY"), result.quotes.map { it.symbol })
        assertEquals(3, result.fromNetwork)
        assertEquals(42L, result.fetchedAt)
        assertTrue(result.failures.isEmpty())

        val meli = result.quotes[1]
        assertEquals("MercadoLibre", meli.name)
        assertEquals(1488.75, meli.price, 0.0001)
        assertEquals(1478.75, meli.previousClose!!, 0.0001)
        assertEquals(10.0, meli.change!!, 0.0001)
        assertEquals(2, meli.points.size)
    }

    @Test
    fun `one failing symbol does not blank the others`() = runTest {
        val api = FakeYahoo(mapOf("MELI" to 1488.75), failing = setOf("BROKEN"))
        val repo = QuotesRepository(api, cache())

        val result = repo.refresh(
            listOf(Instrument("MELI", "MercadoLibre"), Instrument("BROKEN", "Broken Co")),
        )

        assertEquals(1, result.quotes.size)
        assertEquals("MELI", result.quotes.single().symbol)
        assertEquals(setOf("BROKEN"), result.failures.keys)
    }

    @Test
    fun `failing symbol falls back to cache marked stale`() = runTest {
        val api = FakeYahoo(mapOf(), failing = setOf("MELI"))
        val repo = QuotesRepository(api, cache())
        repo.seedCache(
            listOf(Quote(symbol = "MELI", name = "MercadoLibre", price = 1400.0, fetchedAt = 7L)),
        )

        val result = repo.refresh(listOf(Instrument("MELI", "MercadoLibre")))

        assertEquals(1, result.quotes.size)
        val quote = result.quotes.single()
        assertEquals(1400.0, quote.price, 0.0001)
        assertTrue("expected stale flag", quote.stale)
        assertEquals(0, result.fromNetwork)
        // The failure is still reported so the UI can badge it.
        assertEquals(setOf("MELI"), result.failures.keys)
    }

    @Test
    fun `successful refresh persists quotes for the next cold start`() = runTest {
        val store = cache()
        val api = FakeYahoo(mapOf("MELI" to 1488.75))
        val repo = QuotesRepository(api, store)

        repo.refresh(listOf(Instrument("MELI", "MercadoLibre")))

        val persisted = store.read()
        assertEquals(1, persisted.size)
        assertEquals("MELI", persisted.single().symbol)
        assertEquals(1488.75, persisted.single().price, 0.0001)
        assertEquals(false, persisted.single().stale)
    }

    @Test
    fun `refresh replaces stale cache entry with fresh data`() = runTest {
        val store = cache()
        store.write(listOf(Quote(symbol = "MELI", name = "old", price = 1.0, stale = true)))
        val repo = QuotesRepository(FakeYahoo(mapOf("MELI" to 1488.75)), store)

        val result = repo.refresh(listOf(Instrument("MELI", "MercadoLibre")))

        assertEquals(1488.75, result.quotes.single().price, 0.0001)
        assertEquals(false, result.quotes.single().stale)
        val persisted = store.read()
        assertEquals(1, persisted.size)
        assertEquals(1488.75, persisted.single().price, 0.0001)
    }

    @Test
    fun `empty watchlist short-circuits without network calls`() = runTest {
        val api = FakeYahoo(mapOf())
        val repo = QuotesRepository(api, cache())

        val result = repo.refresh(emptyList())

        assertTrue(result.quotes.isEmpty())
        assertTrue(result.failures.isEmpty())
        assertTrue(api.requested.isEmpty())
    }

    @Test
    fun `cache round-trips through datastore`() = runTest {
        val store = cache()
        val quote = Quote(
            symbol = "MELI",
            name = "MercadoLibre",
            price = 1488.75,
            previousClose = 1456.64,
            currency = "USD",
            points = listOf(
                com.tickr.watch.domain.model.PricePoint(1L, 1470.0),
                com.tickr.watch.domain.model.PricePoint(2L, 1488.75),
            ),
            fetchedAt = 99L,
        )

        store.write(listOf(quote))

        assertEquals(listOf(quote), store.read())
    }
}
