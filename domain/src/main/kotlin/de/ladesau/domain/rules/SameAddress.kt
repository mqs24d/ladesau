package de.ladesau.domain.rules

import de.ladesau.domain.model.Address
import de.ladesau.domain.model.Distance

/** Wann zwei Einträge dieselbe Adresse meinen, auch wenn Quellen sie verschieden schreiben. */
internal object SameAddress {
    /** So weit streuen die Koordinaten von Säulen mit gleicher Adresse, etwa auf großen Parkplätzen. */
    val REACH: Distance = Distance(250.0)

    /** Zum Vergleichen. `null`, wenn Hausnummer oder Postleitzahl fehlt: Das ist zu ungenau. */
    fun keyOf(address: Address): String? {
        if (address.postalCode.isBlank() || address.street.none(Char::isDigit)) return null
        return address.postalCode + address.street.lowercase().replace(STREET, "str").filter(Char::isLetterOrDigit)
    }

    private val STREET = Regex("stra(ß|ss)e")
}
