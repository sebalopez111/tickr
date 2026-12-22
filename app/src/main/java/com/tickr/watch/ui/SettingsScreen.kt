package com.tickr.watch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Text
import com.tickr.watch.ui.theme.TickrColors

/** Phase-1 placeholder for settings: symbol list and LTRP grants land in Phase 6. */
@Composable
fun SettingsScreen(onBack: () -> Unit = {}) {
    val listState = rememberTransformingLazyColumnState()
    TransformingLazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().background(TickrColors.background),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item { Text("SETTINGS", color = TickrColors.accent, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
        item { SettingsRow("Instruments", "3 symbols") }
        item { SettingsRow("LTRP", "2 grants") }
        item {
            Text(
                "Back",
                color = TickrColors.accent,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(TickrColors.card, RoundedCornerShape(24.dp))
                    .padding(horizontal = 28.dp, vertical = 12.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onBack,
                    ),
            )
        }
    }
}

@Composable
private fun SettingsRow(label: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(TickrColors.card, RoundedCornerShape(24.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Text(value, color = TickrColors.neutral, fontSize = 11.sp)
    }
}
