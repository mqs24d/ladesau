package de.ladesau.domain.model

/**
 * Bevorzugte Betreiber: Ist bei ihnen etwas frei, sollen sie zuerst empfohlen werden.
 * Anders als der [OperatorFilter] blenden sie niemanden aus.
 */
public data class PreferredOperators(
    /** Kurznamen ([Operator.shortName]). */
    val names: Set<String>,
) {
    private val chosen = OperatorNames(names)

    public operator fun contains(operator: Operator): Boolean = isChosen(operator.shortName)

    public fun isChosen(name: String): Boolean = name in chosen

    public fun choose(name: String, isChosen: Boolean): PreferredOperators = PreferredOperators(chosen.with(name, isChosen))

    public companion object {
        public val NONE: PreferredOperators = PreferredOperators(emptySet())
    }
}
