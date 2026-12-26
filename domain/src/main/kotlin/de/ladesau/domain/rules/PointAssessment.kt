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

    /** Belegt, egal ob üblich oder auffällig lange. */
    public sealed interface Occupied : PointAssessment {
        /** Bisherige Belegung, `null` wenn der Beginn nicht gemeldet ist. */
        public val elapsed: Duration?

        public data class Normal(val reason: OccupiedReason, override val elapsed: Duration?) : Occupied

        /**
         * Ladesau: eine Belegung an einem Schnelllader, die deutlich länger dauert, als das Laden dort
         * brauchen sollte. Gemeint ist die Belegung, nicht die Person. Ob noch Strom fließt, ist offen.
         */
        public data class Overstay(override val elapsed: Duration) : Occupied
    }

    public data object OutOfService : PointAssessment

    /** Zustand unbekannt oder unglaubwürdig. Zählt weder als frei noch als belegt. */
    public data class Unclear(val implausiblyOccupiedFor: Duration?) : PointAssessment
}

internal val FAST_CHARGING: Power = Power.kilowatts(50)

/** Ab dieser Leistung sollte das Laden besonders schnell gehen. */
private val VERY_FAST_CHARGING: Power = Power.kilowatts(150)

/** Länger steht an einem Schnelllader praktisch niemand, dann hängt fast sicher die Meldung. */
private val LONGEST_PLAUSIBLE_FAST_CHARGE: Duration = Duration.ofHours(24)

/** Ab wann eine Belegung eine Ladesau ist. `null` heißt nie: An langsamen Punkten wird über Nacht geparkt. */
private fun overstayAfter(power: Power?): Duration? = when {
    power == null || power < FAST_CHARGING -> null
    power < VERY_FAST_CHARGING -> Duration.ofMinutes(90)
    else -> Duration.ofMinutes(60)
}

/** @param isFresh ob die Meldung noch aktuell ist. Aus altem Stand schließen wir auf keine Ladesau. */
public fun ChargePoint.assess(now: Instant, isFresh: Boolean): PointAssessment {
    // Uhren von Handy und Quelle können leicht abweichen, negative Dauern gibt es aber nicht.
    val elapsed = status.since?.let { Duration.between(it, now).coerceAtLeast(Duration.ZERO) }
    return when (val state = status.state) {
        PointState.Free -> PointAssessment.Free
        PointState.OutOfService -> PointAssessment.OutOfService
        PointState.NotReported -> PointAssessment.Unclear(implausiblyOccupiedFor = null)
        is PointState.Occupied -> {
            val limit = overstayAfter(maxPower)
            when {
                limit == null || elapsed == null -> PointAssessment.Occupied.Normal(state.reason, elapsed)
                elapsed > LONGEST_PLAUSIBLE_FAST_CHARGE -> PointAssessment.Unclear(implausiblyOccupiedFor = elapsed)
                elapsed >= limit && isFresh && state.reason != OccupiedReason.RESERVED -> PointAssessment.Occupied.Overstay(elapsed)
                else -> PointAssessment.Occupied.Normal(state.reason, elapsed)
            }
        }
    }
}
