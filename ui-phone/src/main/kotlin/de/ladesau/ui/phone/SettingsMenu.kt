package de.ladesau.ui.phone

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.ladesau.domain.model.PreferredOperators
import de.ladesau.presentation.MyTariffsState
import de.ladesau.presentation.Wording
import de.ladesau.ui.phone.PageTrail.Menu

/** Einstellungsmenü: der feste Ort für alles, was gespeichert bleibt. Jede Zeile nennt, was gerade gewählt ist. */
@Composable
internal fun SettingsMenu(
    tariffs: MyTariffsState,
    preferred: PreferredOperators,
    onOpen: (Menu) -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { insets ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(insets), contentPadding = PaddingValues(16.dp)) {
            item {
                TextButton(onClick = onBack, contentPadding = PaddingValues(0.dp)) { Text("Zurück") }
                Text(
                    Wording.SETTINGS,
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
            item { SettingsRow("Meine Tarife", Wording.chosenTariffs(tariffs)) { onOpen(Menu.TARIFFS) } }
            item { SettingsRow("Bevorzugte Betreiber", Wording.preferredOperators(preferred)) { onOpen(Menu.PREFERRED_OPERATORS) } }
        }
    }
}

/** Die ganze Zeile ist die Tippfläche. */
@Composable
private fun SettingsRow(title: String, current: String, onOpen: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).padding(vertical = 12.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(current, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
