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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.ladesau.domain.model.StationId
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
    id: StationId,
    camera: MapCamera,
    onCamera: (MapCamera) -> Unit,
    onOpen: (StationId) -> Unit,
    onBack: () -> Unit,
) {
    val current = search.nearby.overview?.stations?.find { it.station.id == id }
    // Fehlt die Station nach einer Aktualisierung, verschwindet sie dir hier nicht unter den Augen.
    var lastSeen by remember(id) { mutableStateOf(current) }
    SideEffect { if (current != null) lastSeen = current }
    val shown = current ?: lastSeen
    val content = remember(search.nearby.overview, search.place, search.ownPosition, shown) { mapContent(search, shown) }
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { insets ->
        Column(Modifier.fillMaxSize().padding(insets)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onBack, contentPadding = PaddingValues(0.dp)) { Text("Zurück") }
                if (shown != null) {
                    Text(Wording.title(shown.station), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(if (current != null) Wording.availability(current.availability) else "Status unbekannt")
                }
                if (content == null) CircularProgressIndicator(Modifier.padding(16.dp))
            }
            if (content != null) {
                MapSurface(rememberStationMap(content, camera, onCamera, onOpen), content, Modifier.fillMaxWidth().weight(1f))
            }
        }
    }
}
