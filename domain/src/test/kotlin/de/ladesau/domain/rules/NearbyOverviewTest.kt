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

    @Test fun `tagelang belegter Schnelllader ist unklar, langsamer Punkt nicht`() {
        val since = NOW.minus(Duration.ofHours(9))
        assertEquals(PointAssessment.Unclear(Duration.ofHours(9)), point("A", CHARGING, since).assess(NOW))
        assertEquals(
            PointAssessment.Occupied(OccupiedReason.CHARGING, Duration.ofHours(9)),
            point("A", CHARGING, since, kilowatts = 22).assess(NOW),
        )
    }

    @Test fun `vorgehende Uhr der Quelle ergibt null Minuten`() {
        assertEquals(PointAssessment.Occupied(OccupiedReason.CHARGING, Duration.ZERO), point("A", CHARGING, NOW.plusSeconds(30)).assess(NOW))
    }

    @Test fun `ohne bekannten Status hinter allen anderen und nie empfohlen`() {
        val result = overview(
            station("register nah", point("A", PointState.NotReported), operator = "Pfalzwerke AG", metersNorth = 100.0),
            station("register weit", point("B", PointState.NotReported), operator = "Pfalzwerke AG", metersNorth = 400.0),
            station("defekt", point("C", PointState.OutOfService), metersNorth = 2_000.0),
            station("voll", point("D", CHARGING, minutesAgo(5)), metersNorth = 1_000.0),
        )
        assertEquals(listOf("voll", "defekt", "register nah", "register weit"), result.stations.map { it.station.id.value })
        assertNull(result.recommendation)
    }
}
