package com.tickr.watch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.Text
import com.tickr.watch.domain.model.Quote
import com.tickr.watch.ui.components.Sparkline
import com.tickr.watch.ui.theme.TickrColors

@Composable
fun HomeScreen(
    state: HomeUiState,
    onRefresh: () -> Unit,
    onSettings: () -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    TransformingLazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().background(TickrColors.background),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item { HomeHeader(state) }

        when {
            // First load: nothing to show yet and a fetch is running.
            !state.hasData && state.refreshing -> item { LoadingCard() }

            state.isEmpty -> item { EmptyCard(onSettings) }

            else -> {
                item { LtrpCardPlaceholder() }
                items(state.quotes.size, key = { state.quotes[it].symbol }) { index ->
                    InstrumentCard(state.quotes[index])
                }
                state.error?.let { message ->
                    item { StatusCard(message, TickrColors.loss) }
                }
                if (state.failures.isNotEmpty()) {
                    item {
                        StatusCard(
                            "No data: ${state.failures.keys.joinToString()}",
                            TickrColors.neutral,
                        )
                    }
                }
                item {
                    ActionRow(
                        label = when {
                            state.refreshing -> "Refreshing…"
                            state.stale -> "Cached · ${timeText(state.fetchedAt)} — Retry"
                            else -> "Refresh · ${timeText(state.fetchedAt)}"
                        },
                        enabled = !state.refreshing,
                        onClick = onRefresh,
                    )
                }
            }
        }

        if (!state.isEmpty) {
            item { ActionRow("Settings", enabled = true, onClick = onSettings) }
        }
    }
}

@Composable
private fun HomeHeader(state: HomeUiState) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("TICKR", color = TickrColors.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        if (state.refreshing) {
            CircularProgressIndicator(Modifier.size(14.dp))
        } else if (state.stale) {
            Text("STALE", color = TickrColors.ltrp, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun LoadingCard() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 36.dp),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(Modifier.size(28.dp))
    }
}

@Composable
private fun EmptyCard(onSettings: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(TickrColors.card, RoundedCornerShape(24.dp))
            .padding(horizontal = 16.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("No instruments yet", color = Color.White, fontSize = 13.sp, textAlign = TextAlign.Center)
        Text("Add symbols in Settings", color = TickrColors.neutral, fontSize = 11.sp, textAlign = TextAlign.Center)
        ActionRow("Open Settings", enabled = true, onClick = onSettings)
    }
}

@Composable
private fun StatusCard(message: String, color: Color) {
    Text(
        message,
        color = color,
        fontSize = 11.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .background(TickrColors.card, RoundedCornerShape(24.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

@Composable
private fun ActionRow(label: String, enabled: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (enabled) TickrColors.accent else TickrColors.neutral,
        fontSize = 12.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .background(TickrColors.card, RoundedCornerShape(24.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 11.dp),
    )
}

/**
 * Phase-5 placeholder: the real LTRP value comes from [com.tickr.watch.domain.ltrp].
 * Keeps the visual slot stable so the list does not jump when it lands.
 */
@Composable
private fun LtrpCardPlaceholder() {
    Column(
        Modifier
            .fillMaxWidth()
            .background(TickrColors.card, RoundedCornerShape(24.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("LTRP", color = TickrColors.ltrp, fontWeight = FontWeight.Bold, fontSize = 11.sp)
        Text("—", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 26.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Awaiting config", color = TickrColors.neutral, fontSize = 10.sp, maxLines = 1)
            Text("avg60 —", color = TickrColors.neutral, fontSize = 10.sp, maxLines = 1)
        }
    }
}

@Composable
private fun InstrumentCard(quote: Quote) {
    val trend = TickrColors.trend(quote.change ?: 0.0)
    Column(
        Modifier
            .fillMaxWidth()
            .background(TickrColors.card, RoundedCornerShape(24.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(quote.symbol, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
            Text(
                quote.name,
                color = TickrColors.neutral,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                priceText(quote.price),
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 21.sp,
                maxLines = 1,
            )
            Column(horizontalAlignment = Alignment.End) {
                quote.changePercent?.let {
                    Text(percentText(it), color = trend, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                }
                quote.change?.let {
                    Text(deltaText(it), color = trend, fontSize = 10.sp, maxLines = 1)
                }
            }
        }
        Sparkline(
            points = quote.points,
            positive = (quote.change ?: 0.0) >= 0.0,
            referencePrice = quote.previousClose,
        )
        if (quote.stale) {
            Text(
                "cached · ${timeText(quote.fetchedAt)}",
                color = TickrColors.ltrp,
                fontSize = 9.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
