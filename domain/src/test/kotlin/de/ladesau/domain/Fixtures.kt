package de.ladesau.domain

import de.ladesau.domain.model.*
import java.time.Instant

internal val NOW: Instant = Instant.parse("2026-12-26T12:00:00Z")
internal val HOME = GeoPoint(53.14, 8.21)

internal fun minutesAgo(minutes: Long): Instant = NOW.minusSeconds(minutes * 60)

internal fun point(
    id: String,
    state: PointState = PointState.Free,
    since: Instant? = null,
    kilowatts: Int = 150,
    plug: PlugType = PlugType.CCS,
) = ChargePoint(EvseId.of(id), listOf(Connector(plug, Power.kilowatts(kilowatts))), StatusReport(state, since))

/** [metersNorth] ab [HOME]. */
internal fun station(id: String, vararg points: ChargePoint, operator: String = "EWE Go", metersNorth: Double = 0.0) =
    Station(
        StationId(id), Operator(operator), Address("Weg 1", "26121", "Oldenburg"),
        GeoPoint(HOME.latitude + metersNorth / 111_195.0, HOME.longitude), points.toList(),
    )

internal val CHARGING = PointState.Occupied(OccupiedReason.CHARGING)
