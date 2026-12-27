package de.ladesau.ui.phone

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.ladesau.domain.model.ChargingNeed
import de.ladesau.domain.model.Power
import de.ladesau.domain.model.StationId
import de.ladesau.domain.rules.NearbyStation
import de.ladesau.presentation.MyTariffsState
import de.ladesau.presentation.NearbyState
import de.ladesau.presentation.Problem
import de.ladesau.presentation.Wording

private val POWER_CHOICES = listOf(
    "Alle" to Power(0),
    "ab 50 kW" to Power.kilowatts(50),
    "ab 150 kW" to Power.kilowatts(150),
)

@Composable
internal fun NearbyList(
    state: NearbyState,
    isElsewhere: Boolean,
    onBackToMe: () -> Unit,
    tariffs: MyTariffsState,
    onOpen: (StationId) -> Unit,
    onNeed: (ChargingNeed) -> Unit,
    onRefresh: () -> Unit,
    onAskForLocation: () -> Unit,
    onView: (NearbyView) -> Unit,
    onTariffs: () -> Unit,
    onOperators: () -> Unit,
    onSettings: () -> Unit,
) {
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { insets ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(insets),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Header(state, NearbyView.LIST, onView, onNeed, onOperators, onRefresh, onSettings) }
            if (isElsewhere) item { ElsewhereNote(onBackToMe) }
            Wording.wayToTariffs(tariffs)?.let { item { TariffsButton(it, onTariffs) } }
            state.problem?.let { problem -> item { ProblemCard(problem, onAskForLocation) } }

            val overview = state.overview
            if (overview == null) {
                if (state.problem == null) item { CircularProgressIndicator(Modifier.padding(32.dp)) }
                return@LazyColumn
            }
            val recommended = overview.recommendation?.station
            recommended?.let { item { StationCard(it, tariffs, label = "Hinfahren: hier ist etwas frei", onOpen) } }
            if (overview.stations.isEmpty()) item { Text(Wording.nothingFound(overview)) }
            items(overview.stations.filter { it != recommended }, key = { it.station.id.value }) { StationCard(it, tariffs, label = null, onOpen) }
        }
    }
}

/** Ohne diesen Hinweis sähe die Liste aus, als ginge es um deine Umgebung. */
@Composable
private fun ElsewhereNote(onBackToMe: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(Wording.SEARCHED_ELSEWHERE, Modifier.weight(1f))
        FilledTonalButton(onClick = onBackToMe) { Text(Wording.AROUND_ME) }
    }
}

/** Der Weg zur Tarifauswahl: bewusst nur eine Textzeile, denn ohne Preise ist die App vollständig nutzbar. */
@Composable
internal fun TariffsButton(label: String, onTariffs: () -> Unit) {
    TextButton(onClick = onTariffs, contentPadding = PaddingValues(0.dp)) { Text(label) }
}

/** Zwei Ansichten derselben Auswahl. */
internal enum class NearbyView(val label: String) { LIST("Liste"), MAP("Karte") }

@Composable
internal fun Header(
    state: NearbyState,
    view: NearbyView,
    onView: (NearbyView) -> Unit,
    onNeed: (ChargingNeed) -> Unit,
    onOperators: () -> Unit,
    onRefresh: () -> Unit,
    onSettings: () -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Ladesau", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                state.overview?.let {
                    Text(Wording.takenAt(it.takenAt), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            TextButton(onClick = onRefresh, enabled = !state.isRefreshing) {
                Text(if (state.isRefreshing) "Lädt …" else "Aktualisieren")
            }
            IconButton(onClick = onSettings) { Icon(painterResource(R.drawable.ic_settings), contentDescription = Wording.SETTINGS) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            POWER_CHOICES.forEach { (label, power) ->
                FilterChip(
                    selected = state.need.minPower == power,
                    onClick = { onNeed(state.need.copy(minPower = power)) },
                    label = { Text(label) },
                )
            }
            FilterChip(
                selected = state.operatorFilter.isActive,
                onClick = onOperators,
                enabled = state.overview != null,
                label = { Text(Wording.operatorFilter(state.operatorFilter)) },
            )
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            NearbyView.entries.forEachIndexed { index, choice ->
                SegmentedButton(
                    selected = choice == view,
                    onClick = { if (choice != view) onView(choice) },
                    shape = SegmentedButtonDefaults.itemShape(index, NearbyView.entries.size),
                ) { Text(choice.label) }
            }
        }
    }
}

@Composable
internal fun ProblemCard(problem: Problem, onAskForLocation: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(Wording.problem(problem))
            if (problem == Problem.LOCATION_PERMISSION_MISSING) {
                Button(onClick = onAskForLocation) { Text("Standort freigeben") }
            }
        }
    }
}

@Composable
private fun StationCard(nearby: NearbyStation, tariffs: MyTariffsState, label: String?, onOpen: (StationId) -> Unit) {
    val colors = MaterialTheme.colorScheme
    // Blasser heißt: ohne weiße Fläche und in der gedämpften Textfarbe, die auch auf dem Hintergrund gut lesbar bleibt.
    val isKnown = nearby.availability.isKnown
    Card(
        onClick = { onOpen(nearby.station.id) },
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = when {
                label != null -> colors.primaryContainer
                isKnown -> colors.surface
                else -> colors.background
            },
            contentColor = if (isKnown) colors.onSurface else colors.onSurfaceVariant,
        ),
        border = if (isKnown) null else BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            label?.let { Text(it, color = colors.primary, fontWeight = FontWeight.Bold) }
            Text(Wording.title(nearby.station), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    Wording.availability(nearby.availability),
                    fontWeight = FontWeight.SemiBold,
                    color = when {
                        nearby.availability.free > 0 -> freeColor()
                        nearby.availability.occupied > 0 -> occupiedColor()
                        else -> colors.onSurfaceVariant
                    },
                )
                Text("${Wording.distance(nearby.distance)} · ${Wording.power(nearby.maxPower)}", color = colors.onSurfaceVariant)
            }
            Wording.longestOccupied(nearby)?.let { Text(it, color = colors.onSurfaceVariant) }
            tariffs.priceAt(nearby)?.let { Text(Wording.price(it)) }
        }
    }
}
