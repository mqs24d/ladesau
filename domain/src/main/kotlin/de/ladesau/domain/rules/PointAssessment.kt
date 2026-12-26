package de.ladesau.domain.rules

import de.ladesau.domain.model.ChargePoint
import de.ladesau.domain.model.OccupiedReason
import de.ladesau.domain.model.PointState
import de.ladesau.domain.model.Power
import java.time.Duration
import java.time.Instant

/** Wie wir eine Statusmeldung **einschätzen**, bezogen auf einen Zeitpunkt. */
public sealed interface PointAssessment {
    public data object Free : PointAssessment

    /** [elapsed] ist die bisherige Belegung, `null` wenn der Beginn nicht gemeldet ist. */
    public data class Occupied(val reason: OccupiedReason, val elapsed: Duration?) : PointAssessment

    public data object OutOfService : PointAssessment

    /** Zustand unbekannt oder unglaubwürdig. Zählt weder als frei noch als belegt. */
    public data class Unclear(val implausiblyOccupiedFor: Duration?) : PointAssessment
}

internal val FAST_CHARGING: Power = Power.kilowatts(50)

/** Länger lädt an einem Schnelllader praktisch niemand. An langsamen Punkten wird über Nacht geparkt. */
private val LONGEST_PLAUSIBLE_FAST_CHARGE: Duration = Duration.ofHours(4)

public fun ChargePoint.assess(now: Instant): PointAssessment {
    // Uhren von Handy und Quelle können leicht abweichen, negative Dauern gibt es aber nicht.
    val elapsed = status.since?.let { Duration.between(it, now).coerceAtLeast(Duration.ZERO) }
    return when (val state = status.state) {
        PointState.Free -> PointAssessment.Free
        PointState.OutOfService -> PointAssessment.OutOfService
        PointState.NotReported -> PointAssessment.Unclear(implausiblyOccupiedFor = null)
        is PointState.Occupied -> {
            val isFast = maxPower?.let { it >= FAST_CHARGING } ?: false
            if (isFast && elapsed != null && elapsed > LONGEST_PLAUSIBLE_FAST_CHARGE) {
                PointAssessment.Unclear(implausiblyOccupiedFor = elapsed)
            } else {
                PointAssessment.Occupied(state.reason, elapsed)
            }
        }
    }
}
