package com.tickr.watch.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import com.tickr.watch.data.local.ConfigRepository
import com.tickr.watch.domain.model.LtrpGrant
import com.tickr.watch.ui.components.ActionRow
import com.tickr.watch.ui.components.InfoRow
import com.tickr.watch.ui.components.LabeledField
import com.tickr.watch.ui.components.SettingsScaffold
import com.tickr.watch.ui.theme.TickrColors
import java.time.Year
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Add or edit one LTRP grant. The three numbers are plain fields: a rotary picker would
 * be unusable for a six-figure amount, and the Wear keyboard handles digits fine.
 *
 * @param yearArg null when creating, otherwise the grant year from the route.
 */
@Composable
fun GrantEditScreen(
    yearArg: Int?,
    grants: List<LtrpGrant>,
    viewModel: SettingsViewModel,
    onDone: () -> Unit,
    onBack: () -> Unit,
) {
    val isNew = yearArg == null
    val existing = if (isNew) null else grants.find { it.year == yearArg }

    var yearInput by remember(yearArg, existing) {
        mutableStateOf((existing?.year ?: yearArg ?: Year.now().value).toString())
    }
    var amountInput by remember(yearArg, existing) {
        mutableStateOf(existing?.let { inputNumber(it.amount) }.orEmpty())
    }
    var priceInput by remember(yearArg, existing) {
        mutableStateOf(existing?.let { inputNumber(it.grantPrice) }.orEmpty())
    }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(confirmRemove) {
        if (confirmRemove) {
            delay(4_000)
            confirmRemove = false
        }
    }

    SettingsScaffold(if (isNew) "NEW GRANT" else "EDIT GRANT") {
        item {
            LabeledField(
                label = "GRANT YEAR",
                value = yearInput,
                onValueChange = {
                    yearInput = it.filter(Char::isDigit).take(4)
                    error = null
                },
                hint = "2024",
                keyboardType = KeyboardType.Number,
                maxLength = 4,
            )
        }
        item {
            LabeledField(
                label = "AMOUNT (USD)",
                value = amountInput,
                onValueChange = {
                    amountInput = it
                    error = null
                },
                hint = "120000",
                keyboardType = KeyboardType.Number,
                maxLength = 14,
            )
        }
        item {
            LabeledField(
                label = "MELI PRICE AT GRANT (USD)",
                value = priceInput,
                onValueChange = {
                    priceInput = it
                    error = null
                },
                hint = "1700.50",
                keyboardType = KeyboardType.Decimal,
                maxLength = 12,
            )
        }
        item {
            InfoRow(
                "Years ${ConfigRepository.MIN_YEAR}–${ConfigRepository.MAX_YEAR} · positive amounts",
                titleColor = TickrColors.neutral,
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
                        val year = yearInput.trim().toIntOrNull()
                        val amount = parseUsd(amountInput)
                        val price = parseUsd(priceInput)
                        when {
                            year == null -> error = "Enter a year, e.g. 2024"
                            amount == null -> error = "Enter the grant amount"
                            price == null -> error = "Enter the MELI price"
                            else -> scope.launch {
                                busy = true
                                error = null
                                val result = viewModel.saveGrant(LtrpGrant(year, amount, price))
                                busy = false
                                result.fold(
                                    onSuccess = { onDone() },
                                    onFailure = { e -> error = e.message ?: "Could not save" },
                                )
                            }
                        }
                    }
                },
            )
        }

        existing?.let { grant ->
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
                                val result = viewModel.removeGrant(grant.year)
                                busy = false
                                result.fold(
                                    onSuccess = { onDone() },
                                    onFailure = { e -> error = e.message ?: "Could not remove" },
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
