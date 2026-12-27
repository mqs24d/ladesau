package de.ladesau.domain.model

/** Betreiberfilter: Nur Stationen dieser Betreiber willst du sehen. Ohne Auswahl siehst du alle. */
public data class OperatorFilter(
    /** Kurznamen ([Operator.shortName]). */
    val names: Set<String>,
) {
    private val chosen = OperatorNames(names)

    val isActive: Boolean get() = names.isNotEmpty()

    public fun accepts(operator: Operator): Boolean = !isActive || isChosen(operator.shortName)

    public fun isChosen(name: String): Boolean = name in chosen

    public fun choose(name: String, isChosen: Boolean): OperatorFilter = OperatorFilter(chosen.with(name, isChosen))

    public companion object {
        public val ALL: OperatorFilter = OperatorFilter(emptySet())
    }
}
