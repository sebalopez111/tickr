package com.tickr.watch.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.tickr.watch.data.local.CachedHistory
import com.tickr.watch.data.local.MeliHistoryCache
import com.tickr.watch.data.remote.ChartEnvelopeDto
import com.tickr.watch.data.remote.ChartMetaDto
import com.tickr.watch.data.remote.ChartResponseDto
import com.tickr.watch.data.remote.ChartResultDto
import com.tickr.watch.data.remote.IndicatorsDto
import com.tickr.watch.data.remote.QuoteBarsDto
import com.tickr.watch.data.remote.YahooFinanceApi
import com.tickr.watch.domain.model.LtrpGrant
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
/** Daily-bar response for `range=6mo&interval=1d`, oldest first. */
private fun dailyResponse(symbol: String, closes: List<Double>) = ChartResponseDto(
    ChartEnvelopeDto(
        result = listOf(
            ChartResultDto(
                meta = ChartMetaDto(
                    symbol = symbol,
                    regularMarketPrice = closes.last(),
                    chartPreviousClose = closes.last(),
                    longName = "$symbol Inc.",
                    currency = "USD",
                ),
                timestamp = closes.indices.map { it + 1L },
                indicators = IndicatorsDto(
                    quote = listOf(QuoteBarsDto(close = closes)),
                ),
            ),
        ),
        error = null,
    ),
)

private class FakeYahoo(
    private val closes: List<Double>,
    var failing: Boolean = false,
) : YahooFinanceApi {
    var calls = 0

    override suspend fun chart(symbol: String, range: String, interval: String): ChartResponseDto {
        calls++
        if (failing) throw IOException("network down")
        require(range == "6mo") { "unexpected range $range" }
        return dailyResponse(symbol, closes)
    }
}

/**
 * LTRP history sourcing: network first, cache as fallback, freshness gate so a
 * twice-per-refresh watch does not re-download six months of daily bars.
 */
class LtrpRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var store: DataStore<Preferences>
    private lateinit var cache: MeliHistoryCache
    private lateinit var api: FakeYahoo

    /** Controllable clock: [now] drives both fetch timestamps and the freshness gate. */
    private var now = 1_000L
    private val grants = listOf(LtrpGrant(year = 2022, amount = 120_000.0, grantPrice = 1_000.0))

    @Before
    fun setUp() {
        store = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.Unconfined),
        ) { File(tmp.newFolder(), "tickr.preferences_pb") }
        cache = MeliHistoryCache(store)
        api = FakeYahoo(closes = (1..119).map { 1_000.0 + it })
    }

    private fun repo() = LtrpRepository(
        api = api,
        cache = cache,
        clock = { now },
        currentYear = { 2026 },
    )

    // -- Network path -------------------------------------------------------

    @Test
    fun `fetches six months of history and values the grants`() = runBlocking {
        val snapshot = repo().snapshot(grants)!!

        assertEquals(1, api.calls)
        assertFalse(snapshot.stale)
        assertEquals(now, snapshot.fetchedAt)
        assertEquals(60, snapshot.evolution.size)
        assertTrue(snapshot.total > 0.0)
        // 119 daily closes were persisted for the next offline run.
        assertEquals(119, cache.read()!!.closes.size)
        assertEquals(now, cache.read()!!.fetchedAt)
    }

    @Test
    fun `history younger than the freshness gate is reused instead of refetched`() = runBlocking {
        repo().snapshot(grants)!!
        assertEquals(1, api.calls)

        now += 60 * 60 * 1000 // one hour later, still inside the six-hour gate
        val second = repo().snapshot(grants)!!

        assertEquals("gate must short-circuit the network", 1, api.calls)
        assertFalse(second.stale)
    }

    @Test
    fun `a forced refresh bypasses the freshness gate`() = runBlocking {
        repo().snapshot(grants)!!
        now += 60 * 60 * 1000

        repo().snapshot(grants, force = true)!!

        assertEquals(2, api.calls)
    }

    @Test
    fun `history older than the gate is downloaded again`() = runBlocking {
        repo().snapshot(grants)!!
        now += 7 * 60 * 60 * 1000 // seven hours

        repo().snapshot(grants)!!

        assertEquals(2, api.calls)
    }

    // -- Fallback path ------------------------------------------------------

    @Test
    fun `network failure falls back to the cache marked stale`() = runBlocking {
        repo().snapshot(grants)!! // seeds the cache at `now`
        val fetchedAt = cache.read()!!.fetchedAt

        api.failing = true
        now += 7 * 60 * 60 * 1000
        val snapshot = repo().snapshot(grants)!!

        assertTrue(snapshot.stale)
        assertEquals(fetchedAt, snapshot.fetchedAt)
        assertTrue(snapshot.total > 0.0)
    }

    @Test
    fun `network failure with no cache returns null`() = runBlocking {
        api.failing = true

        assertNull(repo().snapshot(grants))
    }

    @Test
    fun `network returning nothing falls back to the cache`() = runBlocking {
        repo().snapshot(grants)!!
        val emptyApi = FakeYahoo(closes = emptyList())
        val emptyRepo = LtrpRepository(
            api = emptyApi,
            cache = cache,
            clock = { now },
            currentYear = { 2026 },
        )

        now += 7 * 60 * 60 * 1000
        val snapshot = emptyRepo.snapshot(grants)!!

        assertTrue("empty response must serve the cache", snapshot.stale)
    }

    // -- Nothing to value ---------------------------------------------------

    @Test
    fun `no grants means no snapshot and no network traffic`() = runBlocking {
        val snapshot = repo().snapshot(emptyList())

        assertNull(snapshot)
        assertEquals("must not fetch history without grants", 0, api.calls)
    }

    @Test
    fun `a grant from the current year is worth zero but still renders`() = runBlocking {
        val current = listOf(LtrpGrant(year = 2026, amount = 120_000.0, grantPrice = 1_000.0))
        val snapshot = repo().snapshot(current)!!

        assertEquals(0, snapshot.installments)
        assertEquals(0.0, snapshot.total, 1e-9)
        assertTrue(snapshot.evolution.all { it.value == 0.0 })
    }

    // -- Persistence --------------------------------------------------------

    @Test
    fun `cached history survives a repository restart`() = runBlocking {
        repo().snapshot(grants)!!

        // Same underlying DataStore, brand new cache + repository instances.
        val restarted = LtrpRepository(
            api = FakeYahoo(closes = emptyList(), failing = true),
            cache = MeliHistoryCache(store),
            clock = { now },
            currentYear = { 2026 },
        )
        now += 7 * 60 * 60 * 1000

        val snapshot = restarted.snapshot(grants)!!

        assertNotNull(snapshot)
        assertTrue(snapshot.stale)
    }
}
