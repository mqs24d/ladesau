package de.ladesau.presentation

import de.ladesau.domain.model.*
import de.ladesau.domain.rules.Availability
import de.ladesau.domain.rules.NearbyStation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

class WordingTest {
    @Test fun `Belegung behauptet nie mehr als bekannt`() {
        assertEquals("2 von 4 frei", Wording.availability(Availability(2, 1, 1, 0)))
        assertEquals("0 von 4 frei", Wording.availability(Availability(0, 3, 1, 0)))
        assertEquals("Status unbekannt", Wording.availability(Availability(0, 0, 0, 2)))
        assertEquals("Keiner sicher frei (1 von 2 unklar)", Wording.availability(Availability(0, 1, 0, 1)))
        assertEquals("Außer Betrieb", Wording.availability(Availability(0, 0, 2, 0)))
    }

    @Test fun `Dauer, Entfernung und Uhrzeit`() {
        assertEquals("34 min", Wording.duration(Duration.ofMinutes(34)))
        assertEquals("1 Std. 5 min", Wording.duration(Duration.ofMinutes(65)))
        assertEquals("3 Tagen", Wording.duration(Duration.ofHours(80)))
        assertEquals("350 m", Wording.distance(Distance(340.0)))
        assertEquals("2,1 km", Wording.distance(Distance(2_100.0)))
        assertEquals("Stand 13:05 Uhr", Wording.takenAt(Instant.parse("2026-12-26T12:05:00Z"), ZoneId.of("Europe/Berlin")))
    }

    /** Je Paar ein Ladepunkt: Leistung und Minuten seit Beginn, ohne Minuten ist er frei. */
    private fun nearby(vararg points: Pair<Int, Long?>): NearbyStation {
        val now = Instant.parse("2026-12-26T12:00:00Z")
        val home = GeoPoint(53.14, 8.21)
        val chargePoints = points.mapIndexed { i, (kilowatts, minutes) ->
            val state = if (minutes == null) PointState.Free else PointState.Occupied(OccupiedReason.CHARGING)
            ChargePoint(EvseId.of("A$i"), listOf(Connector(PlugType.CCS, Power.kilowatts(kilowatts))), StatusReport(state, now.minusSeconds((minutes ?: 0) * 60)))
        }
        val station = Station(StationId("1"), Operator("EWE Go"), Address("Weg 1", "", ""), home, chargePoints)
        return NearbyStation.of(station, home, ChargingNeed(Power(0), setOf(PlugType.CCS)), now, isFresh = true)!!
    }

    @Test fun `ein Titel wird stufenweise kürzer, Betreiber und Straße bleiben erkennbar`() {
        fun titles(operator: String, street: String) =
            Wording.titles(nearby(150 to null).station.copy(operator = Operator(operator), address = Address(street, "", "")))
        assertEquals(
            listOf("Aral pulse · Vahrenwalder Straße 194", "Aral pulse · Vahrenwalder Str. 194", "Aral · Vahrenwalder Str. 194"),
            titles("Aral pulse", "Vahrenwalder Straße 194"),
        )
        assertEquals("EWE allein sagt zu wenig", listOf("EWE Go · Schloßstraße 1", "EWE Go · Schloßstr. 1"), titles("EWE Go", "Schloßstraße 1"))
        assertEquals("nichts zu kürzen", listOf("Allego · Am Markt 2"), titles("Allego", "Am Markt 2"))
        assertEquals(listOf("Allego"), titles("Allego", ""))
    }

    @Test fun `Ladesau steht am Ladepunkt immer mit Dauer`() {
        assertEquals("🐷 Ladesau seit 1 Std. 50 min", Wording.point(nearby(150 to 110L).points.single()))
        assertEquals("auch wenn daneben etwas frei ist", "🐷 Ladesau seit 1 Std. 50 min", Wording.point(nearby(150 to 110L, 150 to null).points.first()))
        assertEquals("lädt seit 59 min", Wording.point(nearby(150 to 59L).points.single()))
        assertEquals("unklar, belegt gemeldet seit 1 Tag", Wording.point(nearby(150 to 24 * 60 + 1L).points.single()))
    }

    @Test fun `Ladesau steht in der Liste nur, wenn nichts frei ist`() {
        assertEquals("🐷 Ladesau seit 1 Std. 50 min", Wording.longestOccupied(nearby(150 to 110L, 150 to 70L, 150 to 10L)))
        assertNull(Wording.longestOccupied(nearby(150 to 110L, 150 to null)))
        assertEquals("längste Belegung 34 min", Wording.longestOccupied(nearby(150 to 34L, 150 to 10L)))
        assertEquals("geht vor längerem Parken am langsamen Punkt", "🐷 Ladesau seit 1 Std. 50 min", Wording.longestOccupied(nearby(22 to 540L, 150 to 110L)))
    }

    @Test fun `Zusammenfassung nennt jede Ladesau mit Dauer`() {
        assertEquals("🐷 Ladesau seit 1 Std. 50 min, 1 Std. 10 min · 34 min, 6 min", Wording.occupiedDurations(nearby(150 to 34L, 150 to 70L, 150 to 6L, 150 to 110L).points))
        assertEquals("34 min, 6 min", Wording.occupiedDurations(nearby(150 to 6L, 150 to 34L).points))
        assertNull(Wording.occupiedDurations(nearby(150 to null).points))
    }

    @Test fun `Titel kommt ohne Rechtsform aus`() {
        fun title(name: String) = Wording.title(
            Station(StationId("1"), Operator(name), Address("Weg 1", "", ""), GeoPoint(0.0, 0.0), emptyList()),
        )
        assertEquals("Tesla · Weg 1", title("Tesla, Inc."))
        assertEquals("Porsche Sales & Marketplace · Weg 1", title("Porsche Sales & Marketplace GmbH"))
        assertEquals("Muster · Weg 1", title("Muster GmbH & Co. KG"))
        assertEquals("Agrola · Weg 1", title("Agrola"))
        assertEquals("Stadtwerke AGathe · Weg 1", title("Stadtwerke AGathe"))
    }
}
