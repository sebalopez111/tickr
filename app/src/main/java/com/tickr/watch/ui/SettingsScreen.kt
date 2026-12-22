package com.tickr.watch.ui

import androidx.compose.runtime.Composable
import com.tickr.watch.ui.components.ActionRow
import com.tickr.watch.ui.components.MenuRow
import com.tickr.watch.ui.components.SettingsScaffold

/**
 * Settings root: the two editable sections with their live counts, plus back.
 * Every value shown here comes from [SettingsViewModel], never from a placeholder.
 */
@Composable
fun SettingsScreen(
    instrumentCount: Int,
    grantCount: Int,
    onInstruments: () -> Unit,
    onGrants: () -> Unit,
    onBack: () -> Unit,
) {
    SettingsScaffold("SETTINGS") {
        item {
            MenuRow(
                title = "Instruments",
                subtitle = plural(instrumentCount, "symbol"),
                onClick = onInstruments,
            )
        }
        item {
            MenuRow(
                title = "LTRP",
                subtitle = plural(grantCount, "grant"),
                onClick = onGrants,
            )
        }
        item { ActionRow("Back", onClick = onBack) }
    }
}

private fun plural(count: Int, noun: String): String =
    "$count $noun" + if (count == 1) "" else "s"
