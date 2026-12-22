package com.tickr.watch.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tickr.watch.data.local.ConfigRepository
import com.tickr.watch.domain.model.Instrument
import com.tickr.watch.domain.model.LtrpGrant
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/**
 * Settings screen state: the two config lists plus every mutation.
 *
 * Mutations return [Result] instead of throwing so a screen can show the validation
 * message from [ConfigRepository] inline and stay where the user is.
 */
class SettingsViewModel(
    private val config: ConfigRepository,
) : ViewModel() {

    val instruments: StateFlow<List<Instrument>> = config.instruments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val grants: StateFlow<List<LtrpGrant>> = config.grants
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // -- Instruments --------------------------------------------------------

    suspend fun addInstrument(symbol: String, displayName: String): Result<Unit> =
        runCatching { config.addInstrument(symbol, displayName) }

    suspend fun renameInstrument(symbol: String, displayName: String): Result<Unit> =
        runCatching { config.renameInstrument(symbol, displayName) }

    suspend fun removeInstrument(symbol: String): Result<Unit> =
        runCatching { config.removeInstrument(symbol) }

    /** Moves [symbol] to [newIndex]; the repository clamps out-of-range targets. */
    suspend fun moveInstrument(symbol: String, newIndex: Int): Result<Unit> =
        runCatching { config.moveInstrument(symbol, newIndex) }

    // -- LTRP grants --------------------------------------------------------

    suspend fun saveGrant(grant: LtrpGrant): Result<Unit> =
        runCatching { config.upsertGrant(grant) }

    suspend fun removeGrant(year: Int): Result<Unit> =
        runCatching { config.removeGrant(year) }
}
