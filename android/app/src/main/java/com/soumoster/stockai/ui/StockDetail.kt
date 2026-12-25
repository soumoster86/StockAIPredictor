package com.soumoster.stockai.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.soumoster.stockai.R
import com.soumoster.stockai.data.Exclusion
import com.soumoster.stockai.data.Filters
import com.soumoster.stockai.data.Rankings
import com.soumoster.stockai.data.Screen
import com.soumoster.stockai.data.Stock

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StockDetail(
    stock: Stock,
    rankings: Rankings,
    screen: Screen,
    filters: Filters,
    watched: Boolean,
    onToggleWatch: () -> Unit,
    onBack: () -> Unit,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stock.ticker) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = onToggleWatch) {
                        Icon(
                            painterResource(if (watched) R.drawable.ic_star else R.drawable.ic_star_outline),
                            contentDescription = if (watched) "Remove from watchlist" else "Add to watchlist",
                            tint = if (watched) Amber else muted,
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp),
        ) {
            Text(stock.name, style = MaterialTheme.typography.titleMedium, color = muted)
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stock.money(stock.price), style = MaterialTheme.typography.headlineLarge.tabular)
                Text(
                    signedPercent(stock.dayChange),
                    style = MaterialTheme.typography.titleMedium.tabular,
                    color = changeColor(stock.dayChange),
                    modifier = Modifier.padding(bottom = 5.dp),
                )
            }
            Text(
                rankings.meta.pricesThrough?.let { "Close on ${date(it)}" }
                    ?: "Last close in the rankings from ${timestamp(rankings.meta.generatedAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = muted,
            )

            if (stock.sellFlag) {
                Text(
                    "SELL flag",
                    style = MaterialTheme.typography.titleMedium,
                    color = Loss,
                    modifier = Modifier.padding(top = 20.dp),
                )
                Text(
                    "The model's 10-day chance of a meaningful rise is low. In tests from 2018 to 2026, " +
                        "stocks flagged like this trailed the average actively traded stock by about 1.2% over " +
                        "the next 10 trading days. A reason to avoid or review it, not to short it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = muted,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            if (stock.momentum != null) {
                Section("Price trend")
                Fact(
                    "Momentum",
                    "${decimal(stock.momentum, 0)} of 100",
                    "How its 12 and 6 month trend ranks among stocks trading at least ₹1 crore a day, " +
                        "allowing for how much it swings. The latest month is left out.",
                )
            }

            Section("Model outlook")
            Fact(
                "Chance of a meaningful rise",
                percent(stock.probability),
                outlookNote(stock, rankings),
            )
            Fact("Buy Score", "${decimal(stock.buyScore, 0)} of 100", "Half probability, the rest accuracy, risk and price levels.")
            Fact(
                "Past accuracy",
                percent(stock.accuracy),
                "Always guessing the more common outcome scored ${percent(stock.baseline)}. " +
                    "The model may have trained on this stock, so treat this as optimistic.",
            )

            Section("Shortlist")
            Text(
                shortlistNote(screen.exclusions(stock), stock, filters),
                style = MaterialTheme.typography.bodyLarge,
            )

            Section("Risk and price levels")
            Fact("Risk", stock.risk?.let { "${decimal(it)} of 10 (${riskLevel(it)})" } ?: MISSING)
            Fact("Reward for each ₹1 risked", stock.rewardRisk?.let { "₹${decimal(it, 2)}" } ?: MISSING)
            Fact("Support", stock.support?.let(stock::money) ?: "None found", stock.toSupport?.let { "Price is ${percent(it)} above it" })
            Fact("Resistance", stock.resistance?.let(stock::money) ?: "None found", stock.toResistance?.let { "${percent(it)} above the price" })

            Section("Trading")
            Fact("Typical value traded per day", crore(stock.tradedValueCr))
            Fact(
                "Price band",
                stock.priceBand?.let { "±${percent(it, 0)}" } ?: "No recent circuit lock",
                stock.priceBand?.takeIf { it <= 0.05 }?.let { "Tight bands often mean the exchange is watching the stock." },
            )

            val uriHandler = LocalUriHandler.current
            OutlinedButton(
                onClick = {
                    // No browser installed: nothing useful to do.
                    runCatching { uriHandler.openUri("https://finance.yahoo.com/quote/${android.net.Uri.encode(stock.symbol)}") }
                },
                modifier = Modifier.padding(top = 24.dp).fillMaxWidth(),
            ) { Text("Open on Yahoo Finance") }
            Text(
                "For education and research only. Not investment advice.",
                style = MaterialTheme.typography.bodySmall,
                color = muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
        }
    }
}

private fun outlookNote(stock: Stock, rankings: Rankings): String {
    val days = if (stock.horizonDays == 1) "the next trading day" else "the next ${stock.horizonDays} trading days"
    val rank = rankings.shareBelow(stock)?.let { " Higher than ${(it * 100).toInt()}% of scored stocks;" }.orEmpty()
    return "Over $days.$rank the typical stock is at ${percent(rankings.medianProbability)}."
}

private fun shortlistNote(exclusions: Set<Exclusion>, stock: Stock, filters: Filters): String {
    if (exclusions.isEmpty()) return "Passes all your filters."
    return "Not shortlisted: " + exclusions.joinToString("; ") {
        when (it) {
            Exclusion.MOMENTUM -> "its momentum is outside the top ${filters.topPercent}%"
            Exclusion.PROBABILITY -> "its probability is outside the top ${filters.topPercent}%"
            Exclusion.RISK -> "its risk is above ${decimal(filters.maxRisk)}"
            Exclusion.TURNOVER -> "it trades under ${crore(filters.minTurnoverCr)} a day"
            Exclusion.PRICE_BAND -> "it has a tight ${percent(stock.priceBand, 0)} price band"
            Exclusion.EDGE -> "past accuracy didn't beat the baseline"
        }
    } + "."
}

@Composable
internal fun Section(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 28.dp, bottom = 4.dp),
    )
}

@Composable
internal fun Fact(label: String, value: String, note: String? = null) {
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.titleMedium.tabular, textAlign = TextAlign.End)
        }
        if (note != null) {
            Text(
                note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        HorizontalDivider(Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
    }
}
