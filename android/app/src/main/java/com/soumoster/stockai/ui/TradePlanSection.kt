package com.soumoster.stockai.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.soumoster.stockai.data.MAX_CAPITAL
import com.soumoster.stockai.data.MAX_PARTICIPATION
import com.soumoster.stockai.data.Position
import com.soumoster.stockai.data.SizeLimit
import com.soumoster.stockai.data.Sizing
import com.soumoster.stockai.data.Stock
import com.soumoster.stockai.data.TradePlan
import com.soumoster.stockai.data.plan
import com.soumoster.stockai.data.positionSize
import kotlin.math.roundToInt

private val MAX_CAPITAL_DIGITS = MAX_CAPITAL.toString().length

/** Where to buy, give up and take profit, and how many shares that allows. */
@Composable
fun TradePlanSection(stock: Stock, livePrice: Double?, sizing: Sizing, onSizing: (Sizing) -> Unit) {
    val plan = stock.plan
    Section("Trade plan")
    if (plan == null) {
        Note(
            if (stock.stop == null) "The stop and target will show after the next nightly rankings."
            else "No usable stop and target for this stock.",
        )
        return
    }
    if (stock.sellFlag) {
        Note("The model flags this stock SELL, so buying it goes against the model.", Loss)
    }
    PlanLevels(stock, plan)
    Tile(
        "₹${decimal(plan.rewardRisk, 2)}",
        "possible reward for each ₹1 risked",
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
    )
    Note(planBasis(plan))
    val broken = brokenPlan(plan, livePrice)
    if (broken != null) Note(broken, Amber)
    else Note("If the stock opens below the stop or above the target, this plan no longer holds.")

    Section("Position size")
    SizingInputs(sizing, onSizing)
    val position = positionSize(sizing, plan.entry, plan.stop, stock.tradedValueCr) ?: return
    if (position.shares > 0) PositionTiles(stock, plan, position)
    sizeNote(stock, plan, sizing, position)?.let { Note(it, Amber) }
    if (position.shares > 0) {
        Note("Before trading costs. If the price gaps below the stop, you can lose more.")
    }
}

@Composable
private fun Note(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color, modifier = Modifier.padding(bottom = 6.dp))
}

/** The buying price between the stop and the target, with all three named underneath. */
@Composable
private fun PlanLevels(stock: Stock, plan: TradePlan) {
    RangeRail(plan.entry, plan.stop, plan.target, Modifier.padding(top = 4.dp), lowColor = Loss, highColor = Gain)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Level("Stop", stock.money(plan.stop), signedPercent(plan.stop / plan.entry - 1, 1), Loss, Alignment.Start, Modifier.weight(1f))
        Level(
            "Buy near", stock.money(plan.entry), "last close",
            MaterialTheme.colorScheme.onSurface, Alignment.CenterHorizontally, Modifier.weight(1f),
        )
        Level("Target", stock.money(plan.target), signedPercent(plan.target / plan.entry - 1, 1), Gain, Alignment.End, Modifier.weight(1f))
    }
}

@Composable
private fun Level(label: String, price: String, detail: String, color: Color, align: Alignment.Horizontal, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = align) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = color)
        Text(price, style = MaterialTheme.typography.titleMedium.tabular)
        Text(detail, style = MaterialTheme.typography.bodySmall.tabular, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Capital and risk per trade, here and in Settings. */
@Composable
internal fun SizingInputs(sizing: Sizing, onSizing: (Sizing) -> Unit) {
    val focus = LocalFocusManager.current
    // Kept apart from the saved amount so the field can be empty while typing.
    var text by rememberSaveable { mutableStateOf(sizing.capital.toString()) }
    val typed = amount(text)
    // Goes back to this if the field is cleared, not to the last digit deleted.
    var before by rememberSaveable { mutableStateOf(sizing.capital) }
    OutlinedTextField(
        value = text,
        onValueChange = { input ->
            text = input.filter { it in '0'..'9' }.take(MAX_CAPITAL_DIGITS)
            onSizing(sizing.copy(capital = amount(text) ?: before))
        },
        label = { Text("Your trading capital") },
        prefix = { Text("₹") },
        supportingText = {
            Text(
                if (typed != null) "${wholeRupees(typed.toDouble())}. Saved on this phone."
                else "Enter an amount. Using ${wholeRupees(sizing.capital.toDouble())} until then.",
            )
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).onFocusChanged {
            if (it.isFocused) before = sizing.capital else if (typed == null) text = sizing.capital.toString()
        },
    )
    LabeledSlider(
        label = "Risk per trade",
        value = "${decimal(sizing.riskPercent, 2)}% · ${wholeRupees(sizing.capital * sizing.riskPercent / 100)}",
        position = sizing.riskPercent.toFloat(),
        range = 0.25f..3f,
        steps = 10,
        onChange = { onSizing(sizing.copy(riskPercent = (it * 4).roundToInt() / 4.0)) },
    )
}

private fun amount(text: String): Long? = text.toLongOrNull()?.takeIf { it > 0 }

@Composable
private fun PositionTiles(stock: Stock, plan: TradePlan, position: Position) {
    Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TileRow(
            { Tile(wholeNumber(position.shares.toDouble()), if (position.shares == 1L) "share" else "shares", it) },
            { Tile(stock.wholeMoney(position.cost), "to buy them", it) },
        )
        TileRow(
            { Tile(stock.wholeMoney(position.loss), "lost at the stop", it, Loss) },
            { Tile(stock.wholeMoney(position.shares * plan.rewardPerShare), "gained at the target", it, Gain) },
        )
    }
}

@Composable
private fun TileRow(first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        first(Modifier.weight(1f).fillMaxHeight())
        second(Modifier.weight(1f).fillMaxHeight())
    }
}

/** Says so when the latest price has already passed the stop or the target. */
internal fun brokenPlan(plan: TradePlan, livePrice: Double?): String? = when {
    livePrice == null -> null
    livePrice <= plan.stop -> "The price is already at or below the stop, so this plan no longer holds."
    livePrice >= plan.target -> "The price has already reached the target, so this plan no longer holds."
    else -> null
}

internal fun planBasis(plan: TradePlan): String {
    val stop = if (plan.stopAtSupport) "just below support" else "1.5 times the usual daily range below the price"
    val target = if (plan.targetAtResistance) "at resistance" else "3 times the usual daily range above the price"
    return "The stop is $stop. The target is $target."
}

/** Why the size is smaller than the chosen risk allows, or why it is zero. Null when neither. */
internal fun sizeNote(stock: Stock, plan: TradePlan, sizing: Sizing, position: Position): String? {
    val none = position.shares == 0L
    return when (position.limit) {
        SizeLimit.RISK -> if (none) {
            "Even one share would risk ${stock.money(plan.riskPerShare)}, more than your limit of " +
                "${wholeRupees(sizing.capital * sizing.riskPercent / 100)}."
        } else {
            null
        }
        SizeLimit.CAPITAL ->
            if (none) "One share costs more than your capital."
            else "Limited by your capital, so you risk less than you chose."
        SizeLimit.LIQUIDITY ->
            if (none) "This stock trades too little to buy even one share safely."
            else "Limited to ${percent(MAX_PARTICIPATION, 0)} of what trades on a typical day. " +
                "A bigger order could move the price and be hard to sell."
    }
}
