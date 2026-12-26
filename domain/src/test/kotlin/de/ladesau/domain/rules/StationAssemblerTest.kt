package de.ladesau.domain.rules

import de.ladesau.domain.*
import de.ladesau.domain.model.PointState
import org.junit.Assert.assertEquals
import org.junit.Test

class StationAssemblerTest {
    @Test fun `Einträge desselben Betreibers am selben Ort werden eine Station`() {
        val result = StationAssembler.assemble(listOf(station("2", point("B"), metersNorth = 20.0), station("1", point("A"))))
        assertEquals(listOf("A", "B"), result.single().chargePoints.map { it.id.normalized })
        assertEquals("1", result.single().id.value)
    }

    @Test fun `andere Betreiber und entfernte Orte bleiben getrennt`() {
        val result = StationAssembler.assemble(
            listOf(
                station("1", point("A")),
                station("2", point("B"), operator = "EnBW"),
                station("3", point("C"), metersNorth = 200.0),
            ),
        )
        assertEquals(3, result.size)
    }

    @Test fun `doppelt gemeldeter Ladepunkt zählt einmal mit der jüngsten Meldung`() {
        val result = StationAssembler.assemble(
            listOf(
                station("1", point("DE*EWE*E1", PointState.Free, minutesAgo(60))),
                station("2", point("DEEWEE1", CHARGING, minutesAgo(5)), operator = "EWE Go GmbH"),
            ),
        )
        assertEquals(CHARGING, result.single().chargePoints.single().status.state)
    }
}
