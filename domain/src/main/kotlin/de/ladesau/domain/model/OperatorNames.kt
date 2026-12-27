package de.ladesau.domain.model

/**
 * Betreiber, die du nach ihrem Kurznamen ([Operator.shortName]) gewählt hast.
 * Groß- und Kleinschreibung zählt nicht, denn Quellen schreiben sie verschieden.
 */
internal class OperatorNames(private val names: Set<String>) {
    private val keys = names.mapTo(mutableSetOf(), ::key)

    operator fun contains(name: String): Boolean = key(name) in keys

    fun with(name: String, isChosen: Boolean): Set<String> {
        val others = names.filterTo(mutableSetOf()) { key(it) != key(name) }
        return if (isChosen) others + name else others
    }

    companion object {
        /** Woran wir denselben Betreiber erkennen. */
        fun key(name: String): String = name.lowercase()
    }
}
