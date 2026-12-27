package de.ladesau.domain.rules

import de.ladesau.domain.*
import de.ladesau.domain.model.*
import de.ladesau.domain.port.StationSnapshot
import org.junit.Assert.*
import org.junit.Test

class PreferredOperatorsTest {
    private val preferred = PreferredOperators(setOf("Muster"))

    /** Mit glatter Entfernung, damit der Grenzfall nicht an Rundung hängt. */
    private fun at(meters: Double, operator: String, state: PointState = PointState.Free) =
        NearbyStation.of(station("$operator $meters", point("A", state), operator = operator), HOME, ChargingNeed.DEFAULT, NOW, isFresh = true)!!
            .copy(distance = Distance(meters))

    private fun recommended(vararg byDistance: NearbyStation, preferred: PreferredOperators = this.preferred) =
        recommend(byDistance.toList(), preferred)?.station?.station?.id?.value

    @Test fun `eine freie Station des bevorzugten Betreibers geht vor`() {
        val stations = arrayOf(at(1_000.0, "Nord"), at(2_000.0, "Muster AG"), at(3_000.0, "Muster AG"))
        assertEquals("Muster AG 2000.0", recommended(*stations))
        assertEquals("Nord 1000.0", recommended(*stations, preferred = PreferredOperators.NONE))
    }

    @Test fun `genau 5 km weiter zählt noch dazu, ein Meter mehr nicht`() {
        assertEquals("Muster 6200.0", recommended(at(1_200.0, "Nord"), at(6_200.0, "Muster")))
        assertEquals("Nord 1200.0", recommended(at(1_200.0, "Nord"), at(6_201.0, "Muster")))
    }

    @Test fun `gemessen wird ab der nächsten freien, nicht ab der nächsten überhaupt`() {
        assertEquals("Muster 9000.0", recommended(at(500.0, "Nord", CHARGING), at(4_500.0, "Nord"), at(9_000.0, "Muster")))
    }

    @Test fun `ist beim bevorzugten nichts frei, gilt die nächste freie`() {
        assertEquals("Nord 2000.0", recommended(at(1_000.0, "Muster", CHARGING), at(2_000.0, "Nord")))
        assertNull(recommended(at(1_000.0, "Muster", CHARGING)))
    }

    private fun overview(filter: OperatorFilter = OperatorFilter.ALL) = NearbyOverview.of(
        StationSnapshot(
            listOf(
                station("nah", point("A"), operator = "Nord", metersNorth = 1_000.0),
                station("fern", point("B"), operator = "Muster AG", metersNorth = 3_000.0),
                station("süd", point("C"), operator = "Süd", metersNorth = 4_000.0),
            ),
            SearchArea(HOME, Distance(10_000.0)), NOW,
        ),
        HOME, Preferences(operatorFilter = filter, preferredOperators = preferred), NOW,
    )

    @Test fun `alle Betreiber bleiben sichtbar und nach Entfernung sortiert`() {
        val overview = overview()
        assertEquals(listOf("nah", "fern", "süd"), overview.stations.map { it.station.id.value })
        assertEquals("fern", overview.recommendation?.station?.station?.id?.value)
    }

    @Test fun `der Betreiberfilter wirkt davor`() {
        val overview = overview(OperatorFilter(setOf("Nord", "Süd")))
        assertEquals(listOf("nah", "süd"), overview.stations.map { it.station.id.value })
        assertEquals("nah", overview.recommendation?.station?.station?.id?.value)
    }

    @Test fun `unter einem Teil der Stationen gilt dieselbe Regel`() {
        fun among(vararg ids: String) = overview().recommendationAmong { it.station.id.value in ids }?.station?.station?.id?.value
        assertEquals("fern", among("nah", "fern"))
        assertEquals("nah", among("nah", "süd"))
        assertNull(among())
    }

    @Test fun `gewählt wird der angezeigte Name, egal wie die Quelle ihn schreibt`() {
        val chosen = PreferredOperators.NONE.choose("ENBW", true).choose("Muster", true)
        assertTrue(Operator("EnBW AG") in chosen)
        assertEquals(setOf("Muster"), chosen.choose("EnBW", false).names)
    }
}
