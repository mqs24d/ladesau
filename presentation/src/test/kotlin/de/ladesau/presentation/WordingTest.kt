package de.ladesau.presentation

import de.ladesau.domain.model.*
import de.ladesau.domain.rules.Availability
import org.junit.Assert.assertEquals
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
