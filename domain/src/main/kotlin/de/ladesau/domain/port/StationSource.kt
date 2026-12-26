package de.ladesau.domain.port

import de.ladesau.domain.model.SearchArea
import de.ladesau.domain.model.Station
import java.time.Instant

/** Anschluss für jede Datenquelle, die Stationen mit Live-Status liefert. */
public interface StationSource {
    /** @throws StationSourceException wenn die Quelle gerade nichts Brauchbares liefert */
    public suspend fun stationsIn(area: SearchArea): StationSnapshot

    /**
     * Alles, was ein amtliches Register im Gebiet kennt, ohne Live-Status. Darf Stationen enthalten, die
     * auch [stationsIn] liefert, und ein kleineres Gebiet abdecken. Ändert sich selten, die Quelle hält es vor.
     *
     * @throws StationSourceException wenn das Register gerade nicht erreichbar ist
     */
    public suspend fun registeredIn(area: SearchArea): List<Station> = emptyList()
}

/** Momentaufnahme der gemeldeten Stationen. */
public data class StationSnapshot(
    /** So, wie die Quelle sie liefert; mehrere Einträge können dieselbe Station meinen. */
    val stations: List<Station>,
    /** Tatsächlich abgedecktes Gebiet. Kann kleiner sein als angefragt. */
    val coveredArea: SearchArea,
    val takenAt: Instant,
)

public class StationSourceException(
    public val reason: Reason,
    cause: Throwable? = null,
) : Exception("Stationsquelle: $reason", cause) {
    public enum class Reason { UNREACHABLE, RATE_LIMITED, UNUSABLE_ANSWER }
}
