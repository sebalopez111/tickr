package com.tickr.watch.data

import com.tickr.watch.data.local.CachedHistory
import com.tickr.watch.data.local.MeliHistoryCache
import com.tickr.watch.data.remote.YahooFinanceApi
import com.tickr.watch.data.remote.requireResult
import com.tickr.watch.data.remote.toDailyCloses
import com.tickr.watch.domain.ltrp.LtrpCalculator
import com.tickr.watch.domain.model.LtrpGrant
import com.tickr.watch.domain.model.LtrpSnapshot
import java.time.Year

/**
 * Supplies the MELI price history the LTRP valuation runs on: the average of the last
 * 60 trading days, which needs roughly six months of daily closes.
 *
 * Network first, local cache as fallback, so the card keeps showing a value while the
 * watch is offline. Daily closes change once per trading day, so a cache younger than
 * [HISTORY_FRESH_MS] is reused instead of re-downloaded — unless [force] is set.
 */
class LtrpRepository(
    private val api: YahooFinanceApi,
    private val cache: MeliHistoryCache,
    private val clock: () -> Long = System::currentTimeMillis,
    private val currentYear: () -> Int = { Year.now().value },
    private val symbol: String = SYMBOL,
    private val historyFreshMs: Long = HISTORY_FRESH_MS,
) {

    /**
     * Current LTRP valuation, or null when there is nothing to value: no grants
     * configured, or no MELI history at all (network down and never fetched).
     *
     * @param force bypass the history freshness gate (manual refresh).
     */
    suspend fun snapshot(grants: List<LtrpGrant>, force: Boolean = false): LtrpSnapshot? {
        if (grants.isEmpty()) return null
        val year = currentYear()
        val cached = cache.read()

        if (!force && cached != null && clock() - cached.fetchedAt < historyFreshMs) {
            return LtrpCalculator.snapshot(
                grants = grants,
                currentYear = year,
                history = cached.closes,
                stale = false,
                fetchedAt = cached.fetchedAt,
            )
        }

        val fresh = runCatching {
            api.chart(symbol, range = "6mo", interval = "1d")
                .requireResult()
                .toDailyCloses()
        }.getOrNull()

        if (!fresh.isNullOrEmpty()) {
            val at = clock()
            cache.write(CachedHistory(fresh, at))
            return LtrpCalculator.snapshot(
                grants = grants,
                currentYear = year,
                history = fresh,
                stale = false,
                fetchedAt = at,
            )
        }

        // Network failed or Yahoo returned nothing: fall back to the last good history.
        val fallback = cached ?: return null
        return LtrpCalculator.snapshot(
            grants = grants,
            currentYear = year,
            history = fallback.closes,
            stale = true,
            fetchedAt = fallback.fetchedAt,
        )
    }

    companion object {
        const val SYMBOL = "MELI"

        /** Daily closes are stable within a day; no point re-fetching them every refresh. */
        const val HISTORY_FRESH_MS = 6 * 60 * 60 * 1000L
    }
}
