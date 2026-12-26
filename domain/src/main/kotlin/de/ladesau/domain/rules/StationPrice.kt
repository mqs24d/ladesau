package de.ladesau.domain.rules

import de.ladesau.domain.model.Tariff
import java.time.LocalDate

/** Was deine Tarife an einer Station kosten. */
public data class StationPrice(
    /** Je passendem Ladepunkt einer, in der Reihenfolge von [NearbyStation.points]. */
    val points: List<PriceComparison>,
) {
    /** Der Vergleich, der für alle passenden Ladepunkte gilt. `null`, wenn sie sich unterscheiden. */
    val uniform: PriceComparison? = points.distinct().singleOrNull()

    public companion object {
        /** `null` ohne Tarife: Dann ist der Preis nicht unbekannt, sondern nicht gefragt. */
        public fun of(station: NearbyStation, tariffs: Collection<Tariff>, today: LocalDate): StationPrice? =
            if (tariffs.isEmpty()) null else StationPrice(station.points.map { PriceComparison.of(it.point, tariffs, today) })
    }
}
