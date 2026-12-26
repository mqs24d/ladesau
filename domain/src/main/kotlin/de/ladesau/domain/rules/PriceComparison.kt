package de.ladesau.domain.rules

import de.ladesau.domain.model.ChargePoint
import de.ladesau.domain.model.ChargingPrice
import de.ladesau.domain.model.Tariff
import java.time.LocalDate

/** Was ein bestimmter Tarif an einem bestimmten Ladepunkt kostet. */
public data class TariffPrice(
    val tariff: Tariff,
    val price: ChargingPrice,
    /** Fremde Säule: Der Preis gilt nur, falls sie Partner des Tarifanbieters ist. Das melden die Daten nicht. */
    val onlyIfPartner: Boolean,
    val maybeOutdated: Boolean,
)

/** Deine Tarife an einem Ladepunkt, verglichen nach dem Preis je kWh. */
public data class PriceComparison(
    /** Der günstigste Preis samt Tarif, `null` heißt „Preis unbekannt". */
    val cheapest: TariffPrice?,
    /** Könnten günstiger sein als [cheapest]: Ihre Spanne reicht tiefer, oder sie gelten nur, falls Partner. */
    val maybeCheaper: List<TariffPrice>,
) {
    public companion object {
        /**
         * Ein sicher geltender Preis geht vor einem, der nur „falls Partner" gilt. Danach zählt die Obergrenze,
         * denn nur sie ist bei einer Spanne verlässlich. Grundgebühr und Zeitgebühr fließen nicht ein:
         * Wie oft und wie lange du lädst, weiß hier niemand.
         */
        public fun of(point: ChargePoint, tariffs: Collection<Tariff>, today: LocalDate): PriceComparison {
            val ranked = tariffs.mapNotNull { it.priceAt(point, today) }.sortedWith(
                compareBy({ it.onlyIfPartner }, { it.price.perKwh.highest }, { it.price.perKwh.lowest }, { it.tariff.id.value }),
            )
            val cheapest = ranked.firstOrNull() ?: return PriceComparison(null, emptyList())
            return PriceComparison(
                cheapest = cheapest,
                maybeCheaper = ranked.drop(1).filter { it.price.perKwh.lowest < cheapest.price.perKwh.highest },
            )
        }
    }
}

/** `null`, wenn der Preis unbekannt ist, auch weil sich der Betreiber nicht aus der Kennung ergibt. */
private fun Tariff.priceAt(point: ChargePoint, today: LocalDate): TariffPrice? {
    val operatorId = point.id.operatorId ?: return null
    val isOwn = operatorId in provider.operatorIds
    val price = (if (isOwn) ownPrice else partnerPrice) ?: return null
    return TariffPrice(this, price, onlyIfPartner = !isOwn, maybeOutdated = check.isOutdated(today))
}
