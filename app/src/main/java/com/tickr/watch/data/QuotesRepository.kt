package com.tickr.watch.data

import com.tickr.watch.data.local.QuotesCache
import com.tickr.watch.data.remote.YahooFinanceApi
import com.tickr.watch.data.remote.requireResult
import com.tickr.watch.data.remote.toDailyCloses
import com.tickr.watch.data.remote.toIntradayQuote
import com.tickr.watch.domain.model.DailyClose
import com.tickr.watch.domain.model.Instrument
import com.tickr.watch.domain.model.Quote
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Outcome of one refresh cycle. Quotes are always returned in the requested order;
 * [failures] maps symbol → reason for the instruments that could not be fetched and
 * had no cache to fall back to.
 */
data class RefreshResult(
    val quotes: List<Quote>,
    val fetchedAt: Long,
    val failures: Map<String, String>,
) {
    val fromNetwork: Int get() = quotes.count { !it.stale }
}

/**
 * Single source of truth for quotes: network first, local cache as fallback.
 *
 * Fetching is parallel (bounded to [maxConcurrent] in-flight requests) and failures are
 * isolated per symbol: one bad ticker never blanks the whole list.
 */
class QuotesRepository(
    private val api: YahooFinanceApi,
    private val cache: QuotesCache,
    private val maxConcurrent: Int = 4,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    /** Last known quotes, whatever their age. Empty when nothing was ever fetched. */
    suspend fun cached(): List<Quote> = cache.read()

    /**
     * Fetches every [instruments] entry from Yahoo and persists the successes.
     * Symbols that fail fall back to their cached value (marked `stale = true`).
     */
    suspend fun refresh(instruments: List<Instrument>): RefreshResult {
        if (instruments.isEmpty()) return RefreshResult(emptyList(), clock(), emptyMap())
        val now = clock()
        val semaphore = Semaphore(maxConcurrent)

        val outcomes = coroutineScope {
            instruments.map { instrument ->
                async {
                    val fresh = runCatching {
                        semaphore.withPermit {
                            api.chart(instrument.symbol, range = "1d", interval = "15m")
                                .requireResult()
                                .toIntradayQuote(instrument.symbol, now, instrument.displayName)
                        }
                    }
                    instrument to fresh
                }
            }.awaitAll()
        }

        val successes = outcomes.mapNotNull { (_, result) -> result.getOrNull() }
        if (successes.isNotEmpty()) cache.merge(successes)

        val cachedBySymbol = cache.read().associateBy { it.symbol }
        val quotes = outcomes.mapNotNull { (instrument, result) ->
            result.getOrNull()
                ?: cachedBySymbol[instrument.symbol]?.copy(stale = true)
        }

        val failures = outcomes.mapNotNull { (instrument, result) ->
            result.exceptionOrNull()?.let { instrument.symbol to (it.message ?: "Fetch failed") }
        }.toMap()

        return RefreshResult(
            quotes = quotes,
            fetchedAt = now,
            failures = failures,
        )
    }

    /**
     * Daily closes of [symbol] over ~6 months (enough for a 60-session average plus
     * headroom). Used by the LTRP calculation.
     */
    suspend fun dailyCloses(symbol: String): List<DailyClose> =
        api.chart(symbol, range = "6mo", interval = "1d")
            .requireResult()
            .toDailyCloses()

    /** Exposed for tests that need to seed the cache without the network. */
    suspend fun seedCache(quotes: List<Quote>) = cache.write(quotes)
}
