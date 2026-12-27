package de.ladesau.ui.phone

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import de.ladesau.domain.model.Power
import de.ladesau.domain.model.Preferences
import de.ladesau.domain.model.StationId
import de.ladesau.domain.rules.NearbyStation
import de.ladesau.presentation.MyTariffsState
import de.ladesau.presentation.NearbyState
import de.ladesau.presentation.Problem
import de.ladesau.presentation.SearchState
import de.ladesau.presentation.Wording
import de.ladesau.ui.phone.PageTrail.Menu

private val POWER_CHOICES = listOf(
    "Alle" to Power(0),
    "ab 50 kW" to Power.kilowatts(50),
    "ab 150 kW" to Power.kilowatts(150),
)

/** @param hasSwitch ob es zur Karte umzuschalten gilt, weil sie nicht daneben steht */
@Composable
internal fun NearbyList(
    search: SearchState,
    preferences: Preferences,
    tariffs: MyTariffsState,
    hasSwitch: Boolean,
    actions: NearbyActions,
    modifier: Modifier,
) {
    val state = search.nearby
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Header(state, preferences, if (hasSwitch) NearbyView.LIST else null, actions) }
        if (search.place != null) item { ElsewhereNote(actions::backToMe) }
        Wording.wayToTariffs(tariffs)?.let { item { TariffsButton(it) { actions.goTo(Menu.TARIFFS) } } }
        state.problem?.let { problem -> item { ProblemCard(problem, actions::askForLocation) } }

        val overview = state.overview
        if (overview == null) {
            if (state.problem == null) item { CircularProgressIndicator(Modifier.padding(32.dp)) }
            return@LazyColumn
        }
        val recommended = overview.recommendation?.station
        recommended?.let { item { StationCard(it, tariffs, label = "Hinfahren: hier ist etwas frei", actions::open) } }
        if (overview.stations.isEmpty()) item { Text(Wording.nothingFound(overview)) }
        items(overview.stations.filter { it != recommended }, key = { it.station.id.value }) { StationCard(it, tariffs, label = null, actions::open) }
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

/** @param view was gerade zu sehen ist, `null`: Liste und Karte zugleich, dann entfällt das Umschalten */
@Composable
internal fun Header(state: NearbyState, preferences: Preferences, view: NearbyView?, actions: NearbyActions) {
    Column {
        // Bei großer Schrift rutschen die Knöpfe unter den Namen, statt ihn mitten im Wort zu trennen.
        FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
            Column {
                Title("Ladesau", MaterialTheme.typography.headlineMedium)
                state.overview?.let {
                    Text(Wording.takenAt(it.takenAt), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = actions::refresh, enabled = !state.isRefreshing) {
                    Text(if (state.isRefreshing) "Lädt …" else "Aktualisieren")
                }
                IconButton(onClick = { actions.goTo(Menu.SETTINGS) }) { Icon(painterResource(R.drawable.ic_settings), contentDescription = Wording.SETTINGS) }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            POWER_CHOICES.forEach { (label, power) ->
                FilterChip(
                    selected = preferences.need.minPower == power,
                    onClick = { actions.changeNeed(preferences.need.copy(minPower = power)) },
                    label = { Text(label) },
                    border = chipBorder(preferences.need.minPower == power),
                )
            }
            FilterChip(
                selected = preferences.operatorFilter.isActive,
                onClick = { actions.goTo(Menu.OPERATOR_FILTER) },
                enabled = state.overview != null,
                label = { Text(Wording.operatorFilter(preferences.operatorFilter)) },
                border = chipBorder(preferences.operatorFilter.isActive, state.overview != null),
            )
        }
        if (view == null) return@Column
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            NearbyView.entries.forEachIndexed { index, choice ->
                SegmentedButton(
                    selected = choice == view,
                    onClick = { if (choice != view) actions.show(choice) },
                    shape = SegmentedButtonDefaults.itemShape(index, NearbyView.entries.size),
                ) { Text(choice.label) }
            }
        }
    }
}

/** Kräftiger als die Vorgabe, deren Rand auf unserem Grund kaum zu sehen ist. */
@Composable
private fun chipBorder(isSelected: Boolean, isEnabled: Boolean = true) =
    FilterChipDefaults.filterChipBorder(isEnabled, isSelected, borderColor = MaterialTheme.colorScheme.outline)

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
