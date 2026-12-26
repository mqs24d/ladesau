package de.ladesau.source.ocpdb

import de.ladesau.domain.model.Distance
import de.ladesau.domain.model.GeoPoint
import de.ladesau.domain.model.SearchArea
import de.ladesau.domain.port.StationSnapshot
import de.ladesau.domain.port.StationSource
import de.ladesau.domain.port.StationSourceException
import de.ladesau.domain.port.StationSourceException.Reason
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlin.math.round
import kotlin.math.sqrt

/**
 * Stationen mit Live-Status aus der Open ChargePoint DataBase von MobiData BW.
 *
 * Ein ganzer Umkreis dauert dort Sekunden, eine Änderungsabfrage nur Bruchteile. Deshalb wird einmal
 * vollständig geladen und danach, solange du in der Gegend bleibst, nur noch nachgetragen.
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

    private val loading = Mutex()
    private var last: Loaded? = null

    override suspend fun stationsIn(area: SearchArea): StationSnapshot = withContext(Dispatchers.Default) {
        loading.withLock {
            // Nur der gerundete Standort (rund 100 m) verlässt das Gerät.
            val wanted = area.copy(center = area.center.coarse())
            val current = last?.takeIf { it.stillFits(wanted) }?.let { withChanges(it) } ?: loadAll(wanted)
            last = current
            StationSnapshot(
                stations = current.locations.values.mapNotNull(OcpdbTranslator::station),
                coveredArea = current.covered,
                takenAt = current.updatedAt,
            )
        }
    }

    private fun Loaded.stillFits(wanted: SearchArea): Boolean =
        requested.radius == wanted.radius &&
            covered.center.distanceTo(wanted.center).meters <= covered.radius.meters / 4 &&
            Duration.between(fullyLoadedAt, clock.instant()) < FULL_RELOAD_AFTER

    /** `null`, wenn es zu viele Änderungen für eine Antwort sind. */
    private suspend fun withChanges(loaded: Loaded): Loaded? {
        val now = clock.instant()
        val changes = api.locations(loaded.covered, changedSince = loaded.updatedAt - CLOCK_TOLERANCE)
        if (changes.isCut()) return null
        return Loaded(
            requested = loaded.requested,
            covered = loaded.covered,
            locations = loaded.locations + changes.items.associateBy { it.id },
            fullyLoadedAt = loaded.fullyLoadedAt,
            updatedAt = now,
        )
    }

    private suspend fun loadAll(wanted: SearchArea): Loaded {
        var covered = wanted.copy(radius = manageableRadius(wanted))
        repeat(MAX_ATTEMPTS) {
            val now = clock.instant()
            val page = api.locations(covered)
            if (!page.isCut()) return Loaded(wanted, covered, page.items.associateBy { it.id }, now, now)
            // Zu viele Treffer. Blättern ist bei OCPDB stark begrenzt, also lieber ein kleinerer Umkreis.
            covered = covered.copy(radius = Distance(covered.radius.meters / 2))
        }
        throw StationSourceException(Reason.UNUSABLE_ANSWER)
    }

    /** Zählen ist billig. In dichten Gegenden den Umkreis gleich passend wählen, statt zweimal groß abzufragen. */
    private suspend fun manageableRadius(wanted: SearchArea): Distance {
        if (wanted.radius <= ALWAYS_MANAGEABLE) return wanted.radius
        val total = api.count(wanted)
        if (total <= COMFORTABLE_COUNT) return wanted.radius
        val shrunk = wanted.radius.meters * sqrt(COMFORTABLE_COUNT.toDouble() / total)
        return maxOf(Distance(shrunk), ALWAYS_MANAGEABLE)
    }

    private fun LocationsDto.isCut() = totalCount > items.size

    private companion object {
        const val COMFORTABLE_COUNT = 250
        const val MAX_ATTEMPTS = 5
        val ALWAYS_MANAGEABLE = Distance(5_000.0)

        /** Fängt auf, was Änderungsabfragen nicht zeigen, z. B. gelöschte Einträge. */
        val FULL_RELOAD_AFTER: Duration = Duration.ofMinutes(15)

        /** Die Uhr des Handys darf so weit vorgehen, ohne dass Änderungen verloren gehen. */
        val CLOCK_TOLERANCE: Duration = Duration.ofMinutes(3)

        fun GeoPoint.coarse() = GeoPoint(round(latitude * 1_000) / 1_000, round(longitude * 1_000) / 1_000)
    }
}
