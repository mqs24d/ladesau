package de.ladesau.domain.rules

import de.ladesau.domain.model.ChargePoint
import de.ladesau.domain.model.Distance
import de.ladesau.domain.model.EvseId
import de.ladesau.domain.model.PointState
import de.ladesau.domain.model.Station
import java.time.Instant

/**
 * Macht aus gemeldeten Einträgen echte Stationen:
 * gleicher Betreiber und höchstens [SAME_PLACE] entfernt = eine Station, bei gleicher Adresse auch etwas weiter,
 * gleiche EVSE-Kennung = ein Ladepunkt.
 */
public object StationAssembler {
    public val SAME_PLACE: Distance = Distance(50.0)

    public fun assemble(reported: List<Station>): List<Station> =
        reported
            // Feste Reihenfolge, damit Kennung und Adresse zwischen zwei Abrufen nicht springen.
            .sortedBy { it.id.value }
            .groupBy { it.operator }
            .values
            .flatMap(::mergeNeighbours)
            .let(::withUniquePoints)

    private fun mergeNeighbours(sameOperator: List<Station>): List<Station> {
        val merged = mutableListOf<Station>()
        for (station in sameOperator) {
            val index = merged.indexOfFirst { isSameStation(it, station) }
            if (index < 0) {
                merged += station
            } else {
                merged[index] = merged[index].copy(
                    chargePoints = merged[index].chargePoints + station.chargePoints,
                )
            }
        }
        return merged
    }

    private fun isSameStation(a: Station, b: Station): Boolean {
        val distance = a.position.distanceTo(b.position)
        if (distance <= SAME_PLACE) return true
        return distance <= SameAddress.REACH && SameAddress.keyOf(a.address).let { it != null && it == SameAddress.keyOf(b.address) }
    }

    /** Fehlt der Zeitpunkt überall, geht ein gemeldeter Zustand vor „nicht gemeldet". */
    private val LATEST_REPORT = compareBy<ChargePoint>({ it.status.since ?: Instant.MIN }, { it.status.state != PointState.NotReported })

    /** Behält je Ladepunkt nur die jüngste Meldung, auch über Betreibernamen hinweg. */
    private fun withUniquePoints(stations: List<Station>): List<Station> {
        val latest: Map<EvseId, ChargePoint> = stations.flatMap { it.chargePoints }
            .groupBy { it.id }
            .mapValues { (_, reports) -> reports.maxWith(LATEST_REPORT) }
        val placed = mutableSetOf<EvseId>()
        return stations.mapNotNull { station ->
            val points = station.chargePoints.map { it.id }
                .filter(placed::add)
                .map(latest::getValue)
                .sortedBy { it.id.normalized }
            if (points.isEmpty()) null else station.copy(chargePoints = points)
        }
    }
}
