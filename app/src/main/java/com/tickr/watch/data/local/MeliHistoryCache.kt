package com.tickr.watch.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.tickr.watch.data.remote.yahooJson
import com.tickr.watch.domain.model.DailyClose
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable

/** Persisted MELI history plus when it was fetched (used for staleness and freshness). */
@Serializable
data class CachedHistory(val closes: List<DailyClose>, val fetchedAt: Long)

/**
 * Local copy of the ~6 months of MELI daily closes that the LTRP valuation needs.
 *
 * The average only moves once per trading day, so the cache doubles as a freshness
 * gate: repeated refreshes reuse it instead of re-downloading the same series.
 */
class MeliHistoryCache(
    private val dataStore: DataStore<Preferences>,
) {
    private val key = stringPreferencesKey("meli_history_json")

    suspend fun read(): CachedHistory? = runCatching {
        dataStore.data.first()[key]?.let { yahooJson.decodeFromString<CachedHistory>(it) }
    }.getOrNull()

    suspend fun write(history: CachedHistory) {
        dataStore.edit { it[key] = yahooJson.encodeToString(history) }
    }

    suspend fun clear() {
        dataStore.edit { it.remove(key) }
    }
}
