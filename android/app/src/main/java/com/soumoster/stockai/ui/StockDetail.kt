package com.soumoster.stockai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soumoster.stockai.R
import com.soumoster.stockai.data.ChartRange
import com.soumoster.stockai.data.Exclusion
import com.soumoster.stockai.data.Filters
import com.soumoster.stockai.data.PriceHistory
import com.soumoster.stockai.data.Quote
import com.soumoster.stockai.data.Rankings
import com.soumoster.stockai.data.Screen
import com.soumoster.stockai.data.Sizing
import com.soumoster.stockai.data.Stock

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StockDetail(
    stock: Stock,
    quote: Quote?,
    loadHistory: suspend (ChartRange) -> PriceHistory?,
    rankings: Rankings,
    screen: Screen,
    filters: Filters,
    watched: Boolean,
    onToggleWatch: () -> Unit,
    sizing: Sizing,
    onSizing: (Sizing) -> Unit,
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
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp),
        ) {
            Text(stock.name, style = MaterialTheme.typography.titleMedium, color = muted)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stock.money(quote?.price ?: stock.price), style = MaterialTheme.typography.headlineLarge.tabular)
                ChangePill(if (quote != null) quote.change else stock.dayChange)
            }
            Text(
                when {
                    quote == null -> "Close on ${date(rankings.session)}"
                    quote.day > rankings.session ->
                        "Price at ${timestamp(quote.time)}. Everything below the chart uses the ${date(rankings.session)} close."
                    else -> "Price at ${timestamp(quote.time)}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = muted,
            )

            PriceChart(stock, quote, loadHistory)
            if (stock.sellFlag) SellCallout()

            Row(
                Modifier.fillMaxWidth().padding(top = 24.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                if (stock.momentum != null) BigScore(stock.momentum, "Momentum")
                BigScore(stock.buyScore, "Buy Score")
            }
            Text(
                (if (stock.momentum != null) {
                    "Momentum ranks the 12 and 6 month trend against other actively traded stocks, " +
                        "allowing for swings. "
                } else {
                    ""
                }) + "Buy Score is half probability, the rest accuracy, risk and price levels.",
                style = MaterialTheme.typography.bodySmall,
                color = muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )

            Section("Model outlook")
            val median = rankings.medianProbability
            Measure(
                "Chance of a meaningful rise",
                percent(stock.probability),
                (stock.probability ?: 0.0).toFloat(),
                if (stock.sellFlag) Loss else Gain,
                marker = median?.toFloat(),
                note = outlookNote(stock, rankings),
            )
            Measure(
                "Past accuracy",
                percent(stock.accuracy),
                (stock.accuracy ?: 0.0).toFloat(),
                Benchmark,
                marker = stock.baseline?.toFloat(),
                note = "The line marks always guessing one way, ${percent(stock.baseline)}. " +
                    "The model may have trained on this stock, so treat this as optimistic.",
            )

            Section("Your shortlist")
            val exclusions = screen.exclusions(stock)
            Text(
                if (exclusions.isEmpty()) "On it: passes all your filters." else "Not on it.",
                style = MaterialTheme.typography.bodyMedium,
                color = muted,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            shortlistChecks(exclusions, screen.byMomentum, filters).forEach { (passed, text) -> CheckLine(passed, text) }

            Section("Risk")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stock.risk?.let { "${decimal(it)} of 10" } ?: MISSING,
                    style = MaterialTheme.typography.titleLarge.tabular,
                    modifier = Modifier.weight(1f),
                )
                stock.risk?.let {
                    Text(riskLevel(it), style = MaterialTheme.typography.titleMedium, color = riskColor(it))
                }
            }
            RiskMeter(stock.risk, Modifier.fillMaxWidth().height(12.dp).padding(top = 2.dp))

            Section("Price levels")
            PriceLevels(stock)

            TradePlanSection(stock, quote?.price, sizing, onSizing)

            Section("Trading")
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Tile(crore(stock.tradedValueCr), "traded on a typical day", Modifier.weight(1f).fillMaxHeight())
                val tight = stock.priceBand != null && stock.priceBand <= 0.05
                Tile(
                    stock.priceBand?.let { "±${percent(it, 0)}" } ?: "None",
                    if (stock.priceBand == null) "recent circuit lock" else "price band",
                    Modifier.weight(1f).fillMaxHeight(),
                    color = if (tight) Amber else MaterialTheme.colorScheme.onSurface,
                )
            }
            if (stock.priceBand != null && stock.priceBand <= 0.05) {
                Text(
                    "Tight bands often mean the exchange is watching the stock.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Amber,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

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

@Composable
private fun SellCallout() {
    Column(
        Modifier.fillMaxWidth().padding(top = 16.dp)
            .background(Loss.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
            .padding(14.dp)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SellBadge()
            Text("The model expects little from it", style = MaterialTheme.typography.titleSmall)
        }
        Text(
            "Flagged stocks trailed the average actively traded stock by about 1.2% over the next 10 trading " +
                "days, in tests from 2018 to 2026. A reason to avoid or review it, not to short it.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun BigScore(score: Double?, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ScoreRing(score, label, size = 96.sp, numberSize = 30.sp)
        // The ring already says both to a screen reader.
        Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.clearAndSetSemantics {})
    }
}

/** The price between its support and resistance, with both named underneath. */
@Composable
private fun PriceLevels(stock: Stock) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val price = stock.price
    if (price != null && (stock.support != null || stock.resistance != null)) {
        RangeRail(price, stock.support, stock.resistance, Modifier.padding(top = 4.dp))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text("Support", style = MaterialTheme.typography.bodySmall, color = Gain)
            Text(stock.support?.let(stock::money) ?: "None found", style = MaterialTheme.typography.titleMedium.tabular)
            stock.toSupport?.let {
                Text("price is ${percent(it)} above", style = MaterialTheme.typography.bodySmall, color = muted)
            }
        }
        Column(
            Modifier.weight(1f).semantics(mergeDescendants = true) {},
            horizontalAlignment = Alignment.End,
        ) {
            Text("Resistance", style = MaterialTheme.typography.bodySmall, color = Amber)
            Text(stock.resistance?.let(stock::money) ?: "None found", style = MaterialTheme.typography.titleMedium.tabular)
            stock.toResistance?.let {
                Text("${percent(it)} above the price", style = MaterialTheme.typography.bodySmall, color = muted)
            }
        }
    }
}

