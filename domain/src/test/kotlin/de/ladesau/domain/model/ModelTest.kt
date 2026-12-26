package de.ladesau.domain.model

import de.ladesau.domain.point
import org.junit.Assert.*
import org.junit.Test

class ModelTest {
    @Test fun `EVSE-Kennung ist unabhängig von der Schreibweise`() {
        assertEquals(EvseId.of("DE*EWE*E000210S01*01"), EvseId.of("deEWEE000210S0101"))
    }

    @Test fun `Luftlinie Oldenburg nach Bremen stimmt ungefähr`() {
        val distance = GeoPoint(53.1435, 8.2146).distanceTo(GeoPoint(53.0793, 8.8017))
        assertEquals(39_800.0, distance.meters, 500.0)
    }

    @Test fun `Leistung und Stecker müssen am selben Anschluss passen`() {
        val mixed = point("A").copy(
            connectors = listOf(
                Connector(PlugType.TYPE_2, Power.kilowatts(22)),
                Connector(PlugType.CHADEMO, Power.kilowatts(50)),
            ),
        )
        assertFalse(ChargingNeed.DEFAULT.isMetBy(mixed))
        assertTrue(ChargingNeed.DEFAULT.copy(minPower = Power.kilowatts(22)).isMetBy(mixed))
    }
}
