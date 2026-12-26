package de.ladesau.domain.rules

/** Empfehlung: unser **Urteil**, was du jetzt tun solltest. Später kommt „Warten" dazu. */
public sealed interface Recommendation {
    public val station: NearbyStation

    /** Dort ist ein passender Platz frei. */
    public data class DriveThere(override val station: NearbyStation) : Recommendation
}

/** Nächstgelegene Station mit freiem passendem Platz. Erwartet Stationen mit bekanntem Status nach Entfernung sortiert. */
internal fun recommend(byDistance: List<NearbyStation>): Recommendation? =
    byDistance.firstOrNull { it.availability.free > 0 }?.let(Recommendation::DriveThere)
