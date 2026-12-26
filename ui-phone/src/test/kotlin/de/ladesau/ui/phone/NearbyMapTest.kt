package de.ladesau.ui.phone

import de.ladesau.domain.model.*
import de.ladesau.domain.port.StationSnapshot
import de.ladesau.domain.rules.NearbyOverview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class NearbyMapTest {
    private val home = GeoPoint(53.14, 8.21)
    private val now = Instant.parse("2026-12-26T12:00:00Z")

    private fun overview(vararg states: PointState): NearbyOverview {
        val stations = states.mapIndexed { index, state ->
            Station(
                StationId("s$index"), Operator("Betreiber $index"), Address("Straße $index", "26121", "Oldenburg"),
                GeoPoint(home.latitude + 0.01 * (index + 1), home.longitude),
                listOf(ChargePoint(EvseId.of("s$index"), listOf(Connector(PlugType.CCS, Power.kilowatts(150))), StatusReport(state, now))),
            )
        }
        val area = SearchArea(home, Distance(20_000.0))
        return NearbyOverview.of(StationSnapshot(stations, area, now), home, ChargingNeed.DEFAULT, now)
    }

    @Test fun `die Karte zeigt jede Station der Liste, die Empfehlung zuoberst`() {
        val states = List(9) { if (it == 7) PointState.Free else PointState.OutOfService }
        val overview = overview(*states.toTypedArray())
        val content = mapContent(overview, home)
        assertEquals(overview.stations.map { it.station.id }.toSet(), content.markers.map { it.station }.toSet())
        assertEquals(9, content.markers.size)
        assertEquals("s7", content.markers.first().station.value)
        assertEquals(listOf("s7"), content.markers.filter { it.isRecommended }.map { it.station.value })
    }

    @Test fun `beim Öffnen sind du, die Empfehlung und die nächsten Stationen im Bild`() {
        val states = List(9) { if (it == 7) PointState.Free else PointState.OutOfService }
        val content = mapContent(overview(*states.toTypedArray()), home)
        assertEquals(home, content.focus.first())
        assertTrue(content.markers.first().position in content.focus)
        assertEquals(6, content.focus.size)
    }
}
