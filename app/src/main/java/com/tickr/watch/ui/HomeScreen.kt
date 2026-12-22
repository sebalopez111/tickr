package com.tickr.watch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Text
import com.tickr.watch.ui.theme.TickrColors

/**
 * Phase-1 placeholder for the main screen: the LTRP card pinned at the top of the
 * list followed by the instrument cards. Real data lands in later phases; this only
 * validates layout, typography and scrolling on the watch.
 */
@Composable
fun HomeScreen(onSettings: () -> Unit = {}) {
    val listState = rememberTransformingLazyColumnState()
    TransformingLazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().background(TickrColors.background),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item { LtrpCardPlaceholder() }
        item { StockCardPlaceholder("MELI", "MercadoLibre", "2.184,50", "+2,14%", "+45,90", up = true) }
        item { StockCardPlaceholder("AAPL", "Apple Inc.", "227,16", "-0,42%", "-0,96", up = false) }
        item { StockCardPlaceholder("SPY", "SPDR S&P 500", "604,88", "+0,31%", "+1,87", up = true) }
        item {
            Text(
                "Settings",
                color = TickrColors.accent,
                fontSize = 13.sp,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .background(TickrColors.card, RoundedCornerShape(24.dp))
                    .padding(horizontal = 28.dp, vertical = 10.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onSettings,
                    ),
            )
        }
    }
}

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
        Text("12.480,55", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 26.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("18 cuotas", color = TickrColors.neutral, fontSize = 10.sp, maxLines = 1)
            Text("avg60 1.945,20", color = TickrColors.neutral, fontSize = 10.sp, maxLines = 1)
        }
    }
}

@Composable
private fun StockCardPlaceholder(
    symbol: String,
    name: String,
    price: String,
    percent: String,
    delta: String,
    up: Boolean,
) {
    val trend = if (up) TickrColors.gain else TickrColors.loss
    Column(
        Modifier
            .fillMaxWidth()
            .background(TickrColors.card, RoundedCornerShape(24.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(symbol, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
            Text(name, color = TickrColors.neutral, fontSize = 10.sp, maxLines = 1)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            Text(price, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 22.sp, maxLines = 1)
            Column(horizontalAlignment = Alignment.End) {
                Text(percent, color = trend, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                Text(delta, color = trend, fontSize = 10.sp, maxLines = 1)
            }
        }
        // Sparkline placeholder: replaced by the intraday chart in Phase 4.
        Row(
            Modifier
                .fillMaxWidth()
                .height(28.dp)
                .background(Color(0xFF101013), RoundedCornerShape(8.dp)),
        ) {}
    }
}
