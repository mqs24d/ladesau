package de.ladesau.domain.rules

import de.ladesau.domain.*
import de.ladesau.domain.model.*
import de.ladesau.domain.port.StationSnapshot
import org.junit.Assert.*
import org.junit.Test

class RegisterSupplementTest {
    private val area = SearchArea(HOME, Distance(5_000.0))
    private fun registered(id: String, metersNorth: Double, kilowatts: Int = 150, street: String = "Allee 7") =
        station(id, point(id, PointState.NotReported, kilowatts = kilowatts), operator = "Pfalzwerke AG", metersNorth = metersNorth)
            .copy(address = Address(street, "26121", "Oldenburg"))

    private fun missing(registered: Station, vararg live: Station) =
        RegisterSupplement.missing(listOf(registered), StationSnapshot(live.toList(), area, NOW)).isNotEmpty()

    private val live = station("live", point("L"))

    @Test fun `ergänzt, was live nicht in der Nähe steht`() {
        assertTrue(missing(registered("R", 60.0), live))
        assertTrue(missing(registered("R", 60.0)))
    }

    @Test fun `Säule am selben Ort ist dieselbe, auch unter anderem Betreibernamen`() {
        assertFalse(missing(registered("R", 40.0), live))
    }

    @Test fun `gleiche Kennung ist dieselbe Säule, egal wie weit die Koordinaten abweichen`() {
        assertFalse(missing(registered("L", 1_000.0), live))
    }

    @Test fun `gleiche Adresse gilt auch bei größerem Abstand und anderer Schreibweise`() {
        val main = live.copy(address = Address("Lange Straße 5", "26121", "Oldenburg"))
        assertFalse(missing(registered("R", 200.0, street = "Lange Str. 5"), main))
        assertTrue(missing(registered("R", 200.0, street = "Lange Str. 6"), main))
        assertTrue(missing(registered("R", 300.0, street = "Lange Str. 5"), main))
        val vague = main.copy(address = Address("Lange Straße", "26121", "Oldenburg"))
        assertTrue("Ohne Hausnummer zu ungenau", missing(registered("R", 200.0, street = "Lange Straße"), vague))
    }

    @Test fun `langsame Säule verdeckt den Schnelllader daneben nicht`() {
        val slow = station("live", point("L", kilowatts = 22))
        assertTrue(missing(registered("R", 10.0), slow))
        assertFalse(missing(registered("R", 10.0, kilowatts = 11), slow))
    }

    @Test fun `am Rand des Live-Gebiets wird nicht geraten`() {
        assertTrue(missing(registered("R", 4_700.0)))
        assertFalse(missing(registered("R", 4_800.0)))
    }
}
