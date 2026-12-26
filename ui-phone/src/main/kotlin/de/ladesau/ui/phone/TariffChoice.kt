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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import de.ladesau.domain.model.Tariff
import de.ladesau.domain.model.TariffId
import de.ladesau.presentation.MyTariffsState
import de.ladesau.presentation.Wording

/** Hier wählst du deine Tarife. Jede Änderung gilt sofort, es gibt nichts zu bestätigen. */
@Composable
internal fun TariffChoice(tariffs: MyTariffsState, onChoose: (TariffId, Boolean) -> Unit, onBack: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { insets ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(insets),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onBack, contentPadding = PaddingValues(0.dp)) { Text("Zurück") }
                    Text(
                        "Meine Tarife",
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        if (tariffs.isListBroken) {
                            Wording.TARIFF_LIST_BROKEN
                        } else {
                            "Je Station siehst du den günstigsten Preis je kWh aus deinen Tarifen. Die Grundgebühr ist darin nicht enthalten. Deine Auswahl bleibt auf diesem Gerät."
                        },
                        color = muted,
                    )
                }
            }
            items(tariffs.available.orEmpty(), key = { it.id.value }) { tariff ->
                TariffCard(tariff, isChosen = tariff.id in tariffs.chosen, onChoose = { onChoose(tariff.id, it) })
            }
            if (!tariffs.isListBroken) item { Text(Wording.PRICES_WITHOUT_GUARANTEE, color = muted) }
        }
    }
}

/** Die ganze Karte ist die Tippfläche. TalkBack liest sie als ein Kontrollkästchen mit allen Angaben. */
@Composable
private fun TariffCard(tariff: Tariff, isChosen: Boolean, onChoose: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = colors.surface)) {
        Row(
            Modifier.fillMaxWidth().toggleable(value = isChosen, role = Role.Checkbox, onValueChange = onChoose).padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = isChosen, onCheckedChange = null)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tariff.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(Wording.monthlyFee(tariff))
                Wording.tariffPrices(tariff).forEach { Text(it, color = colors.onSurfaceVariant) }
                Text(Wording.checkedOn(tariff), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
    }
}
