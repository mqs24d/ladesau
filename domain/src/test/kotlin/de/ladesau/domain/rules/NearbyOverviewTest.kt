package de.ladesau.domain.rules

import de.ladesau.domain.*
import de.ladesau.domain.model.*
import de.ladesau.domain.port.StationSnapshot
import org.junit.Assert.*
import org.junit.Test
import java.time.Duration
import java.time.Instant

class NearbyOverviewTest {
    private fun overview(vararg stations: Station, takenAt: Instant = NOW) = NearbyOverview.of(
        StationSnapshot(stations.toList(), SearchArea(HOME, Distance(10_000.0)), takenAt), HOME, ChargingNeed.DEFAULT, NOW,
    )

    @Test fun `empfiehlt die nächste Station mit freiem Platz, nicht die nächste überhaupt`() {
        val result = overview(
            station("weit", point("C"), metersNorth = 5_000.0),
            station("voll", point("A", CHARGING, minutesAgo(10)), metersNorth = 500.0),
            station("frei", point("B"), metersNorth = 2_000.0),
        )
        assertEquals(listOf("voll", "frei", "weit"), result.stations.map { it.station.id.value })
        assertEquals("frei", result.recommendation?.station?.station?.id?.value)
    }

    @Test fun `ein freier langsamer Punkt zählt beim Schnellladen nicht`() {
        val result = overview(station("1", point("A", CHARGING, minutesAgo(5)), point("B", kilowatts = 22, plug = PlugType.TYPE_2)))
        assertEquals(Availability(free = 0, occupied = 1, outOfService = 0, unclear = 0), result.stations.single().availability)
        assertNull(result.recommendation)
    }

    @Test fun `alter Stand führt zu keiner Empfehlung`() {
        assertNotNull(overview(station("1", point("A")), takenAt = minutesAgo(5)).recommendation)
        assertNull(overview(station("1", point("A")), takenAt = minutesAgo(6)).recommendation)
    }

    @Test fun `eine Ladesau zählt als belegt und stört nur, wenn nichts Passendes frei ist`() {
        val blocked = overview(station("1", point("A", CHARGING, minutesAgo(70)), point("B", CHARGING, minutesAgo(110)))).stations.single()
        assertEquals(Availability(free = 0, occupied = 2, outOfService = 0, unclear = 0), blocked.availability)
        assertEquals("die längste", Duration.ofMinutes(110), blocked.longestOverstay)

        val open = overview(station("1", point("A", CHARGING, minutesAgo(70)), point("B"))).stations.single()
        assertNull(open.longestOverstay)
        assertTrue("am Ladepunkt bleibt sie", open.points.any { it.assessment is PointAssessment.Occupied.Overstay })

        val onlySlowFree = overview(
            station("1", point("A", CHARGING, minutesAgo(70)), point("B", kilowatts = 22, plug = PlugType.TYPE_2)),
        ).stations.single()
        assertEquals("ein freier langsamer Punkt hilft dir nicht", Duration.ofMinutes(70), onlySlowFree.longestOverstay)
    }

    @Test fun `aus altem Stand wird keine Ladesau`() {
        val point = point("A", CHARGING, minutesAgo(70))
        assertNotNull(overview(station("1", point), takenAt = minutesAgo(5)).stations.single().longestOverstay)
        val old = overview(station("1", point), takenAt = minutesAgo(6)).stations.single()
        assertNull(old.longestOverstay)
        assertEquals(PointAssessment.Occupied.Normal(OccupiedReason.CHARGING, Duration.ofMinutes(70)), old.points.single().assessment)
    }

    @Test fun `ohne bekannten Status nach Entfernung eingeordnet und nie empfohlen`() {
        val result = overview(
            station("register nah", point("A", PointState.NotReported), operator = "Pfalzwerke AG", metersNorth = 100.0),
            station("register weit", point("B", PointState.NotReported), operator = "Pfalzwerke AG", metersNorth = 1_500.0),
            station("defekt", point("C", PointState.OutOfService), metersNorth = 2_000.0),
            station("voll", point("D", CHARGING, minutesAgo(5)), metersNorth = 1_000.0),
        )
        assertEquals(listOf("register nah", "voll", "register weit", "defekt"), result.stations.map { it.station.id.value })
        assertNull(result.recommendation)
    }

    @Test fun `die Leistung zählt nur über Stecker, die du nutzen kannst`() {
        val both = point("A", kilowatts = 50).let {
            it.copy(connectors = it.connectors + Connector(PlugType.CHADEMO, Power.kilowatts(100)))
        }
        val nearby = NearbyStation.of(station("1", both), HOME, ChargingNeed.DEFAULT, NOW, isFresh = true)!!
        assertEquals(Power.kilowatts(50), nearby.maxPower)
    }

    @Test fun `ohne Nachricht von der Station gilt kein früherer Status mehr`() {
        val nearby = NearbyStation.of(station("1", point("A"), point("B", CHARGING, minutesAgo(100))), HOME, ChargingNeed.DEFAULT, NOW, isFresh = true)!!
        val unknown = nearby.withUnknownStatus()
        assertEquals(Availability(free = 0, occupied = 0, outOfService = 0, unclear = 2), unknown.availability)
        assertNull(unknown.longestOverstay)
        assertEquals(nearby.maxPower, unknown.maxPower)
    }
}
