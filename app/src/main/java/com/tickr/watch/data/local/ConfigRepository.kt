package com.tickr.watch.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.tickr.watch.data.remote.yahooJson
import com.tickr.watch.domain.model.Instrument
import com.tickr.watch.domain.model.LtrpGrant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString

/** Preference keys, internal so tests can corrupt/inspect them directly. */
internal object ConfigKeys {
    val instruments = stringPreferencesKey("instruments_json")
    val grants = stringPreferencesKey("ltrp_grants_json")
}

/** Both halves of the local configuration, in one immutable read. */
data class ConfigSnapshot(
    val instruments: List<Instrument>,
    val grants: List<LtrpGrant>,
)

/**
 * All user configuration lives on the watch: the instrument watchlist (with the display
 * name the user chose) and the annual LTRP grants. There is no backend.
 *
 * Reads are exposed as [Flow] so screens recompose on change; writes validate first and
 * reject invalid data with [IllegalArgumentException] instead of persisting it.
 */
class ConfigRepository(
    private val dataStore: DataStore<Preferences>,
) {
    val instruments: Flow<List<Instrument>> = dataStore.data.map { prefs ->
        prefs[ConfigKeys.instruments]?.let { runCatching { decode<List<Instrument>>(it) }.getOrNull() }.orEmpty()
    }

    val grants: Flow<List<LtrpGrant>> = dataStore.data.map { prefs ->
        prefs[ConfigKeys.grants]?.let { runCatching { decode<List<LtrpGrant>>(it) }.getOrNull() }.orEmpty()
    }

    /** One-shot read of both lists (used by view models on refresh). */
    suspend fun snapshot(): ConfigSnapshot = ConfigSnapshot(
        instruments = instruments.first(),
        grants = grants.first(),
    )

    // -- Instruments ---------------------------------------------------------

    /** Adds a new symbol. Symbols are normalized to trimmed uppercase; duplicates throw. */
    suspend fun addInstrument(symbol: String, displayName: String) {
        val normalized = normalizeSymbol(symbol)
        val name = displayName.trim()
        require(name.isNotEmpty()) { "Display name must not be blank" }
        val current = instruments.first()
        require(current.none { it.symbol == normalized }) { "$normalized is already in the watchlist" }
        writeInstruments(current + Instrument(normalized, name))
    }

    suspend fun removeInstrument(symbol: String) {
        val normalized = normalizeSymbol(symbol)
        writeInstruments(instruments.first().filterNot { it.symbol == normalized })
    }

    suspend fun renameInstrument(symbol: String, displayName: String) {
        val normalized = normalizeSymbol(symbol)
        val name = displayName.trim()
        require(name.isNotEmpty()) { "Display name must not be blank" }
        val current = instruments.first()
        require(current.any { it.symbol == normalized }) { "$normalized is not in the watchlist" }
        writeInstruments(current.map {
            if (it.symbol == normalized) it.copy(displayName = name) else it
        })
    }

    /** Moves [symbol] to [newIndex] (clamped) to reorder the cards on the home screen. */
    suspend fun moveInstrument(symbol: String, newIndex: Int) {
        val normalized = normalizeSymbol(symbol)
        val current = instruments.first().toMutableList()
        val from = current.indexOfFirst { it.symbol == normalized }
        if (from < 0) return
        val item = current.removeAt(from)
        current.add(newIndex.coerceIn(0, current.size), item)
        writeInstruments(current)
    }

    // -- LTRP grants ---------------------------------------------------------

    /** Inserts or replaces the grant of [grant.year]. */
    suspend fun upsertGrant(grant: LtrpGrant) {
        validate(grant)
        val current = grants.first()
        val updated = current.filterNot { it.year == grant.year } + grant
        writeGrants(updated.sortedBy { it.year })
    }

    suspend fun removeGrant(year: Int) {
        writeGrants(grants.first().filterNot { it.year == year })
    }

    // -- internals -----------------------------------------------------------

    private suspend fun writeInstruments(value: List<Instrument>) {
        dataStore.edit { it[ConfigKeys.instruments] = encode(value) }
    }

    private suspend fun writeGrants(value: List<LtrpGrant>) {
        dataStore.edit { it[ConfigKeys.grants] = encode(value) }
    }

    private fun validate(grant: LtrpGrant) {
        require(grant.year in MIN_YEAR..MAX_YEAR) { "Grant year must be between $MIN_YEAR and $MAX_YEAR" }
        require(grant.amount.isFinite() && grant.amount > 0) { "Grant amount must be positive" }
        require(grant.grantPrice.isFinite() && grant.grantPrice > 0) { "Grant price must be positive" }
    }

    private fun normalizeSymbol(symbol: String): String {
        val normalized = symbol.trim().uppercase()
        require(normalized.isNotEmpty()) { "Symbol must not be blank" }
        return normalized
    }

    private inline fun <reified T> decode(raw: String): T = yahooJson.decodeFromString(raw)

    private inline fun <reified T> encode(value: T): String = yahooJson.encodeToString(value)

    companion object {
        const val MIN_YEAR = 1990
        const val MAX_YEAR = 2100
    }
}
