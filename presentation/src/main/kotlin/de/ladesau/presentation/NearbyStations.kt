package de.ladesau.presentation

import de.ladesau.domain.model.ChargingNeed
import de.ladesau.domain.model.Distance
import de.ladesau.domain.model.GeoPoint
import de.ladesau.domain.model.OperatorFilter
import de.ladesau.domain.model.PreferredOperators
import de.ladesau.domain.model.SearchArea
import de.ladesau.domain.model.Station
import de.ladesau.domain.port.OperatorFilterStore
import de.ladesau.domain.port.PositionResult
import de.ladesau.domain.port.PositionSource
import de.ladesau.domain.port.PreferredOperatorsStore
import de.ladesau.domain.port.StationSnapshot
import de.ladesau.domain.port.StationSource
import de.ladesau.domain.port.StationSourceException
import de.ladesau.domain.rules.NearbyOverview
import de.ladesau.domain.rules.RegisterSupplement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Duration
import java.time.Instant

/**
 * Hält die Lage im Umkreis aktuell. Handy und Auto teilen sich **eine** Instanz,
 * deshalb zeigen beide immer dasselbe und fragen die Quelle nicht doppelt ab.
 */
public class NearbyStations(
    private val stationSource: StationSource,
    private val positionSource: PositionSource,
    private val operatorFilterStore: OperatorFilterStore,
    private val preferredOperatorsStore: PreferredOperatorsStore,
    private val clock: Clock = Clock.systemUTC(),
) {
    /** [snapshot] enthält auch die ergänzten Registerstationen, [live] nur, was die Quelle live meldet. */
    private data class Sighting(val live: StationSnapshot, val snapshot: StationSnapshot, val position: GeoPoint)

    private val refreshing = Mutex()
    @Volatile private var lastSighting: Sighting? = null
    private var lastAttempt: Instant? = null
    @Volatile private var knowsOperatorFilter = false
    @Volatile private var knowsPreferredOperators = false
    private var registered: List<Station> = emptyList()

    private val mutableState = MutableStateFlow(NearbyState())
    public val state: StateFlow<NearbyState> = mutableState.asStateFlow()

    /** Läuft, solange eine Oberfläche sichtbar ist. Endet durch Abbruch der Coroutine. */
    public suspend fun keepFresh(): Nothing {
        while (true) {
            refresh()
            delay(REFRESH_INTERVAL.toMillis())
        }
    }

    /** Holt neue Daten. Ohne [force] nur, wenn der letzte Versuch lange genug her ist. */
    public suspend fun refresh(force: Boolean = false): Unit = refreshing.withLock {
        val now = clock.instant()
        val recentlyTried = lastAttempt?.let { Duration.between(it, now) < MIN_PAUSE } ?: false
        if (recentlyTried && !force) return@withLock
        lastAttempt = now
        mutableState.update { it.copy(isRefreshing = true) }
        var completed = false
        try {
            loadOperatorFilter()
            loadPreferredOperators()
            // Nach einer Pause ist der letzte Stand alt. Er bleibt zu sehen, aber nicht mit der Empfehlung von damals.
            if (lastSighting != null) showAssessment { it }
            val problem = load()
            showAssessment { it.copy(problem = problem) }
            // Erst wenn die Live-Daten zu sehen sind: Auf das Register soll niemand warten.
            if (problem == null) addRegister()
            completed = true
        } finally {
            // Abgebrochen, z. B. weil die Oberfläche verschwand: Der nächste Versuch darf sofort starten.
            if (!completed) lastAttempt = null
            mutableState.update { it.copy(isRefreshing = false) }
        }
    }

    /** Wirkt sofort auf den letzten Stand, auch während ein Abruf läuft. */
    public fun changeNeed(need: ChargingNeed): Unit =
        change { it.copy(need = need) }

    /** Wirkt wie [changeNeed] sofort, bleibt aber gespeichert. */
    public fun changeOperatorFilter(filter: OperatorFilter) {
        knowsOperatorFilter = true
        change { it.copy(operatorFilter = filter) }
        operatorFilterStore.save(filter)
    }

    /** Wirkt sofort auf die Empfehlung und bleibt gespeichert. Zu sehen sind weiter alle. */
    public fun changePreferredOperators(preferred: PreferredOperators) {
        knowsPreferredOperators = true
        change { it.copy(preferredOperators = preferred) }
        preferredOperatorsStore.save(preferred)
    }

    private fun change(change: (NearbyState) -> NearbyState): Unit = mutableState.update {
        val changed = change(it)
        changed.copy(overview = assess(changed), position = lastSighting?.position)
    }

    /** Vor dem ersten Abruf, damit nie kurz die ungefilterte Liste erscheint. */
    private suspend fun loadOperatorFilter() {
        if (knowsOperatorFilter) return
        val filter = operatorFilterStore.load()
        // Was du inzwischen selbst gewählt hast, geht vor.
        mutableState.update { if (knowsOperatorFilter) it else it.copy(operatorFilter = filter) }
        knowsOperatorFilter = true
    }

    /** Wie [loadOperatorFilter] vor dem ersten Abruf, damit schon die erste Empfehlung stimmt. */
    private suspend fun loadPreferredOperators() {
        if (knowsPreferredOperators) return
        val preferred = preferredOperatorsStore.load()
        mutableState.update { if (knowsPreferredOperators) it else it.copy(preferredOperators = preferred) }
        knowsPreferredOperators = true
    }

    private suspend fun load(): Problem? {
        val position = when (val result = positionSource.currentPosition()) {
            is PositionResult.Found -> result.position
            PositionResult.PermissionMissing -> return Problem.LOCATION_PERMISSION_MISSING
            PositionResult.Unavailable -> return Problem.LOCATION_UNAVAILABLE
        }
        // Auch ohne neue Daten stimmen so Entfernungen und Empfehlung zum jetzigen Ort.
        lastSighting = lastSighting?.copy(position = position)
        return try {
            if (lastSighting == null) {
                // Beim ersten Mal zuerst die nahe Umgebung: Die ist schnell da, der Rest folgt.
                look(position, NEAR_RADIUS)
                showAssessment { it.copy(problem = null) }
            }
            look(position, SEARCH_RADIUS)
            null
        } catch (e: StationSourceException) {
            when (e.reason) {
                StationSourceException.Reason.UNREACHABLE -> Problem.SOURCE_UNREACHABLE
                StationSourceException.Reason.RATE_LIMITED -> Problem.SOURCE_BUSY
                StationSourceException.Reason.UNUSABLE_ANSWER -> Problem.SOURCE_BROKEN
            }
        }
    }

    private suspend fun look(position: GeoPoint, radius: Distance) {
        lastSighting = sighting(stationSource.stationsIn(SearchArea(position, radius)), position)
    }

    /** Fällt das Register aus, bleibt es bei den Live-Daten und dem, was wir vom Register schon kennen. */
    private suspend fun addRegister() {
        val current = lastSighting ?: return
        val latest = try {
            stationSource.registeredIn(current.live.coveredArea)
        } catch (_: StationSourceException) {
            return
        }
        if (latest === registered) return
        registered = latest
        lastSighting = sighting(current.live, current.position)
        showAssessment { it }
    }

    private suspend fun sighting(live: StationSnapshot, position: GeoPoint): Sighting = withContext(Dispatchers.Default) {
        Sighting(live, live.copy(stations = live.stations + RegisterSupplement.missing(registered, live)), position)
    }

    /**
     * Bewertet den letzten Stand neu, auch wenn keine frischen Daten kamen: Die Zeit läuft weiter.
     * Gerechnet wird abseits des Haupt-Threads, denn der muss Android Auto zügig antworten.
     */
    private suspend fun showAssessment(change: (NearbyState) -> NearbyState) {
        val before = mutableState.value
        val overview = withContext(Dispatchers.Default) { assess(before) }
        mutableState.update {
            val isSameChoice = it.need == before.need && it.operatorFilter == before.operatorFilter &&
                it.preferredOperators == before.preferredOperators
            change(it).copy(overview = if (isSameChoice) overview else assess(it), position = lastSighting?.position)
        }
    }

    private fun assess(state: NearbyState): NearbyOverview? =
        lastSighting?.let {
            NearbyOverview.of(it.snapshot, it.position, state.need, clock.instant(), state.operatorFilter, state.preferredOperators)
        }

    private companion object {
        val NEAR_RADIUS: Distance = Distance(5_000.0)
        val SEARCH_RADIUS: Distance = Distance(20_000.0)
        val REFRESH_INTERVAL = Duration.ofSeconds(60)
        val MIN_PAUSE = Duration.ofSeconds(45)
    }
}

/** Damit Oberflächen, die Android selbst startet, an die gemeinsame Instanz kommen. Die Application setzt es um. */
public interface NearbyStationsProvider {
    public val nearbyStations: NearbyStations
}

/** Zustand für beide Oberflächen. Ein [problem] löscht den letzten bekannten Stand nicht. */
public data class NearbyState(
    val need: ChargingNeed = ChargingNeed.DEFAULT,
    val operatorFilter: OperatorFilter = OperatorFilter.ALL,
    val preferredOperators: PreferredOperators = PreferredOperators.NONE,
    val overview: NearbyOverview? = null,
    /** Dein Ort, auf den sich [overview] bezieht. */
    val position: GeoPoint? = null,
    val problem: Problem? = null,
    val isRefreshing: Boolean = false,
)

public enum class Problem {
    LOCATION_PERMISSION_MISSING,
    LOCATION_UNAVAILABLE,
    SOURCE_UNREACHABLE,
    SOURCE_BUSY,
    SOURCE_BROKEN,
}
