package com.tickr.watch

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.tickr.watch.data.LtrpRepository
import com.tickr.watch.data.QuotesRepository
import com.tickr.watch.data.local.ConfigRepository
import com.tickr.watch.data.local.MeliHistoryCache
import com.tickr.watch.data.local.QuotesCache
import com.tickr.watch.data.remote.createYahooApi

private val Context.tickrDataStore: DataStore<Preferences> by preferencesDataStore(name = "tickr")

/**
 * Tiny manual dependency container: one DataStore shared by config and quote cache,
 * one Yahoo client, repositories wired on top. No DI framework — the graph is small.
 */
class AppGraph(context: Context) {
    private val dataStore: DataStore<Preferences> = context.applicationContext.tickrDataStore

    /** Single Yahoo client, shared by quotes and LTRP history (one connection pool). */
    private val api by lazy { createYahooApi() }

    val config: ConfigRepository by lazy { ConfigRepository(dataStore) }

    val quotes: QuotesRepository by lazy {
        QuotesRepository(api = api, cache = QuotesCache(dataStore))
    }

    val ltrp: LtrpRepository by lazy {
        LtrpRepository(api = api, cache = MeliHistoryCache(dataStore))
    }
}

class TickrApplication : android.app.Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
        DebugSeed.seedOnce(this, graph)
    }
}
