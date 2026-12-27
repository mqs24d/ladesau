package de.ladesau.domain.rules

import de.ladesau.domain.model.Distance
import de.ladesau.domain.model.PreferredOperators

/** Empfehlung: unser **Urteil**, was du jetzt tun solltest. Später kommt „Warten" dazu. */
public sealed interface Recommendation {
    public val station: NearbyStation

    /** Dort ist ein passender Platz frei. */
    public data class DriveThere(override val station: NearbyStation) : Recommendation

    public companion object {
        /** So viel weiter als die nächste freie Station darf eine bevorzugte höchstens entfernt sein (Luftlinie). */
        public val MAX_DETOUR: Distance = Distance(5_000.0)
    }
}

/**
 * Nächstgelegene Station mit freiem passendem Platz. Hat innerhalb von [Recommendation.MAX_DETOUR] darüber hinaus
 * auch ein bevorzugter Betreiber etwas frei, geht dessen nächste Station vor. Erwartet Stationen nach Entfernung sortiert.
 */
internal fun recommend(byDistance: List<NearbyStation>, preferred: PreferredOperators): Recommendation? {
    val free = byDistance.filter { it.availability.free > 0 }
    val nearest = free.firstOrNull() ?: return null
    val nearestPreferred = free.firstOrNull { it.station.operator in preferred }
        ?.takeIf { it.distance.meters - nearest.distance.meters <= Recommendation.MAX_DETOUR.meters }
    return Recommendation.DriveThere(nearestPreferred ?: nearest)
}
