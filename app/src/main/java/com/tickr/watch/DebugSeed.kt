package com.tickr.watch

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Development-only watchlist seed so the UI can be exercised before the Settings CRUD
 * (Phase 6) exists. Runs at most once per install and only in debug builds; release
 * builds always start with an empty watchlist.
 */
object DebugSeed {
    private const val PREFS = "debug_seed"
    private const val KEY = "seeded"

    fun seedOnce(context: Context, graph: AppGraph) {
        if (!BuildConfig.DEBUG) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY, false)) return
        prefs.edit().putBoolean(KEY, true).apply()

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching {
                graph.config.addInstrument("MELI", "MercadoLibre")
                graph.config.addInstrument("AAPL", "Apple")
                graph.config.addInstrument("SPY", "S&P 500")
            }
        }
    }
}
