package com.tickr.watch.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tickr.watch.data.LtrpRepository
import com.tickr.watch.data.QuotesRepository
import com.tickr.watch.data.local.ConfigRepository
import com.tickr.watch.domain.model.Instrument
import com.tickr.watch.domain.model.LtrpGrant
import com.tickr.watch.domain.model.LtrpSnapshot
import com.tickr.watch.domain.model.Quote
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Everything the home screen renders, in one immutable snapshot. */
data class HomeUiState(
    val refreshing: Boolean = false,
    val quotes: List<Quote> = emptyList(),
    val instruments: List<Instrument> = emptyList(),
    /** Age of the newest data currently displayed (network or cache). */
    val fetchedAt: Long = 0L,
    /** True when at least one displayed quote came from cache instead of network. */
    val stale: Boolean = false,
    /** Symbol → reason for instruments that could not be fetched at all. */
    val failures: Map<String, String> = emptyMap(),
    /** Message for a total failure (no network and no cache). */
    val error: String? = null,
    /** Configured LTRP grant count, known even while [ltrp] is still null. */
    val grantCount: Int = 0,
    /** Current LTRP valuation; null while loading, when no grant is configured, or on failure. */
    val ltrp: LtrpSnapshot? = null,
    val ltrpLoading: Boolean = false,
) {
    val isEmpty: Boolean get() = instruments.isEmpty()
    val hasData: Boolean get() = quotes.isNotEmpty()
}

/**
 * Home screen logic.
 *
 * Refresh policy: on open, on explicit request (button), and every [AUTO_REFRESH_MS]
 * while the screen is in the foreground. [onForeground]/[onBackground] drive the timer,
 * so nothing runs in the background and battery cost is bounded.
 *
 * Two guards keep fetches sane:
 *  - DataStore re-emits its flow on *any* write to the shared file — including our own
 *    quote-cache writes — so a watchlist refresh must never be triggered by cache traffic
 *    (it would cancel and relaunch itself forever);
 *  - a refresh already in flight for the same instrument set is not started twice.
 */
class HomeViewModel(
    private val config: ConfigRepository,
    private val quotes: QuotesRepository,
    private val ltrpRepo: LtrpRepository,
    private val autoRefreshMs: Long = AUTO_REFRESH_MS,
    private val minRefreshGapMs: Long = MIN_REFRESH_GAP_MS,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private var refreshJob: Job? = null
    private var ltrpJob: Job? = null
    private var autoRefreshJob: Job? = null
    private var instruments: List<Instrument> = emptyList()
    private var grants: List<LtrpGrant> = emptyList()
    /** Instrument set the in-flight refresh was started for (dedupe guard). */
    private var refreshingFor: List<Instrument> = emptyList()
    private var lastRefreshAt = 0L
    /** Only the newest refresh may write the completion state (avoids a stale write
     *  from a cancelled run clearing the flag of the run that replaced it). */
    private var refreshGeneration = 0
    private var ltrpGeneration = 0

    init {
        viewModelScope.launch {
            config.instruments.collect { list ->
                val changed = list != instruments
                instruments = list
                _state.update { it.copy(instruments = list) }
                when {
                    list.isEmpty() -> clearWatchlist()
                    // A real watchlist change always fetches: a new symbol has no data yet.
                    changed -> refreshQuotes()
                }
            }
        }
        viewModelScope.launch {
            config.grants.collect { list ->
                val changed = list != grants
                grants = list
                _state.update { it.copy(grantCount = list.size) }
                when {
                    // Grant edits invalidate the valuation shown so far.
                    list.isEmpty() -> clearLtrp()
                    changed -> {
                        clearLtrp()
                        refreshLtrp()
                    }
                }
            }
        }
    }

    /** Called when the home screen becomes visible: refresh (unless we just did) and
     *  start the periodic refresh timer. */
    fun onForeground() {
        startAutoRefresh()
        if (clock() - lastRefreshAt >= minRefreshGapMs) refresh()
    }

    /** Called when the home screen is no longer visible: stop the periodic timer. */
    fun onBackground() {
        autoRefreshJob?.cancel()
        autoRefreshJob = null
    }

    /** Refreshes quotes and the LTRP valuation together (open, button, timer). */
    fun refresh(force: Boolean = false) {
        refreshQuotes(force)
        refreshLtrp(force)
    }

    /**
     * Fetches every instrument. [force] restarts an in-flight run (manual refresh);
     * otherwise an identical run already in progress is left alone.
     */
    private fun refreshQuotes(force: Boolean = false) {
        val target = instruments
        if (target.isEmpty()) {
            refreshJob?.cancel()
            _state.update { it.copy(refreshing = false) }
            return
        }
        if (!force && refreshJob?.isActive == true && refreshingFor == target) return

        refreshJob?.cancel()
        refreshingFor = target
        lastRefreshAt = clock()
        val generation = ++refreshGeneration

        refreshJob = viewModelScope.launch {
            _state.update { it.copy(refreshing = true, error = null) }
            val result = quotes.refresh(target)
            if (generation != refreshGeneration) return@launch
            _state.update { current ->
                current.copy(
                    refreshing = false,
                    quotes = result.quotes,
                    fetchedAt = result.quotes.maxOfOrNull { it.fetchedAt } ?: current.fetchedAt,
                    stale = result.quotes.any { it.stale },
                    failures = result.failures,
                    error = when {
                        result.quotes.isNotEmpty() -> null
                        result.failures.isNotEmpty() -> "Couldn't reach Yahoo Finance"
                        else -> current.error
                    },
                )
            }
        }
    }

    /** Recomputes the LTRP card from MELI history. Independent of the stock watchlist. */
    private fun refreshLtrp(force: Boolean = false) {
        if (grants.isEmpty()) return
        if (!force && ltrpJob?.isActive == true) return

        ltrpJob?.cancel()
        val target = grants
        val generation = ++ltrpGeneration
        _state.update { it.copy(ltrpLoading = true) }

        ltrpJob = viewModelScope.launch {
            val snapshot = ltrpRepo.snapshot(target, force)
            if (generation != ltrpGeneration) return@launch
            _state.update { current ->
                current.copy(
                    ltrpLoading = false,
                    // Keep the last good valuation when an attempt yields nothing.
                    ltrp = snapshot ?: current.ltrp,
                )
            }
        }
    }

    private fun clearLtrp() {
        ltrpJob?.cancel()
        ltrpGeneration++
        _state.update { it.copy(ltrp = null, ltrpLoading = false) }
    }

    private fun clearWatchlist() {
        refreshJob?.cancel()
        refreshGeneration++
        refreshingFor = emptyList()
        _state.update {
            it.copy(
                refreshing = false,
                quotes = emptyList(),
                instruments = emptyList(),
                failures = emptyMap(),
                error = null,
                stale = false,
            )
        }
    }

    private fun startAutoRefresh() {
        if (autoRefreshJob?.isActive == true) return
        autoRefreshJob = viewModelScope.launch {
            while (true) {
                delay(autoRefreshMs)
                refresh()
            }
        }
    }

    companion object {
        const val AUTO_REFRESH_MS = 5 * 60 * 1000L

        /** Foreground re-entry does not refetch data younger than this. */
        const val MIN_REFRESH_GAP_MS = 15_000L
    }
}
