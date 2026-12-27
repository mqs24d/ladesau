package de.ladesau.ui.phone

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import de.ladesau.domain.model.GeoPoint
import de.ladesau.domain.model.Preferences
import de.ladesau.domain.model.StationId
import de.ladesau.domain.rules.NearbyOverview
import de.ladesau.domain.rules.NearbyStation
import de.ladesau.presentation.SearchState
import de.ladesau.presentation.Wording
import de.ladesau.ui.map.MapCamera
import de.ladesau.ui.map.MapContent
import de.ladesau.ui.map.StationMap
import de.ladesau.ui.map.focusOn
import de.ladesau.ui.map.highlighting
import de.ladesau.ui.map.marker

/**
 * Dieselben Stationen wie in der Liste. Die Empfehlung liegt zuoberst, Stationen ohne bekannten Status
 * liegen unter allen anderen, damit sie keine freie verdecken.
 * Am Suchort bleibt die Karte auch stehen, solange noch nichts gefunden ist. Sonst `null`, bis die erste Lage da ist.
 *
 * @param highlighted liegt über allen anderen. Fehlt die Station in der Lage, bleibt sie mit unbekanntem Status stehen.
 */
internal fun mapContent(state: SearchState, highlighted: NearbyStation? = null): MapContent? {
    val ownPosition = state.ownPosition ?: return null
    val overview = state.nearby.overview
    if (overview == null && state.place == null) return null
    val recommended = overview?.recommendation?.station?.station?.id
    val markers = overview?.stations.orEmpty().sortedWith(compareBy({ it.station.id != recommended }, { !it.availability.isKnown }))
        .map { it.marker(isRecommended = it.station.id == recommended) }
    val content = MapContent(
        markers = markers,
        ownPosition = ownPosition,
        focus = focusOn(state.place ?: ownPosition, markers),
        takenAt = overview?.takenAt,
        searchPlace = state.place,
    )
    if (highlighted == null) return content
    return content.highlighting(markers.find { it.station == highlighted.station.id } ?: highlighted.marker(isCurrent = false))
}

/** Die Kartenansicht, wenn nur die Karte Platz hat: oben dasselbe wie über der Liste, darunter die Karte. */
@Composable
internal fun NearbyMapPage(
    search: SearchState,
    preferences: Preferences,
    camera: MapCamera?,
    onCamera: (MapCamera) -> Unit,
    actions: NearbyActions,
    modifier: Modifier,
) {
    val state = search.nearby
    Column(modifier) {
        val overview = state.overview
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Header(state, preferences, NearbyView.MAP, actions)
            state.problem?.let { ProblemCard(it, actions::askForLocation) }
            if (overview?.stations?.isEmpty() == true) Text(Wording.nothingFound(overview))
            if (mapContent(search) == null && state.problem == null) CircularProgressIndicator(Modifier.padding(16.dp))
        }
        NearbyMap(search, camera, onCamera, actions, Modifier.fillMaxWidth().weight(1f))
    }
}

/** Nur die Karte mit ihren Knöpfen. Leer, bis die erste Lage da ist. */
@Composable
internal fun NearbyMap(
    search: SearchState,
    camera: MapCamera?,
    onCamera: (MapCamera) -> Unit,
    actions: NearbyActions,
    modifier: Modifier,
) {
    val content = remember(search.nearby.overview, search.place, search.ownPosition) { mapContent(search) }
    Box(modifier) {
        if (content == null) return@Box
        FramedMap(search, content, camera, onCamera, actions, Modifier.matchParentSize())
        SearchHereButton(search, camera, actions::searchAt, Modifier.align(Alignment.TopCenter).padding(top = 8.dp))
    }
}

/** Du hast die Karte selbst so weit verschoben, dass sich dort eine Suche lohnt. */
internal fun offersSearch(search: SearchState, camera: MapCamera): Boolean = camera.isByHand && search.isWorthSearchingAt(camera.center)

