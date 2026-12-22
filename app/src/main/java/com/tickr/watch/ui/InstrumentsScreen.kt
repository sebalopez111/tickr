package com.tickr.watch.ui

import androidx.compose.runtime.Composable
import com.tickr.watch.domain.model.Instrument
import com.tickr.watch.ui.components.ActionRow
import com.tickr.watch.ui.components.InfoRow
import com.tickr.watch.ui.components.MenuRow
import com.tickr.watch.ui.components.SettingsScaffold

/** Watchlist: one row per symbol (tap to rename, reorder or remove) plus add/back. */
@Composable
fun InstrumentsScreen(
    instruments: List<Instrument>,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
    onBack: () -> Unit,
) {
    SettingsScaffold("INSTRUMENTS") {
        if (instruments.isEmpty()) {
            item { InfoRow("No symbols yet", "Add one to start tracking") }
        } else {
            items(instruments.size, key = { instruments[it].symbol }) { index ->
                val instrument = instruments[index]
                MenuRow(
                    title = instrument.symbol,
                    subtitle = instrument.displayName,
                    onClick = { onEdit(instrument.symbol) },
                )
            }
        }
        item { ActionRow("Add symbol", onClick = onAdd) }
        item { ActionRow("Back", onClick = onBack) }
    }
}
