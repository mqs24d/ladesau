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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.ladesau.domain.model.OperatorFilter
import de.ladesau.domain.model.PreferredOperators
import de.ladesau.domain.rules.OperatorInReach
import de.ladesau.presentation.NearbyState
import de.ladesau.presentation.Wording

/** Hier wählst du, welche Betreiber zu sehen sind. */
@Composable
internal fun OperatorChoice(state: NearbyState, onFilter: (OperatorFilter) -> Unit, onBack: () -> Unit) {
    val filter = state.operatorFilter
    OperatorPage(
        title = "Betreiber",
        explanation = "Ohne Auswahl siehst du alle Betreiber, sonst nur die gewählten. Das gilt auch für die Empfehlung und im Auto und bleibt gespeichert.",
        resetLabel = "Alle anzeigen",
        inReach = state.overview?.operators,
        chosen = filter.names,
        isChosen = filter::isChosen,
        onChoose = { name, isChosen -> onFilter(filter.choose(name, isChosen)) },
        onReset = { onFilter(OperatorFilter.ALL) },
        onBack = onBack,
    )
}

/** Hier wählst du, wessen freie Stationen zuerst empfohlen werden. Zu sehen bleiben alle. */
@Composable
internal fun PreferredOperatorChoice(state: NearbyState, onPreferred: (PreferredOperators) -> Unit, onBack: () -> Unit) {
    val preferred = state.preferredOperators
    OperatorPage(
        title = "Bevorzugte Betreiber",
        explanation = Wording.PREFERRED_OPERATORS_EXPLAINED,
        resetLabel = "Keine bevorzugen",
        inReach = state.overview?.operators,
        chosen = preferred.names,
        isChosen = preferred::isChosen,
        onChoose = { name, isChosen -> onPreferred(preferred.choose(name, isChosen)) },
        onReset = { onPreferred(PreferredOperators.NONE) },
        onBack = onBack,
    )
}

/**
 * Gemeinsame Auswahlseite für Betreiber. Jede Änderung gilt sofort, es gibt nichts zu bestätigen.
 *
 * @param inReach `null`, solange wir den Umkreis nicht kennen
 */
@Composable
private fun OperatorPage(
    title: String,
    explanation: String,
    resetLabel: String,
    inReach: List<OperatorInReach>?,
    chosen: Set<String>,
    isChosen: (String) -> Boolean,
    onChoose: (String, Boolean) -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit,
) {
    // Gewählte Betreiber ohne Station im Umkreis bleiben sichtbar, sonst ließen sie sich hier nicht abwählen.
    val elsewhere = chosen.filter { name -> inReach.orEmpty().none { it.name.equals(name, ignoreCase = true) } }.sorted()
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { insets ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(insets), contentPadding = PaddingValues(16.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onBack, contentPadding = PaddingValues(0.dp)) { Text("Zurück") }
                    Text(
                        title,
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(explanation, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(
                        onClick = onReset,
                        enabled = chosen.isNotEmpty(),
                        contentPadding = PaddingValues(0.dp),
                    ) { Text(resetLabel) }
                    if (inReach == null) Text(Wording.OPERATORS_NOT_LOADED)
                }
            }
            items(elsewhere.map { OperatorInReach(it, stations = 0) } + inReach.orEmpty(), key = { it.name }) { operator ->
                OperatorRow(operator, isChosen(operator.name)) { onChoose(operator.name, it) }
            }
        }
    }
}

/** Die ganze Zeile ist die Tippfläche. TalkBack liest sie als ein Kontrollkästchen. */
@Composable
private fun OperatorRow(operator: OperatorInReach, isChosen: Boolean, onChoose: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = isChosen, role = Role.Checkbox, onValueChange = onChoose).padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = isChosen, onCheckedChange = null)
        Column(Modifier.weight(1f)) {
            Text(operator.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                Wording.stationCount(operator.stations),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