/** Erscheint, sobald du die Karte weit genug verschoben hast. Gesucht wird in der Mitte des Ausschnitts. */
@Composable
private fun SearchHereButton(search: SearchState, camera: MapCamera?, onSearchAt: (GeoPoint) -> Unit, modifier: Modifier) {
    if (camera == null) return
    when {
        offersSearch(search, camera) -> Button(onClick = { onSearchAt(camera.center) }, modifier) { Text(Wording.SEARCH_HERE) }
        search.place != null && search.nearby.overview == null && search.nearby.isRefreshing ->
            FilledTonalButton(onClick = {}, modifier, enabled = false) { Text(Wording.SEARCHING) }
    }
}

/** @param camera der zuletzt gesehene Ausschnitt, `null` beim ersten Öffnen */
@Composable
private fun FramedMap(
    search: SearchState,
    content: MapContent,
    camera: MapCamera?,
    onCamera: (MapCamera) -> Unit,
    actions: NearbyActions,
    modifier: Modifier = Modifier,
) {
    // Einen Ausschnitt, den die Karte selbst gewählt hat, wählt sie neu: Nach dem Drehen passt er sonst nicht mehr.
    val map = rememberStationMap(content, camera?.takeIf { it.isByHand }, onCamera, actions::open)
    val hasStations = content.markers.isNotEmpty()
    var framedPlace by remember { mutableStateOf(search.place) }
    var isFramePending by remember { mutableStateOf(search.place != null && !hasStations) }
    LaunchedEffect(search.place, hasStations) {
        if (search.place != framedPlace) {
            framedPlace = search.place
            isFramePending = true
        }
        if (!isFramePending || (search.place != null && !hasStations)) return@LaunchedEffect
        isFramePending = false
        // Hast du inzwischen weitergeschoben, bleibt dein Ausschnitt.
        val hasMovedOn = search.place != null && camera != null && offersSearch(search, camera)
        if (!hasMovedOn) map.frame(content.focus)
    }
    // Über der Quellenangabe, die bei großer Schrift zwei Zeilen braucht.
    val aboveCredit = maxOf(48.dp, 30.dp * LocalDensity.current.fontScale)
    Box(modifier) {
        MapSurface(map, content, search.nearby.overview, actions::open, Modifier.matchParentSize())
        FilledTonalButton(
            onClick = { if (search.place != null) actions.backToMe() else map.frame(content.focus) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = aboveCredit),
        ) { Text(Wording.AROUND_ME) }
    }
}

/** @param camera der Ausschnitt zu Beginn, `null`: Die Karte wählt ihn selbst */
@Composable
internal fun rememberStationMap(
    content: MapContent,
    camera: MapCamera?,
    onCamera: (MapCamera) -> Unit,
    onOpen: (StationId) -> Unit,
): StationMap {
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
    return map
}

/**
 * Die Karte selbst. Markierungen sind gezeichnet und für TalkBack unsichtbar, deshalb lassen sich die
 * wichtigsten Stationen dort über die Aktionen der Karte öffnen.
 */
@Composable
internal fun MapSurface(
    map: StationMap,
    content: MapContent,
    overview: NearbyOverview?,
    onOpen: (StationId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = isSystemInDarkTheme()
    val stations = overview?.stations.orEmpty().associateBy { it.station.id }
    val described = modifier.clipToBounds().semantics {
        contentDescription = Wording.map(content.markers.size)
        customActions = content.markers.mapNotNull { stations[it.station] }.take(SPOKEN_STATIONS).map {
            CustomAccessibilityAction(Wording.openStation(it)) { onOpen(it.station.id); true }
        }
    }
    // Ein eigener Rahmen, denn an der Ansicht selbst gingen die Angaben verloren.
    Box(described) {
        AndroidView(
            factory = { map.view },
            update = {
                map.isDark = isDark
                map.show(content)
            },
            modifier = Modifier.matchParentSize(),
        )
    }
}

/** Mehr Aktionen wären beim Vorlesen mühsam. Alle Stationen stehen in der Liste. */
private const val SPOKEN_STATIONS = 8