private fun outlookNote(stock: Stock, rankings: Rankings): String {
    val days = if (stock.horizonDays == 1) "the next trading day" else "the next ${stock.horizonDays} trading days"
    return "Over $days. The line marks the typical stock, ${percent(rankings.medianProbability)}."
}

/** Each of your filters, with whether this stock gets through it. */
internal fun shortlistChecks(
    exclusions: Set<Exclusion>,
    byMomentum: Boolean,
    filters: Filters,
): List<Pair<Boolean, String>> = buildList {
    fun rule(exclusion: Exclusion, text: String) = add((exclusion !in exclusions) to text)
    if (byMomentum) {
        rule(Exclusion.MOMENTUM, "Momentum in the top ${filters.topPercent}%")
    } else {
        rule(Exclusion.PROBABILITY, "Probability in the top ${filters.topPercent}%")
    }
    rule(Exclusion.RISK, "Risk ${decimal(filters.maxRisk)} or lower")
    if (filters.minTurnoverCr > 0) rule(Exclusion.TURNOVER, "Trades ${crore(filters.minTurnoverCr)} or more a day")
    if (filters.skipTightBand) rule(Exclusion.PRICE_BAND, "No tight 2% or 5% price band")
    if (filters.requireEdge) rule(Exclusion.EDGE, "Past accuracy beats the baseline")
}

@Composable
internal fun Section(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 28.dp, bottom = 8.dp),
    )
}
