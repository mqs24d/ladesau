package de.ladesau.ui.phone

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import de.ladesau.domain.model.ChargingNeed
import de.ladesau.domain.model.GeoPoint
import de.ladesau.domain.model.StationId
import de.ladesau.domain.rules.NearbyOverview
import de.ladesau.presentation.NearbyState
import de.ladesau.presentation.Wording
import de.ladesau.ui.map.MapCamera
import de.ladesau.ui.map.MapContent
import de.ladesau.ui.map.StationMap
import de.ladesau.ui.map.marker

/** So viele der ersten Stationen sind beim Öffnen der Karte im Bild. */
private const val STATIONS_IN_FOCUS = 5

/** Dieselben Stationen in derselben Reihenfolge wie in der Liste, die Empfehlung zuerst. */
internal fun mapContent(overview: NearbyOverview, position: GeoPoint): MapContent {
    val recommended = overview.recommendation?.station?.station?.id
    val stations = overview.stations.sortedBy { it.station.id != recommended }
    return MapContent(
        markers = stations.map { it.marker(isRecommended = it.station.id == recommended) },
        ownPosition = position,
        focus = listOf(position) + stations.take(STATIONS_IN_FOCUS).map { it.station.position },
        takenAt = overview.takenAt,
    )
}

/** Die Kartenansicht: oben dasselbe wie über der Liste, darunter die Karte. */
@Composable
internal fun NearbyMapPage(
    state: NearbyState,
    camera: MapCamera?,
    onCamera: (MapCamera) -> Unit,
    onOpen: (StationId) -> Unit,
    onNeed: (ChargingNeed) -> Unit,
    onRefresh: () -> Unit,
    onAskForLocation: () -> Unit,
    onView: (NearbyView) -> Unit,
) {
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { insets ->
        Column(Modifier.fillMaxSize().padding(insets)) {
            val overview = state.overview
            val position = state.position
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Header(state, NearbyView.MAP, onView, onNeed, onRefresh)
                state.problem?.let { ProblemCard(it, onAskForLocation) }
                if (overview?.stations?.isEmpty() == true) Text(Wording.nothingFound(overview))
                if (overview == null && state.problem == null) CircularProgressIndicator(Modifier.padding(16.dp))
            }
            if (overview != null && position != null) {
                val content = remember(overview, position) { mapContent(overview, position) }
                NearbyMap(content, camera, onCamera, onOpen, Modifier.fillMaxWidth().weight(1f))
            }
        }
    }
}

/** @param camera der zuletzt gesehene Ausschnitt, `null` beim ersten Öffnen */
@Composable
private fun NearbyMap(
    content: MapContent,
    camera: MapCamera?,
    onCamera: (MapCamera) -> Unit,
    onOpen: (StationId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val isDark = isSystemInDarkTheme()
    val latestOnCamera by rememberUpdatedState(onCamera)
    val latestOnOpen by rememberUpdatedState(onOpen)
    val map = remember {
        val touch = object : StationMap.Touch {
            override fun onStation(id: StationId) = latestOnOpen(id)
            override fun onCamera(camera: MapCamera) = latestOnCamera(camera)
        }
        StationMap(context, isDark, touch)
    }
    DisposableEffect(map, lifecycle) {
        map.attachTo(lifecycle)
        if (camera != null) map.moveTo(camera) else map.frame(content.focus)
        onDispose { map.close() }
    }
    Box(modifier) {
        AndroidView(
            factory = { map.view },
            update = {
                map.isDark = isDark
                map.show(content)
            },
            modifier = Modifier.matchParentSize().clipToBounds(),
        )
        FilledTonalButton(
            onClick = { map.frame(content.focus) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 32.dp),
        ) { Text("Mein Umkreis") }
    }
}
