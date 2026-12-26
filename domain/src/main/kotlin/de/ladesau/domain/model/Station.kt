package de.ladesau.domain.model

/**
 * Ladestation: ein Ort, an dem **ein** Betreiber Ladepunkte anbietet.
 *
 * Das ist unsere Definition, nicht die der Datenquelle. Manche Quellen melden jede Säule
 * oder jeden Ladepunkt als eigenen Eintrag; [de.ladesau.domain.rules.StationAssembler] fügt sie zusammen.
 */
public data class Station(
    val id: StationId,
    val operator: Operator,
    val address: Address,
    val position: GeoPoint,
    val chargePoints: List<ChargePoint>,
)

@JvmInline
public value class StationId(public val value: String)

/**
 * Betreiber (CPO): Ihm gehört die Säule, er meldet den Status.
 * Nicht verwechseln mit dem Tarifanbieter (EMP), mit dem man den Ladevertrag hat.
 */
public data class Operator(val name: String) {
    /** Name ohne Rechtsform, so wie er überall angezeigt und gefiltert wird. */
    public val shortName: String get() = name.replace(LEGAL_FORM, "").trim().ifEmpty { name }

    private companion object {
        val LEGAL_FORM = Regex("[, ]+(GmbH|AG|SE|Inc\\.?|KG|eG|B\\.?V\\.?|mbH|& Co\\.?)(?=[ ,.]|$).*$")
    }
}

public data class Address(val street: String, val postalCode: String, val city: String)

/** Ladepunkt (EVSE): lädt genau **ein** Auto zur selben Zeit, auch wenn er mehrere Stecker hat. */
public data class ChargePoint(
    val id: EvseId,
    val connectors: List<Connector>,
    val status: StatusReport,
) {
    /** Höchste Leistung über alle Stecker, `null` wenn die Quelle keine Stecker meldet. */
    public val maxPower: Power? get() = connectors.maxOfOrNull { it.maxPower }
}

/** Stecker: die physische Verbindung eines Ladepunkts zum Auto. */
public data class Connector(val plug: PlugType, val maxPower: Power)

public enum class PlugType { CCS, TYPE_2, CHADEMO, OTHER }

@JvmInline
public value class Power(public val watts: Int) : Comparable<Power> {
    override fun compareTo(other: Power): Int = watts.compareTo(other.watts)

    public companion object {
        public fun kilowatts(value: Int): Power = Power(value * 1_000)
    }
}
