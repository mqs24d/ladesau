package de.ladesau.domain.model

/**
 * Weltweit eindeutige Kennung eines Ladepunkts, z. B. `DE*EWE*E000210S01*01`.
 *
 * Quellen schreiben sie mal mit, mal ohne Sternchen. Verglichen wird deshalb die normalisierte Form.
 */
public class EvseId private constructor(public val normalized: String) {

    /**
     * Wem der Ladepunkt gehört, laut Kennung. `null`, wenn sie nicht nach dem üblichen Muster
     * (Land, Betreiber, „E", Nummer) aufgebaut ist, etwa bei Ersatzkennungen aus dem Ladesäulenregister.
     */
    public val operatorId: OperatorId? get() = PATTERN.matchAt(normalized, 0)?.let { OperatorId(it.groupValues[1]) }

    override fun equals(other: Any?): Boolean = other is EvseId && other.normalized == normalized
    override fun hashCode(): Int = normalized.hashCode()
    override fun toString(): String = normalized

    public companion object {
        private val PATTERN = Regex("([A-Z]{2}[A-Z0-9]{3})E[A-Z0-9]")

        public fun of(raw: String): EvseId {
            val normalized = raw.filter(Char::isLetterOrDigit).uppercase()
            require(normalized.isNotEmpty()) { "Leere EVSE-Kennung" }
            return EvseId(normalized)
        }
    }
}

/** Betreiberkürzel aus der EVSE-Kennung ohne Trennzeichen: Land und Betreiber, z. B. `DEEWE`. */
@JvmInline
public value class OperatorId(public val value: String) {
    init {
        require(FORMAT.matches(value)) { "Ungültiges Betreiberkürzel: $value" }
    }

    private companion object {
        val FORMAT = Regex("[A-Z]{2}[A-Z0-9]{3}")
    }
}
