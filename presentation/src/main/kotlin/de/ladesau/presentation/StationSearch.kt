package de.ladesau.presentation

import de.ladesau.domain.model.Distance
import de.ladesau.domain.model.GeoPoint
import de.ladesau.domain.port.PositionResult
import de.ladesau.domain.port.PositionSource
import de.ladesau.domain.port.StationSource
import java.time.Clock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

/**
 * Was das Handy zeigt: die Lage um dich herum oder die an einem Suchort, den du auf der Karte wählst.
 * Das Auto kennt nur [around] und merkt deshalb nichts von einer Suche an anderer Stelle.
 */
public class StationSearch(
    private val around: NearbyStations,
    private val preferences: MyPreferences,
    /** Eine eigene Instanz: Die Quelle hält nur ein Gebiet vor, sonst lüden Handy und Auto im Wechsel neu. */
    private val elsewhereSource: StationSource,
    private val clock: Clock = Clock.systemUTC(),
) {
    private class Elsewhere(val place: GeoPoint, val stations: NearbyStations)

    private val elsewhere = MutableStateFlow<Elsewhere?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    public val state: Flow<SearchState> = elsewhere.flatMapLatest { there ->
        if (there == null) {
            around.state.map { stateOf(null, it, it) }
        } else {
            combine(around.state, there.stations.state) { own, found -> stateOf(there, own, found) }
        }
    }

    /** Der jetzige Stand, für das erste Bild. */
    public val current: SearchState
        get() = elsewhere.value.let { stateOf(it, around.state.value, (it?.stations ?: around).state.value) }

    private fun stateOf(there: Elsewhere?, own: NearbyState, shown: NearbyState) =
        SearchState(place = there?.place, nearby = shown, ownPosition = own.position)

    /** Läuft, solange das Handy sichtbar ist. Aktuell bleibt nur, was gerade zu sehen ist. */
    public suspend fun keepFresh(): Unit = elsewhere.collectLatest { (it?.stations ?: around).keepFresh() }

    public suspend fun refresh(): Unit = (elsewhere.value?.stations ?: around).refresh(force = true)

    /** Sucht rund um [place]. Den Abruf startet [keepFresh]. Deine Auswahl gilt auch dort. */
    public fun searchAt(place: GeoPoint) {
        // Immer neu, damit nie Stationen vom vorigen Suchort stehen bleiben.
        elsewhere.value = Elsewhere(place, NearbyStations(elsewhereSource, Fixed(place), preferences, clock))
    }

    public fun backToMe() {
        elsewhere.value = null
    }

    private class Fixed(private val place: GeoPoint) : PositionSource {
        override suspend fun currentPosition(): PositionResult = PositionResult.Found(place)
    }
}

/** Damit das Handy an die gemeinsame Instanz kommt. Die Application setzt es um. */
public interface StationSearchProvider {
    public val stationSearch: StationSearch
}

public data class SearchState(
    /** Der Suchort. `null`: Gesucht wird um dich herum. */
    val place: GeoPoint?,
    /** Die Lage am Suchort, sonst die um dich herum. Entfernungen gelten ab dort. */
    val nearby: NearbyState,
    /** Wo du bist, auch während du anderswo suchst. */
    val ownPosition: GeoPoint?,
) {
    /** Ob sich eine Suche bei [target] lohnt: erst, wenn es ein gutes Stück außerhalb der Mitte des geladenen Gebiets liegt. */
    public fun isWorthSearchingAt(target: GeoPoint): Boolean {
        val center = place ?: ownPosition ?: return false
        val covered = nearby.overview?.coveredArea?.radius ?: SMALLEST_AREA
        return center.distanceTo(target).meters > covered.meters / 4
    }

    private companion object {
        val SMALLEST_AREA: Distance = Distance(5_000.0)
    }
}
