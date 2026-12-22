package com.tickr.watch.ui

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.tickr.watch.data.QuotesRepository
import com.tickr.watch.data.local.ConfigRepository
import com.tickr.watch.data.local.QuotesCache
import com.tickr.watch.data.remote.ChartEnvelopeDto
import com.tickr.watch.data.remote.ChartMetaDto
import com.tickr.watch.data.remote.ChartResponseDto
import com.tickr.watch.data.remote.ChartResultDto
import com.tickr.watch.data.remote.IndicatorsDto
import com.tickr.watch.data.remote.QuoteBarsDto
import com.tickr.watch.data.remote.YahooFinanceApi
import com.tickr.watch.domain.model.Instrument
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private fun success(symbol: String, price: Double) = ChartResponseDto(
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

private class FakeYahoo(
    private val prices: Map<String, Double>,
    val failing: MutableSet<String> = mutableSetOf(),
) : YahooFinanceApi {
    val requested = mutableListOf<String>()

    override suspend fun chart(symbol: String, range: String, interval: String): ChartResponseDto {
        requested += symbol
        if (symbol in failing) throw IOException("network down for $symbol")
        val price = prices[symbol] ?: error("unexpected symbol $symbol")
        return success(symbol, price)
    }
}

/**
 * Home screen behaviour: refresh on watchlist change, the foreground/background
 * refresh policy, and the failure states.
 *
 * The regression that matters most here: config and quote cache share one DataStore,
 * so every cache write re-emits `config.instruments`. The view model must not treat
 * that as a watchlist change — otherwise refresh cancels and relaunches itself forever
 * (the UI sat on "Refreshing…" permanently).
 */
class HomeViewModelTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()

    /** Shared fake clock so gap logic is deterministic. */
    private var now = 0L

    private lateinit var store: DataStore<Preferences>
    private lateinit var dataScope: CoroutineScope
    private lateinit var config: ConfigRepository
    private lateinit var api: FakeYahoo
    private lateinit var repo: QuotesRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        dataScope = CoroutineScope(Dispatchers.Unconfined)
        // One store for config *and* quote cache, exactly like AppGraph — this is what
        // makes the re-emission regression reproducible.
        store = PreferenceDataStoreFactory.create(scope = dataScope) {
            File(tmp.newFolder(), "tickr.preferences_pb")
        }
        config = ConfigRepository(store)
        api = FakeYahoo(mapOf("MELI" to 1488.75, "AAPL" to 227.16))
        repo = QuotesRepository(api, QuotesCache(store), clock = { now })
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** Fresh view model per test, with a short auto-refresh interval and controlled gap. */
    private fun TestScope.viewModel(
        autoRefreshMs: Long = 60_000L,
        minRefreshGapMs: Long = 15_000L,
    ): HomeViewModel = HomeViewModel(
        config = config,
        quotes = repo,
        autoRefreshMs = autoRefreshMs,
        minRefreshGapMs = minRefreshGapMs,
        clock = { now },
    )

    // -- Watchlist driven refresh ------------------------------------------

    @Test
    fun `adding an instrument fetches it exactly once`() = runTest(dispatcher.scheduler) {
        val vm = viewModel()
        advanceUntilIdle()

        config.addInstrument("MELI", "MercadoLibre")
        advanceUntilIdle()

        assertEquals(listOf("MELI"), api.requested)
        assertEquals(listOf("MELI"), vm.state.value.quotes.map { it.symbol })

        // Cache writes re-emit config.instruments; that must not restart the fetch.
        // Before the fix this looped forever and the screen stayed on "Refreshing…".
        advanceUntilIdle()
        assertEquals("cache writes must not re-trigger a refresh", 1, api.requested.size)
        assertTrue("refresh must settle", !vm.state.value.refreshing)
    }

    @Test
    fun `empty watchlist never touches the network`() = runTest(dispatcher.scheduler) {
        val vm = viewModel()
        advanceUntilIdle()

        assertTrue(vm.state.value.isEmpty)
        assertTrue(api.requested.isEmpty())
        assertTrue(!vm.state.value.refreshing)
    }

    @Test
    fun `clearing the watchlist clears the quotes`() = runTest(dispatcher.scheduler) {
        val vm = viewModel()
        config.addInstrument("MELI", "MercadoLibre")
        advanceUntilIdle()
        assertEquals(1, vm.state.value.quotes.size)

        config.removeInstrument("MELI")
        advanceUntilIdle()

        assertTrue(vm.state.value.isEmpty)
        assertTrue(vm.state.value.quotes.isEmpty())
        assertNull(vm.state.value.error)
    }

    // -- Foreground / background refresh policy -----------------------------

    @Test
    fun `auto refresh runs while foreground and stops in background`() =
        runTest(dispatcher.scheduler) {
            val vm = viewModel(autoRefreshMs = 5_000L, minRefreshGapMs = 600_000L)
            config.addInstrument("MELI", "MercadoLibre")
            advanceUntilIdle()
            assertEquals(1, api.requested.size)

            vm.onForeground() // gap not elapsed → no immediate refetch, timer starts
            assertEquals(1, api.requested.size)

            advanceTimeBy(6_000L)
            runCurrent()
            assertEquals("timer must refetch", 2, api.requested.size)

            vm.onBackground()
            advanceTimeBy(60_000L)
            runCurrent()
            assertEquals("no refresh while backgrounded", 2, api.requested.size)
        }

    @Test
    fun `foreground does not refetch data younger than the gap`() = runTest(dispatcher.scheduler) {
        val vm = viewModel(minRefreshGapMs = 15_000L)
        config.addInstrument("MELI", "MercadoLibre")
        advanceUntilIdle()
        assertEquals(1, api.requested.size)

        // NOTE: onForeground starts the periodic timer, whose `while(true) delay()` never
        // lets the scheduler go idle — so stop it before any advanceUntilIdle().
        now = 5_000L
        vm.onForeground()
        vm.onBackground()
        advanceUntilIdle()
        assertEquals("too fresh to refetch", 1, api.requested.size)

        now = 20_000L
        vm.onForeground()
        vm.onBackground()
        advanceUntilIdle()
        assertEquals("past the gap, refetch", 2, api.requested.size)
    }

    // -- Manual refresh ------------------------------------------------------

    @Test
    fun `manual refresh refetches even when data is fresh`() = runTest(dispatcher.scheduler) {
        val vm = viewModel()
        config.addInstrument("MELI", "MercadoLibre")
        advanceUntilIdle()
        assertEquals(1, api.requested.size)

        vm.refresh(force = true)
        advanceUntilIdle()

        assertEquals("manual refresh ignores the gap", 2, api.requested.size)
        assertNull(vm.state.value.error)
    }

    // -- Failure states ------------------------------------------------------

    @Test
    fun `total failure with no cache surfaces an error`() = runTest(dispatcher.scheduler) {
        api.failing += "MELI"
        val vm = viewModel()
        config.addInstrument("MELI", "MercadoLibre")
        advanceUntilIdle()

        assertTrue(vm.state.value.quotes.isEmpty())
        assertNotNull(vm.state.value.error)
        assertEquals(setOf("MELI"), vm.state.value.failures.keys)
        assertTrue(!vm.state.value.refreshing)
    }

    @Test
    fun `failed symbol falls back to cache marked stale`() = runTest(dispatcher.scheduler) {
        val vm = viewModel()
        config.addInstrument("MELI", "MercadoLibre")
        advanceUntilIdle()
        assertEquals(1, vm.state.value.quotes.size)
        assertTrue(!vm.state.value.stale)

        api.failing += "MELI"
        vm.refresh(force = true)
        advanceUntilIdle()

        assertEquals(1, vm.state.value.quotes.size)
        assertTrue("stale flag must be set", vm.state.value.stale)
        assertTrue(vm.state.value.quotes[0].stale)
        assertNull("cache fallback is not an error", vm.state.value.error)
    }

    // -- Names come from config, not from the cache --------------------------

    @Test
    fun `display name follows config even when the cache has an older one`() =
        runTest(dispatcher.scheduler) {
            val vm = viewModel()
            config.addInstrument("MELI", "Old Name")
            advanceUntilIdle()
            assertEquals("Old Name", vm.state.value.quotes[0].name)

            config.renameInstrument("MELI", "MercadoLibre")
            advanceUntilIdle()

            assertEquals("MercadoLibre", vm.state.value.quotes[0].name)
        }

    @Test
    fun `quotes follow watchlist order`() = runTest(dispatcher.scheduler) {
        val vm = viewModel()
        config.addInstrument("MELI", "MercadoLibre")
        config.addInstrument("AAPL", "Apple")
        advanceUntilIdle()
        assertEquals(listOf("MELI", "AAPL"), vm.state.value.quotes.map { it.symbol })

        config.moveInstrument("AAPL", 0)
        advanceUntilIdle()

        assertEquals(listOf("AAPL", "MELI"), vm.state.value.quotes.map { it.symbol })
    }

    @Test
    fun `config survives a repository restart`() = runTest(dispatcher.scheduler) {
        config.addInstrument("MELI", "MercadoLibre")
        val vm = viewModel()
        advanceUntilIdle()

        val reloaded = ConfigRepository(store).instruments.first()
        assertEquals(listOf(Instrument("MELI", "MercadoLibre")), reloaded)
        assertEquals(1, vm.state.value.instruments.size)
    }
}
