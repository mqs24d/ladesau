package de.ladesau.domain.model

import java.time.Duration

/** Geldbetrag in ganzen Euro-Cent, immer brutto. Bewusst keine Gleitkommazahl. */
@JvmInline
public value class Money(public val cents: Int) : Comparable<Money> {
    init {
        require(cents >= 0) { "Negativer Betrag" }
    }

    override fun compareTo(other: Money): Int = cents.compareTo(other.cents)

    public companion object {
        public val ZERO: Money = Money(0)
    }
}

/** Was das Laden an einem Ladepunkt kostet: Strom und, falls vorhanden, eine Zeitgebühr. */
public data class ChargingPrice(
    val perKwh: PriceRange,
    /** `null`, wenn der Anbieter keine erhebt. */
    val timeFee: TimeFee?,
)

/** Preis je kWh. Eine Spanne, wenn der Anbieter nur Grenzen nennt; der genaue Preis ist dann nicht bekannt. */
public data class PriceRange(val lowest: Money, val highest: Money) {
    init {
        require(lowest <= highest) { "Spanne verkehrt herum" }
    }

    val isExact: Boolean get() = lowest == highest

    public companion object {
        public fun exactly(price: Money): PriceRange = PriceRange(price, price)
    }
}

/** Zeitgebühr, oft „Blockiergebühr": fällt an, wenn das Auto länger als [after] an der Säule steht. */
public data class TimeFee(
    val after: Duration,
    val perMinute: Money,
    /** Höchstbetrag je Ladevorgang, `null` wenn es keinen gibt. */
    val atMost: Money?,
) {
    init {
        require(!after.isNegative) { "Negative Dauer" }
    }

    /** Gebühr für die gesamte Standzeit [stay]. Angefangene Minuten zählen voll. */
    public fun amountFor(stay: Duration): Money {
        val charged = stay - after
        if (charged.isNegative || charged.isZero) return Money.ZERO
        val minutes = charged.plusMinutes(1).minusNanos(1).toMinutes()
        val cents = minutes * perMinute.cents
        return Money(cents.coerceAtMost((atMost?.cents ?: Int.MAX_VALUE).toLong()).toInt())
    }
}
