package de.ladesau.domain.model

/** Ladebedarf: Was muss ein Ladepunkt können, damit er für dich **passend** ist? */
public data class ChargingNeed(
    val minPower: Power,
    /** Stecker, die dein Auto nutzen kann. */
    val plugs: Set<PlugType>,
) {
    /** Leistung und Stecker müssen am selben Anschluss zusammenkommen. */
    public fun isMetBy(point: ChargePoint): Boolean =
        point.connectors.any { it.plug in plugs && it.maxPower >= minPower }

    public companion object {
        /** Schnellladen mit den in Europa üblichen Steckern. */
        public val DEFAULT: ChargingNeed =
            ChargingNeed(minPower = Power.kilowatts(50), plugs = setOf(PlugType.CCS, PlugType.TYPE_2))
    }
}
