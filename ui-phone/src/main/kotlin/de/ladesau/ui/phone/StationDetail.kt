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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.ladesau.domain.rules.NearbyStation
import de.ladesau.presentation.Wording

@Composable
internal fun StationDetail(nearby: NearbyStation, onBack: () -> Unit, onNavigate: () -> Unit) {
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
                    Text("${Wording.town(nearby.station)} · ${Wording.distance(nearby.distance)} Luftlinie", color = muted)
                    Text(Wording.availability(nearby.availability), style = MaterialTheme.typography.titleLarge)
                    Button(onClick = onNavigate, modifier = Modifier.fillMaxWidth()) { Text("Navigation starten") }
                }
            }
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
                    }
                }
            }
            item { Text("Wartende Autos sind in den Daten nicht sichtbar.", color = muted) }
        }
    }
}
