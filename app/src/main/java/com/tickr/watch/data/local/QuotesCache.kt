package com.tickr.watch.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.tickr.watch.data.remote.yahooJson
import com.tickr.watch.domain.model.Quote
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString

/**
 * Local persistence of the last successfully fetched quotes, so the watch can show
 * something useful immediately on open and whenever the network is down.
 */
class QuotesCache(
    private val dataStore: DataStore<Preferences>,
) {
    private val key = stringPreferencesKey("quotes_json")

    suspend fun read(): List<Quote> = runCatching {
        dataStore.data.first()[key]?.let { yahooJson.decodeFromString<List<Quote>>(it) }
    }.getOrNull().orEmpty()

    suspend fun write(quotes: List<Quote>) {
        dataStore.edit { it[key] = yahooJson.encodeToString(quotes) }
    }

    /** Merges freshly fetched quotes into the cache, keyed by symbol. */
    suspend fun merge(fresh: List<Quote>) {
        val existing = read().filterNot { cached -> fresh.any { it.symbol == cached.symbol } }
        write(existing + fresh)
    }

    suspend fun clear() {
        dataStore.edit { it.remove(key) }
    }
}
