package de.ladesau.domain.model

/**
 * Weltweit eindeutige Kennung eines Ladepunkts, z. B. `DE*EWE*E000210S01*01`.
 *
 * Quellen schreiben sie mal mit, mal ohne Sternchen. Verglichen wird deshalb die normalisierte Form.
 */
public class EvseId private constructor(public val normalized: String) {

    override fun equals(other: Any?): Boolean = other is EvseId && other.normalized == normalized
    override fun hashCode(): Int = normalized.hashCode()
    override fun toString(): String = normalized

    public companion object {
        public fun of(raw: String): EvseId {
            val normalized = raw.filter(Char::isLetterOrDigit).uppercase()
            require(normalized.isNotEmpty()) { "Leere EVSE-Kennung" }
            return EvseId(normalized)
        }
    }
}
