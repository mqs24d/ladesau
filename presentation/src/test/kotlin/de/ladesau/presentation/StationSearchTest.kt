package de.ladesau.presentation

import de.ladesau.domain.model.*
import de.ladesau.domain.port.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class StationSearchTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-26T12:00:00Z"), ZoneOffset.UTC)
    private val home = GeoPoint(53.14, 8.21)
    private val away = GeoPoint(52.27, 8.05)
    private val further = GeoPoint(51.96, 7.63)

    /** Meldet genau eine Station in der Mitte des Gebiets. */
    private inner class Source : StationSource {
        val centers = mutableListOf<GeoPoint>()
        var failure: StationSourceException? = null

        override suspend fun stationsIn(area: SearchArea): StationSnapshot {
            centers += area.center
            failure?.let { throw it }
            val point = ChargePoint(
                EvseId.of("A"), listOf(Connector(PlugType.CCS, Power.kilowatts(150))), StatusReport(PointState.Free, clock.instant()),
            )
            val station = Station(StationId("${area.center}"), Operator("EWE Go"), Address("Weg 1", "", ""), area.center, listOf(point))
            return StationSnapshot(listOf(station), area, clock.instant())
        }
    }

    private val aroundSource = Source()
    private val elsewhereSource = Source()
    private val saved = mutableListOf<OperatorFilter>()
    private val store = object : OperatorFilterStore {
        override suspend fun load() = OperatorFilter.ALL
        override fun save(filter: OperatorFilter) { saved += filter }
    }
    private val savedPreferred = mutableListOf<PreferredOperators>()
    private val preferredStore = object : PreferredOperatorsStore {
        override suspend fun load() = PreferredOperators.NONE
        override fun save(preferred: PreferredOperators) { savedPreferred += preferred }
    }
    private val position = object : PositionSource {
        override suspend fun currentPosition() = PositionResult.Found(home)
    }
    private val around = NearbyStations(aroundSource, position, store, preferredStore, clock)
    private val search = StationSearch(around, elsewhereSource, clock)
    private fun stations(state: NearbyState) = state.overview!!.stations.map { it.station.position }

    @Test fun `am Suchort stehen dessen Stationen, das Auto behält deine`() = runTest {
        around.refresh()
        search.searchAt(away)
        search.refresh()
        assertEquals(away, search.current.place)
        assertEquals(home, search.current.ownPosition)
        assertEquals(listOf(away), stations(search.current.nearby))
        assertEquals(0.0, search.current.nearby.overview!!.stations.single().distance.meters, 1.0)
        assertEquals(listOf(home), stations(around.state.value))
        assertTrue(aroundSource.centers.all { it == home })
        assertTrue(elsewhereSource.centers.all { it == away })
    }

    @Test fun `die sichtbare Suche startet von selbst, danach geht es zurück zu dir`() = runTest {
        val visible = launch { search.keepFresh() }
        search.state.first { it.nearby.overview != null }
        search.searchAt(away)
        val found = search.state.first { it.place == away && it.nearby.overview != null }
        assertEquals(listOf(away), stations(found.nearby))
        search.backToMe()
        val back = search.state.first { it.place == null }
        assertEquals(listOf(home), stations(back.nearby))
        visible.cancel()
    }

    @Test fun `am neuen Suchort steht nie etwas vom vorigen, auch nicht bei einem Ausfall`() = runTest {
        around.refresh()
        search.searchAt(away)
        search.refresh()
        search.searchAt(further)
        assertNull(search.current.nearby.overview)
        elsewhereSource.failure = StationSourceException(StationSourceException.Reason.UNREACHABLE)
        search.refresh()
        assertNull(search.current.nearby.overview)
        assertEquals(Problem.SOURCE_UNREACHABLE, search.current.nearby.problem)
        assertNull(around.state.value.problem)
    }

    @Test fun `Leistung und Betreiber gelten an beiden Orten, gespeichert wird einmal`() = runTest {
        around.refresh()
        search.changeNeed(ChargingNeed.DEFAULT.copy(minPower = Power(0)))
        search.searchAt(away)
        search.refresh()
        assertEquals(Power(0), search.current.nearby.need.minPower)
        search.changeNeed(ChargingNeed.DEFAULT.copy(minPower = Power.kilowatts(300)))
        assertTrue(search.current.nearby.overview!!.stations.isEmpty())
        val filter = OperatorFilter(setOf("EnBW"))
        search.changeOperatorFilter(filter)
        search.backToMe()
        assertEquals(filter, search.current.nearby.operatorFilter)
        assertEquals(Power.kilowatts(300), search.current.nearby.need.minPower)
        assertEquals(listOf(filter), saved)
        search.searchAt(further)
        assertEquals(filter, search.current.nearby.operatorFilter)
    }

    @Test fun `bevorzugte Betreiber gelten an beiden Orten, gespeichert wird einmal`() = runTest {
        around.refresh()
        search.searchAt(away)
        search.refresh()
        val preferred = PreferredOperators(setOf("Muster"))
        search.changePreferredOperators(preferred)
        assertEquals(preferred, search.current.nearby.overview!!.preferredOperators)
        assertEquals(preferred, around.state.value.overview!!.preferredOperators)
        assertEquals(listOf(preferred), savedPreferred)
        search.searchAt(further)
        assertEquals(preferred, search.current.nearby.preferredOperators)
    }

    @Test fun `angeboten wird die Suche erst ein gutes Stück neben der Mitte`() = runTest {
        assertFalse(search.current.isWorthSearchingAt(away))
        around.refresh()
        fun north(km: Double) = GeoPoint(home.latitude + km / 111.2, home.longitude)
        // Geladen sind 20 km, ein Viertel davon sind 5 km.
        assertFalse(search.current.isWorthSearchingAt(north(4.5)))
        assertTrue(search.current.isWorthSearchingAt(north(5.5)))
        search.searchAt(away)
        assertFalse(search.current.isWorthSearchingAt(away))
        assertTrue(search.current.isWorthSearchingAt(home))
    }
}
