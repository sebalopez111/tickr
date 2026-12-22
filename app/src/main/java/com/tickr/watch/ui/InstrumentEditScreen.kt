package com.tickr.watch.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.tickr.watch.domain.model.Instrument
import com.tickr.watch.ui.components.ActionRow
import com.tickr.watch.ui.components.InfoRow
import com.tickr.watch.ui.components.LabeledField
import com.tickr.watch.ui.components.SettingsScaffold
import com.tickr.watch.ui.theme.TickrColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Add or edit one instrument. New: symbol + display name. Existing: the symbol is fixed
 * (the repository has no way to re-key a card), so the row offers rename, reorder and a
 * two-tap remove.
 *
 * @param symbolArg null when creating, otherwise the symbol from the route.
 */
@Composable
fun InstrumentEditScreen(
    symbolArg: String?,
    instruments: List<Instrument>,
    viewModel: SettingsViewModel,
    onDone: () -> Unit,
    onBack: () -> Unit,
) {
    val isNew = symbolArg == null
    val existing = if (isNew) {
        null
    } else {
        instruments.find { it.symbol.equals(symbolArg, ignoreCase = true) }
    }

    var symbol by remember(symbolArg) { mutableStateOf(symbolArg.orEmpty()) }
    var name by remember(symbolArg, existing) { mutableStateOf(existing?.displayName.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // The remove row arms itself, then disarms after a beat so a stray tap cannot delete.
    LaunchedEffect(confirmRemove) {
        if (confirmRemove) {
            delay(4_000)
            confirmRemove = false
        }
    }

    SettingsScaffold(if (isNew) "NEW SYMBOL" else "EDIT SYMBOL") {
        item {
            LabeledField(
                label = "SYMBOL",
                value = symbol,
                onValueChange = {
                    symbol = it.uppercase()
                    error = null
                },
                hint = "AAPL",
                capitalization = KeyboardCapitalization.Characters,
                maxLength = 12,
                readOnly = !isNew,
            )
        }
        item {
            LabeledField(
                label = "DISPLAY NAME",
                value = name,
                onValueChange = {
                    name = it
                    error = null
                },
                hint = "Apple",
                maxLength = 40,
            )
        }

        error?.let { message ->
            item { InfoRow(message, titleColor = TickrColors.loss) }
        }

        item {
            ActionRow(
                label = if (busy) "Saving…" else "Save",
                enabled = !busy,
                onClick = {
                    if (!busy) {
                        scope.launch {
                            busy = true
                            error = null
                            val target = existing?.symbol ?: symbolArg
                            val result = if (target == null) {
                                viewModel.addInstrument(symbol, name)
                            } else {
                                viewModel.renameInstrument(target, name)
                            }
                            busy = false
                            result.fold(
                                onSuccess = { onDone() },
                                onFailure = { error = it.message ?: "Could not save" },
                            )
                        }
                    }
                },
            )
        }

        existing?.let { instrument ->
            val index = instruments.indexOfFirst { it.symbol == instrument.symbol }
            item {
                ActionRow(
                    label = "Move up",
                    enabled = !busy && index > 0,
                    onClick = { scope.launch { viewModel.moveInstrument(instrument.symbol, index - 1) } },
                )
            }
            item {
                ActionRow(
                    label = "Move down",
                    enabled = !busy && index in 0 until instruments.lastIndex,
                    onClick = { scope.launch { viewModel.moveInstrument(instrument.symbol, index + 1) } },
                )
            }
            item {
                ActionRow(
                    label = if (confirmRemove) "Tap again to remove" else "Remove",
                    enabled = !busy,
                    color = TickrColors.loss,
                    onClick = {
                        if (!confirmRemove) {
                            confirmRemove = true
                        } else {
                            scope.launch {
                                busy = true
                                val result = viewModel.removeInstrument(instrument.symbol)
                                busy = false
                                result.fold(
                                    onSuccess = { onDone() },
                                    onFailure = { error = it.message ?: "Could not remove" },
                                )
                            }
                        }
                    },
                )
            }
        }

        item { ActionRow("Back", onClick = onBack) }
    }
}
