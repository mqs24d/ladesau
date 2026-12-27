package de.ladesau.ui.phone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.ladesau.domain.model.StationId
import de.ladesau.domain.rules.NearbyStation
import de.ladesau.presentation.NearbyState
import de.ladesau.presentation.SearchState
import de.ladesau.presentation.Wording
import de.ladesau.ui.map.MapCamera

/**
 * Wo eine Station liegt: hervorgehoben zwischen den anderen. Hier geht es nur um sie, deshalb gibt es weder
 * Filter, die sie ausblenden könnten, noch „Hier suchen".
 */
@Composable
internal fun StationOnMapPage(
    search: SearchState,
    station: NearbyStation?,
    camera: MapCamera,
    onCamera: (MapCamera) -> Unit,
    onOpen: (StationId) -> Unit,
    onBack: () -> Unit,
) {
    val content = remember(search.nearby.overview, search.place, search.ownPosition, station) { mapContent(search, station) }
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { insets ->
        Column(Modifier.fillMaxSize().padding(insets)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onBack, contentPadding = PaddingValues(0.dp)) { Text("Zurück") }
                if (station != null) {
                    Text(Wording.title(station.station), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(Wording.availability(station.availability))
                }
                if (content == null) CircularProgressIndicator(Modifier.padding(16.dp))
            }
            if (content != null) {
                MapSurface(rememberStationMap(content, camera, onCamera, onOpen), content, Modifier.fillMaxWidth().weight(1f))
            }
        }
    }
}

/**
 * Die Station mit der Kennung [id]. Fehlt sie nach einer Aktualisierung, verschwindet sie dir nicht unter den
 * Augen, sondern bleibt mit unbekanntem Status. `null`, wenn sie noch nie zu sehen war.
 */
@Composable
internal fun rememberStation(id: StationId?, state: NearbyState): NearbyStation? {
    // Alle Stationen auf deinem Weg, denn „Zurück" führt auch zu früheren.
    val lastSeen = remember { mutableMapOf<StationId, NearbyStation>() }
    val current = state.overview?.stations?.find { it.station.id == id }
    SideEffect {
        if (id == null) lastSeen.clear() else if (current != null) lastSeen[id] = current
    }
    return current ?: lastSeen[id]?.withUnknownStatus()
}
