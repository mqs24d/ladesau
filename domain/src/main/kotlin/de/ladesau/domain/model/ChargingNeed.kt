package de.ladesau.domain.model

/** Ladebedarf: Was muss ein Ladepunkt können, damit er für dich **passend** ist? */
public data class ChargingNeed(
    val minPower: Power,
    /** Stecker, die dein Auto nutzen kann. */
    val plugs: Set<PlugType>,
) {
    public fun isMetBy(point: ChargePoint): Boolean = powerAt(point) != null

    /**
     * Die höchste Leistung, die du dort nutzen kannst, `null` wenn der Ladepunkt nicht passt.
     * Leistung und Stecker müssen am selben Anschluss zusammenkommen, andere Stecker zählen nicht.
     */
    public fun powerAt(point: ChargePoint): Power? =
        point.connectors.filter { it.plug in plugs && it.maxPower >= minPower }.maxOfOrNull { it.maxPower }

    public companion object {
        /** Schnellladen mit den in Europa üblichen Steckern. */
        public val DEFAULT: ChargingNeed =
            ChargingNeed(minPower = Power.kilowatts(50), plugs = setOf(PlugType.CCS, PlugType.TYPE_2))
    }
}
