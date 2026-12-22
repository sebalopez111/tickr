package com.tickr.watch.ui

import androidx.compose.runtime.Composable
import com.tickr.watch.domain.model.LtrpGrant
import com.tickr.watch.ui.components.ActionRow
import com.tickr.watch.ui.components.InfoRow
import com.tickr.watch.ui.components.MenuRow
import com.tickr.watch.ui.components.SettingsScaffold

/** LTRP grants: one row per grant year (tap to edit or remove) plus add/back. */
@Composable
fun GrantsScreen(
    grants: List<LtrpGrant>,
    onAdd: () -> Unit,
    onEdit: (Int) -> Unit,
    onBack: () -> Unit,
) {
    SettingsScaffold("LTRP GRANTS") {
        if (grants.isEmpty()) {
            item { InfoRow("No grants yet", "Add one to value the plan") }
        } else {
            items(grants.size, key = { grants[it].year }) { index ->
                val grant = grants[index]
                MenuRow(
                    title = grant.year.toString(),
                    subtitle = "${amountText(grant.amount)} @ ${amountText(grant.grantPrice)}",
                    onClick = { onEdit(grant.year) },
                )
            }
        }
        item { ActionRow("Add grant", onClick = onAdd) }
        item { ActionRow("Back", onClick = onBack) }
    }
}
