package com.soumoster.stockai.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.soumoster.stockai.data.Filters
import kotlin.math.roundToInt

private val TurnoverSteps = listOf(0.0, 0.5, 1.0, 2.0, 5.0, 10.0, 25.0, 50.0, 100.0)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilterSheet(filters: Filters, matches: Int, byMomentum: Boolean, onChange: (Filters) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Filters", style = MaterialTheme.typography.titleLarge)
                    Text(
                        if (matches == 1) "1 stock passes" else "$matches stocks pass",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { onChange(Filters()) }, enabled = filters != Filters()) { Text("Reset") }
            }
            LabeledSlider(
                label = if (byMomentum) "Strongest momentum" else "Highest probability",
                value = "Top ${filters.topPercent}%",
                position = filters.topPercent.toFloat(),
                range = 1f..20f,
                steps = 18,
                onChange = { onChange(filters.copy(topPercent = it.roundToInt())) },
            )
            LabeledSlider(
                label = "Maximum risk",
                value = "${decimal(filters.maxRisk)} of 10",
                position = filters.maxRisk.toFloat(),
                range = 3f..10f,
                steps = 13,
                onChange = { onChange(filters.copy(maxRisk = (it * 2).roundToInt() / 2.0)) },
            )
            LabeledSlider(
                label = "Minimum traded per day",
                value = if (filters.minTurnoverCr == 0.0) "Any" else crore(filters.minTurnoverCr),
                position = TurnoverSteps.indexOf(filters.minTurnoverCr).coerceAtLeast(0).toFloat(),
                range = 0f..TurnoverSteps.lastIndex.toFloat(),
                steps = TurnoverSteps.size - 2,
                onChange = { onChange(filters.copy(minTurnoverCr = TurnoverSteps[it.roundToInt()])) },
            )
            LabeledSlider(
                label = "Stocks to show",
                value = "${filters.show}",
                position = filters.show.toFloat(),
                range = 3f..20f,
                steps = 16,
                onChange = { onChange(filters.copy(show = it.roundToInt())) },
            )
            LabeledSwitch(
                label = "Skip 2% and 5% price bands",
                detail = "Tight circuit limits often mean the exchange is watching the stock.",
                checked = filters.skipTightBand,
                onChange = { onChange(filters.copy(skipTightBand = it)) },
            )
            LabeledSwitch(
                label = "Require model edge",
                detail = "Only stocks where past accuracy beat always guessing the same way. Removes many stocks.",
                checked = filters.requireEdge,
                onChange = { onChange(filters.copy(requireEdge = it)) },
            )
        }
    }
}

@Composable
internal fun LabeledSlider(
    label: String,
    value: String,
    position: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Float) -> Unit,
) {
    Column {
        Row {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.titleMedium.tabular)
        }
        Slider(
            value = position,
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
            modifier = Modifier.semantics {
                contentDescription = label
                stateDescription = value
            },
        )
    }
}

@Composable
internal fun LabeledSwitch(label: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}
