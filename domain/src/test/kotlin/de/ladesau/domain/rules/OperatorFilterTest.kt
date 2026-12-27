package de.ladesau.domain.rules

import de.ladesau.domain.model.*
import de.ladesau.domain.port.StationSnapshot
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class OperatorFilterTest {
    private val now = Instant.parse("2026-12-26T12:00:00Z")
    private val home = GeoPoint(53.14, 8.21)

    private fun station(id: String, operator: String, north: Double, kw: Int = 150) = Station(
        StationId(id), Operator(operator), Address("Weg $id", "26121", "Oldenburg"), GeoPoint(home.latitude + north, home.longitude),
        listOf(ChargePoint(EvseId.of(id), listOf(Connector(PlugType.CCS, Power.kilowatts(kw))), StatusReport(PointState.Free, now))),
    )

    private val stations = listOf(
        station("a", "Muster AG", 0.01),
        station("b", "EnBW", 0.02),
        station("c", "ENBW", 0.03),
        station("d", "EnBW", 0.04),
        station("e", "Langsam GmbH", 0.05, kw = 22),
    )

    private fun overview(filter: OperatorFilter) =
        NearbyOverview.of(StationSnapshot(stations, SearchArea(home, Distance(20_000.0)), now), home, Preferences(operatorFilter = filter), now)

    private fun NearbyOverview.ids() = stations.map { it.station.id.value }

    @Test fun `ohne Auswahl bleiben alle Stationen`() {
        assertEquals(listOf("a", "b", "c", "d"), overview(OperatorFilter.ALL).ids())
    }

    @Test fun `gewählt wird der angezeigte Name, egal wie die Quelle ihn schreibt`() {
        assertEquals(listOf("b", "c", "d"), overview(OperatorFilter(setOf("enbw"))).ids())
        assertEquals(listOf("a"), overview(OperatorFilter(setOf("Muster"))).ids())
        assertEquals(listOf("a", "b", "c", "d"), overview(OperatorFilter(setOf("Muster", "EnBW"))).ids())
    }

    @Test fun `empfohlen wird nur, was der Filter zeigt`() {
        assertEquals("a", overview(OperatorFilter.ALL).recommendation?.station?.station?.id?.value)
        assertEquals("b", overview(OperatorFilter(setOf("EnBW"))).recommendation?.station?.station?.id?.value)
        assertNull(overview(OperatorFilter(setOf("Fehlt"))).recommendation)
    }

    @Test fun `zur Wahl stehen auch ausgefilterte Betreiber, aber nur mit passenden Stationen`() {
        val expected = listOf(OperatorInReach("EnBW", 3), OperatorInReach("Muster", 1))
        assertEquals(expected, overview(OperatorFilter.ALL).operators)
        assertEquals(expected, overview(OperatorFilter(setOf("Muster"))).operators)
    }

    @Test fun `abwählen gelingt auch bei anderer Schreibweise`() {
        val filter = OperatorFilter.ALL.choose("ENBW", true).choose("Muster", true)
        assertTrue(filter.isChosen("EnBW"))
        assertEquals(setOf("Muster"), filter.choose("EnBW", false).names)
        assertFalse(filter.choose("EnBW", false).choose("Muster", false).isActive)
    }
}
