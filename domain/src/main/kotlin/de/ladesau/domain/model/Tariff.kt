package de.ladesau.domain.model

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Tarif: die Preise, zu denen du mit einem Vertrag lädst. */
public data class Tariff(
    val id: TariffId,
    val name: String,
    val provider: TariffProvider,
    /** Grundgebühr je Monat. Steckt nie im kWh-Preis. */
    val monthlyFee: Money,
    /** Preis an Säulen des Tarifanbieters, `null` wenn unbekannt. */
    val ownPrice: ChargingPrice?,
    /** Preis an fremden Säulen, **falls** sie Partner sind. `null`, wenn unbekannt. */
    val partnerPrice: ChargingPrice?,
    val check: PriceCheck,
)

@JvmInline
public value class TariffId(public val value: String)

/**
 * Tarifanbieter (EMP): Mit ihm hast du den Ladevertrag.
 * Nicht verwechseln mit dem Betreiber ([Operator]), dem die Säule gehört, auch wenn eine Firma beides ist.
 */
public data class TariffProvider(
    val name: String,
    /** Unter diesen Kürzeln betreibt er selbst Säulen. Leer, wenn er keine hat. */
    val operatorIds: Set<OperatorId>,
)

/** Wann und wo die Preise zuletzt beim Anbieter nachgelesen wurden. */
public data class PriceCheck(val on: LocalDate, val sourceUrl: String) {
    /** „Preis evtl. veraltet": Die Prüfung liegt mehr als [MAX_AGE_DAYS] Tage zurück. */
    public fun isOutdated(today: LocalDate): Boolean = ChronoUnit.DAYS.between(on, today) > MAX_AGE_DAYS

    public companion object {
        public const val MAX_AGE_DAYS: Long = 60
    }
}
