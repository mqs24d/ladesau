package de.ladesau.ui.phone

import de.ladesau.domain.model.*
import de.ladesau.domain.port.StationSnapshot
import de.ladesau.domain.rules.NearbyOverview
import de.ladesau.presentation.NearbyState
import de.ladesau.presentation.SearchState
import de.ladesau.ui.map.MapCamera
import de.ladesau.ui.map.MarkerStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    private fun around(overview: NearbyOverview?) =
        SearchState(place = null, NearbyState(overview = overview, position = home), ownPosition = home)

    @Test fun `die Karte zeigt jede Station der Liste, die Empfehlung zuoberst`() {
        val states = List(9) { if (it == 7) PointState.Free else PointState.OutOfService }
        val overview = overview(*states.toTypedArray())
        val content = mapContent(around(overview))!!
        assertEquals(overview.stations.map { it.station.id }.toSet(), content.markers.map { it.station }.toSet())
        assertEquals(9, content.markers.size)
        assertEquals("s7", content.markers.first().station.value)
        assertEquals(listOf("s7"), content.markers.filter { it.isRecommended }.map { it.station.value })
    }

    @Test fun `Stationen ohne bekannten Status verdecken auf der Karte keine andere`() {
        val content = mapContent(around(overview(PointState.NotReported, PointState.OutOfService, PointState.Free)))!!
        assertEquals(listOf("s2", "s1", "s0"), content.markers.map { it.station.value })
    }

    @Test fun `beim Öffnen sind du, die Empfehlung und die nächsten Stationen im Bild`() {
        val states = List(9) { if (it == 7) PointState.Free else PointState.OutOfService }
        val content = mapContent(around(overview(*states.toTypedArray())))!!
        assertEquals(home, content.focus.first())
        assertTrue(content.markers.first().position in content.focus)
        assertEquals(6, content.focus.size)
    }

    @Test fun `die hervorgehobene Station liegt zuoberst, auch ohne bekannten Status`() {
        val overview = overview(PointState.Free, PointState.NotReported, PointState.OutOfService)
        val unknown = overview.stations.single { it.station.id.value == "s1" }
        val content = mapContent(around(overview), unknown)!!
        assertEquals(listOf("s1", "s0", "s2"), content.markers.map { it.station.value })
        assertEquals(listOf("s1"), content.markers.filter { it.isHighlighted }.map { it.station.value })
        assertEquals(MarkerStatus.UNKNOWN, content.markers.first().status)
        assertTrue("Empfohlen bleibt die andere", content.markers[1].isRecommended)
    }

    @Test fun `die Hervorhebung zeigt nach einer Aktualisierung den neuen Status`() {
        val before = overview(PointState.OutOfService).stations.single()
        val marker = mapContent(around(overview(PointState.Free)), before)!!.markers.single()
        assertTrue(marker.isHighlighted)
        assertEquals(MarkerStatus.FREE, marker.status)
    }

    @Test fun `fehlt die hervorgehobene Station in neuen Daten, bleibt sie ohne Status stehen`() {
        val gone = overview(PointState.OutOfService, PointState.Free).stations.single { it.station.id.value == "s1" }
        val content = mapContent(around(overview(PointState.OutOfService)), gone)!!
        assertEquals(listOf("s1", "s0"), content.markers.map { it.station.value })
        assertTrue(content.markers.first().isHighlighted)
        assertEquals("Der alte Status gilt nicht mehr", MarkerStatus.UNKNOWN, content.markers.first().status)
    }

    @Test fun `die Hervorhebung geht auch am Suchort`() {
        val place = GeoPoint(52.27, 8.05)
        val overview = overview(PointState.Free)
        val content = mapContent(SearchState(place, NearbyState(overview = overview), ownPosition = home), overview.stations.single())!!
        assertEquals(place, content.searchPlace)
        assertTrue(content.markers.single().isHighlighted)
    }

    @Test fun `ohne Hervorhebung ist keine Station hervorgehoben`() {
        assertTrue(mapContent(around(overview(PointState.Free, PointState.NotReported)))!!.markers.none { it.isHighlighted })
    }

    @Test fun `Hier suchen kommt nur, wenn du die Karte selbst verschoben hast`() {
        val far = MapCamera(52.27, 8.05, 12.0, isByHand = true)
        assertTrue(offersSearch(around(overview(PointState.Free)), far))
        assertFalse(offersSearch(around(overview(PointState.Free)), far.copy(isByHand = false)))
        assertFalse(offersSearch(around(overview(PointState.Free)), MapCamera(home.latitude, home.longitude, 12.0, isByHand = true)))
    }

    @Test fun `am Suchort bleibt die Karte stehen, während noch nichts gefunden ist`() {
        val place = GeoPoint(52.27, 8.05)
        val content = mapContent(SearchState(place, NearbyState(), ownPosition = home))!!
        assertEquals(place, content.searchPlace)
        assertEquals(home, content.ownPosition)
        assertEquals(listOf(place), content.focus)
        assertTrue(content.markers.isEmpty())
        assertNull(mapContent(around(overview = null)))
    }
}
