package de.ladesau.ui.phone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.ladesau.domain.rules.NearbyStation
import de.ladesau.domain.rules.PriceComparison
import de.ladesau.presentation.MyTariffsState
import de.ladesau.presentation.Wording

@Composable
internal fun StationDetail(
    nearby: NearbyStation,
    tariffs: MyTariffsState,
    isElsewhere: Boolean,
    onBack: () -> Unit,
    onNavigate: () -> Unit,
    onShowOnMap: () -> Unit,
    onTariffs: () -> Unit,
) {
    val price = tariffs.priceAt(nearby)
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
                        Wording.title(nearby.station),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text("${Wording.town(nearby.station)} · ${Wording.distance(nearby.distance)} ${Wording.asTheCrowFlies(isElsewhere)}", color = muted)
                    Text(Wording.availability(nearby.availability), style = MaterialTheme.typography.titleLarge)
                    Button(onClick = onNavigate, modifier = Modifier.fillMaxWidth()) { Text("Navigation starten") }
                    FilledTonalButton(onClick = onShowOnMap, modifier = Modifier.fillMaxWidth()) { Text("Auf der Karte zeigen") }
                }
            }
            // Gilt an allen Punkten derselbe Preis, steht er einmal hier, sonst an jedem Punkt.
            price?.uniform?.let { item { PriceCard(it) } }
            itemsIndexed(nearby.points, key = { _, it -> it.point.id.normalized }) { index, assessed ->
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Punkt ${index + 1}", color = muted)
                        Text(
                            Wording.point(assessed),
                            color = colorOf(assessed.assessment),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(Wording.pointEquipment(assessed), color = muted)
                        if (price != null && price.uniform == null) PriceLines(price.points[index])
                    }
                }
            }
            Wording.wayToTariffs(tariffs)?.let { item { TariffsButton(it, onTariffs) } }
            if (price != null) item { Text(Wording.PRICES_WITHOUT_GUARANTEE, color = muted) }
            item { Text("Wartende Autos sind in den Daten nicht sichtbar.", color = muted) }
        }
    }
}

@Composable
private fun PriceCard(comparison: PriceComparison) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Günstigster Preis mit deinen Tarifen", color = MaterialTheme.colorScheme.onSurfaceVariant)
            PriceLines(comparison)
        }
    }
}

@Composable
private fun PriceLines(comparison: PriceComparison) {
    Text(Wording.price(comparison), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Wording.priceNotes(comparison).forEach { Text(it, color = muted) }
    comparison.cheapest?.let { Text(Wording.checkedOn(it.tariff), color = muted) }
}
