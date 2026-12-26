package de.ladesau.ui.phone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.ladesau.domain.model.ChargingNeed
import de.ladesau.domain.model.Power
import de.ladesau.domain.model.StationId
import de.ladesau.domain.rules.NearbyStation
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
    onOpen: (StationId) -> Unit,
    onNeed: (ChargingNeed) -> Unit,
    onRefresh: () -> Unit,
    onAskForLocation: () -> Unit,
    onView: (NearbyView) -> Unit,
) {
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { insets ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(insets),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Header(state, NearbyView.LIST, onView, onNeed, onRefresh) }
            state.problem?.let { problem -> item { ProblemCard(problem, onAskForLocation) } }

            val overview = state.overview
            if (overview == null) {
                if (state.problem == null) item { CircularProgressIndicator(Modifier.padding(32.dp)) }
                return@LazyColumn
            }
            val recommended = overview.recommendation?.station
            recommended?.let { item { StationCard(it, label = "Hinfahren: hier ist etwas frei", onOpen) } }
            if (overview.stations.isEmpty()) item { Text(Wording.nothingFound(overview)) }
            items(overview.stations.filter { it != recommended }, key = { it.station.id.value }) { StationCard(it, label = null, onOpen) }
        }
    }
}

/** Zwei Ansichten derselben Auswahl. */
internal enum class NearbyView(val label: String) { LIST("Liste"), MAP("Karte") }

@Composable
internal fun Header(state: NearbyState, view: NearbyView, onView: (NearbyView) -> Unit, onNeed: (ChargingNeed) -> Unit, onRefresh: () -> Unit) {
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
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            POWER_CHOICES.forEach { (label, power) ->
                FilterChip(
                    selected = state.need.minPower == power,
                    onClick = { onNeed(state.need.copy(minPower = power)) },
                    label = { Text(label) },
                )
            }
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
private fun StationCard(nearby: NearbyStation, label: String?, onOpen: (StationId) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(
        onClick = { onOpen(nearby.station.id) },
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (label != null) colors.primaryContainer else colors.surface,
        ),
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
            if (nearby.availability.free == 0) {
                Wording.longestOccupied(nearby.points)?.let { Text(it, color = colors.onSurfaceVariant) }
            }
        }
    }
}
