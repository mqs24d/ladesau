package de.ladesau.domain.rules

import de.ladesau.domain.model.ChargePoint
import de.ladesau.domain.model.ChargingNeed
import de.ladesau.domain.model.Distance
import de.ladesau.domain.model.GeoPoint
import de.ladesau.domain.model.OperatorFilter
import de.ladesau.domain.model.Power
import de.ladesau.domain.model.PreferredOperators
import de.ladesau.domain.model.SearchArea
import de.ladesau.domain.model.Station
import de.ladesau.domain.port.StationSnapshot
import java.time.Duration
import java.time.Instant

/**
 * Lage im Umkreis: passende Stationen nach Entfernung, auch solche ohne bekannten Status,
 * dazu höchstens eine Empfehlung.
 */
public data class NearbyOverview(
    val stations: List<NearbyStation>,
    val recommendation: Recommendation?,
    val coveredArea: SearchArea,
    val takenAt: Instant,
    /** Danach ist entschieden, welche Ladepunkte passen. */
    val need: ChargingNeed,
    val operatorFilter: OperatorFilter,
    /** Alle Betreiber mit passenden Stationen, auch die gerade ausgefilterten: Daraus wählst du. */
    val operators: List<OperatorInReach>,
    val preferredOperators: PreferredOperators,
) {
    /** Die Empfehlung, wenn nur ein Teil der Stationen in Frage kommt, etwa weil andere schon hinter dir liegen. */
    public fun recommendationAmong(isEligible: (NearbyStation) -> Boolean): Recommendation? =
        if (recommendation == null) null else recommend(stations.filter(isEligible), preferredOperators)

    public companion object {
        /** Auf älteren Stand gründen wir keine Empfehlung und keine Ladesau mehr. */
        public val MAX_AGE_FOR_ADVICE: Duration = Duration.ofMinutes(5)

        public fun of(
            snapshot: StationSnapshot,
            position: GeoPoint,
            need: ChargingNeed,
            now: Instant,
            operatorFilter: OperatorFilter = OperatorFilter.ALL,
            preferredOperators: PreferredOperators = PreferredOperators.NONE,
        ): NearbyOverview {
            val isFresh = Duration.between(snapshot.takenAt, now) <= MAX_AGE_FOR_ADVICE
            val suitable = StationAssembler.assemble(snapshot.stations)
                .mapNotNull { NearbyStation.of(it, position, need, now, isFresh) }
            val stations = suitable
                .filter { operatorFilter.accepts(it.station.operator) }
                .sortedBy { it.distance }
            return NearbyOverview(
                stations = stations,
                recommendation = if (isFresh) recommend(stations, preferredOperators) else null,
                coveredArea = snapshot.coveredArea,
                takenAt = snapshot.takenAt,
                need = need,
                operatorFilter = operatorFilter,
                operators = OperatorInReach.of(suitable),
                preferredOperators = preferredOperators,
            )
        }
    }
}

/** Eine Station aus deiner Sicht: Entfernung und nur die für dich passenden Ladepunkte. */
public data class NearbyStation(
    val station: Station,
    val distance: Distance,
    val points: List<AssessedPoint>,
) {
    val availability: Availability = Availability.of(points.map { it.assessment })
    val maxPower: Power = points.maxOf { it.power }

    /** Dauer der längsten Ladesau, wenn sie stört: Solange ein passender Platz frei ist, `null`. */
    val longestOverstay: Duration? =
        if (availability.free > 0) null else points.mapNotNull { (it.assessment as? PointAssessment.Occupied.Overstay)?.elapsed }.maxOrNull()

    /** Dieselbe Station, wenn wir nichts mehr von ihr hören: Was zuletzt gemeldet war, gilt nicht mehr. */
    public fun withUnknownStatus(): NearbyStation =
        copy(points = points.map { it.copy(assessment = PointAssessment.Unclear(implausiblyOccupiedFor = null)) })

    public companion object {
        /** `null`, wenn die Station keinen passenden Ladepunkt hat. */
        public fun of(station: Station, position: GeoPoint, need: ChargingNeed, now: Instant, isFresh: Boolean): NearbyStation? {
            val points = station.chargePoints.mapNotNull { point ->
                need.powerAt(point)?.let { AssessedPoint(point, point.assess(now, isFresh), it) }
            }
            if (points.isEmpty()) return null
            return NearbyStation(
                station = station,
                distance = position.distanceTo(station.position),
                points = points,
            )
        }
    }
}

public data class AssessedPoint(
    val point: ChargePoint,
    val assessment: PointAssessment,
    /** Höchste Leistung über die Stecker, die du nutzen kannst. */
    val power: Power,
)

/** Belegung einer Station, gezählt über passende Ladepunkte. */
public data class Availability(val free: Int, val occupied: Int, val outOfService: Int, val unclear: Int) {
    val total: Int get() = free + occupied + outOfService + unclear

    /** Wir wissen von mindestens einem Ladepunkt, was mit ihm ist. */
    val isKnown: Boolean get() = unclear < total

    public companion object {
        public fun of(assessments: List<PointAssessment>): Availability = Availability(
            free = assessments.count { it is PointAssessment.Free },
            occupied = assessments.count { it is PointAssessment.Occupied },
            outOfService = assessments.count { it is PointAssessment.OutOfService },
            unclear = assessments.count { it is PointAssessment.Unclear },
        )
    }
}
