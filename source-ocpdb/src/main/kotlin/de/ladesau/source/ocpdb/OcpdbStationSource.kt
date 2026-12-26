package de.ladesau.source.ocpdb

import de.ladesau.domain.model.GeoPoint
import de.ladesau.domain.model.SearchArea
import de.ladesau.domain.model.Station
import de.ladesau.domain.port.StationSnapshot
import de.ladesau.domain.port.StationSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlin.math.round

/**
 * Stationen mit Live-Status aus der Open ChargePoint DataBase von MobiData BW.
 *
 * Ein ganzer Umkreis dauert dort Sekunden, eine Änderungsabfrage nur Bruchteile. Deshalb wird einmal
 * vollständig geladen und danach, solange du in der Gegend bleibst, nur noch nachgetragen.
 * Das Ladesäulenregister läuft getrennt davon, siehe [OcpdbRegister]. Ob die Quellen hinter OCPDB noch
 * liefern, weiß [OcpdbDeliveries].
 */
public class OcpdbStationSource internal constructor(
    private val api: OcpdbApi,
    private val clock: Clock,
) : StationSource {

    /** Der HTTP-Zugang ist Innenleben und taucht nach außen nicht auf. */
    public constructor() : this(OcpdbApi(OcpdbApi.defaultClient()), Clock.systemUTC())

    private class Loaded(
        val requested: SearchArea,
        val covered: SearchArea,
        val locations: Map<String, LocationDto>,
        val fullyLoadedAt: Instant,
        val updatedAt: Instant,
    )

    private val register = OcpdbRegister(api, clock)
    private val deliveries = OcpdbDeliveries(api, clock)
    private val loading = Mutex()
    private var last: Loaded? = null

    override suspend fun stationsIn(area: SearchArea): StationSnapshot = withContext(Dispatchers.Default) {
        loading.withLock {
            // Nur der gerundete Standort (rund 100 m) verlässt das Gerät.
            val wanted = area.copy(center = area.center.coarse())
            val current = askingForDeliveries {
                last?.takeIf { it.stillFits(wanted) }?.let { withChanges(it) } ?: loadAll(wanted)
            }
            last = current
            StationSnapshot(
                stations = current.stations(),
                coveredArea = current.covered,
                takenAt = current.updatedAt,
            )
        }
    }

    override suspend fun registeredIn(area: SearchArea): List<Station> = withContext(Dispatchers.Default) {
        register.stationsIn(area.copy(center = area.center.coarse()))
    }

    /** Fragt nebenher nach dem Stand der Quellen. Die Liste wartet darauf höchstens [PATIENCE] länger. */
    private suspend fun askingForDeliveries(load: suspend () -> Loaded): Loaded = coroutineScope {
        val asking = async { deliveries.refresh() }
        val loaded = load()
        withTimeoutOrNull(PATIENCE.toMillis()) { asking.join() }
        asking.cancel()
        loaded
    }

    private fun Loaded.stations(): List<Station> =
        locations.values.groupBy { it.source }.flatMap { (source, ofSource) ->
            val isCurrent = deliveries.areCurrent(source, ofSource)
            ofSource.mapNotNull { OcpdbTranslator.station(it, isCurrent) }
        }

    private fun Loaded.stillFits(wanted: SearchArea): Boolean =
        requested.radius == wanted.radius &&
            covered.center.distanceTo(wanted.center).meters <= covered.radius.meters / 4 &&
            Duration.between(fullyLoadedAt, clock.instant()) < FULL_RELOAD_AFTER

    /** `null`, wenn es zu viele Änderungen für eine Antwort sind. */
    private suspend fun withChanges(loaded: Loaded): Loaded? {
        val now = clock.instant()
        val changes = api.locations(Feed.LIVE, loaded.covered, changedSince = loaded.updatedAt - CLOCK_TOLERANCE)
        if (changes.isCut) return null
        return Loaded(
            requested = loaded.requested,
            covered = loaded.covered,
            locations = loaded.locations + changes.items.associateBy { it.id },
            fullyLoadedAt = loaded.fullyLoadedAt,
            updatedAt = now,
        )
    }

    private suspend fun loadAll(wanted: SearchArea): Loaded {
        val page = api.wholeArea(Feed.LIVE, wanted, COMFORTABLE_COUNT, clock)
        return Loaded(wanted, page.covered, page.locations.associateBy { it.id }, page.askedAt, page.askedAt)
    }

    private companion object {
        /** Mehr Einträge brauchen in dichten Gegenden spürbar länger. */
        const val COMFORTABLE_COUNT = 250

        /** Fängt auf, was Änderungsabfragen nicht zeigen, z. B. gelöschte Einträge. */
        val FULL_RELOAD_AFTER: Duration = Duration.ofMinutes(15)

        /** Die Uhr des Handys darf so weit vorgehen, ohne dass Änderungen verloren gehen. */
        val CLOCK_TOLERANCE: Duration = Duration.ofMinutes(3)

        /** Der Stand der Quellen ist meist nach 0,2 Sekunden da, also lange vor den Stationen. */
        val PATIENCE: Duration = Duration.ofSeconds(1)

        fun GeoPoint.coarse() = GeoPoint(round(latitude * 1_000) / 1_000, round(longitude * 1_000) / 1_000)
    }
}
