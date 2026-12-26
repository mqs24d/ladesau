package de.ladesau.domain.model

/** Betreiberfilter: Nur Stationen dieser Betreiber willst du sehen. Ohne Auswahl siehst du alle. */
public data class OperatorFilter(
    /** Kurznamen ([Operator.shortName]). Groß- und Kleinschreibung zählt nicht, denn Quellen schreiben sie verschieden. */
    val names: Set<String>,
) {
    private val keys = names.mapTo(mutableSetOf(), ::key)

    val isActive: Boolean get() = names.isNotEmpty()

    public fun accepts(operator: Operator): Boolean = !isActive || isChosen(operator.shortName)

    public fun isChosen(name: String): Boolean = key(name) in keys

    public fun choose(name: String, isChosen: Boolean): OperatorFilter {
        val others = names.filterTo(mutableSetOf()) { key(it) != key(name) }
        return OperatorFilter(if (isChosen) others + name else others)
    }

    public companion object {
        public val ALL: OperatorFilter = OperatorFilter(emptySet())

        /** Woran wir denselben Betreiber erkennen. */
        internal fun key(name: String): String = name.lowercase()
    }
}
