package de.ladesau.presentation

import de.ladesau.domain.model.*
import de.ladesau.domain.port.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class NearbyStationsTest {
    private var now = Instant.parse("2026-12-26T12:00:00Z")
    private val clock = object : Clock() {
        override fun instant() = now
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId) = this
    }
    private val home = GeoPoint(53.14, 8.21)
    private var position: PositionResult = PositionResult.Found(home)
    private var failure: StationSourceException? = null
    private var calls = 0
    private val areas = mutableListOf<SearchArea>()
    private var gate: CompletableDeferred<Unit>? = null
    private val since = now.minusSeconds(600)

    private val source = object : StationSource {
        override suspend fun stationsIn(area: SearchArea): StationSnapshot {
            calls++
            areas += area
            gate?.await()
            failure?.let { throw it }
            fun point(id: String, kw: Int, plug: PlugType, state: PointState) =
                ChargePoint(EvseId.of(id), listOf(Connector(plug, Power.kilowatts(kw))), StatusReport(state, since))
            val station = Station(
                StationId("1"), Operator("EWE Go"), Address("Am Markt 1", "26655", "Westerstede"), home,
                listOf(
                    point("A", 150, PlugType.CCS, PointState.Occupied(OccupiedReason.CHARGING)),
                    point("B", 22, PlugType.TYPE_2, PointState.Free),
                ),
            )
            return StationSnapshot(listOf(station), area, now)
        }
    }
    private val nearby = NearbyStations(source, { position }.let { get -> object : PositionSource { override suspend fun currentPosition() = get() } }, clock)

    @Test fun `zwei Oberflächen lösen nur einen Abruf aus`() = runTest {
        nearby.refresh()
        val afterFirst = calls
        nearby.refresh()
        assertEquals(afterFirst, calls)
        nearby.refresh(force = true)
        assertEquals(afterFirst + 1, calls)
    }

    @Test fun `Ausfall behält den letzten Stand, Belegung läuft weiter`() = runTest {
        nearby.refresh()
        now = now.plusSeconds(120)
        failure = StationSourceException(StationSourceException.Reason.UNREACHABLE)
        nearby.refresh()
        val state = nearby.state.value
        assertEquals(Problem.SOURCE_UNREACHABLE, state.problem)
        assertFalse(state.isRefreshing)
        assertEquals("lädt seit 12 min", Wording.point(state.overview!!.stations.single().points.single()))
    }

    @Test fun `Entfernungen folgen der Fahrt auch ohne neue Daten`() = runTest {
        nearby.refresh()
        val further = GeoPoint(home.latitude + 0.1, home.longitude)
        position = PositionResult.Found(further)
        failure = StationSourceException(StationSourceException.Reason.UNREACHABLE)
        nearby.refresh(force = true)
        val state = nearby.state.value
        assertEquals(further, state.position)
        assertEquals(11_119.0, state.overview!!.stations.single().distance.meters, 5.0)
    }

    @Test fun `anderer Bedarf wirkt sofort und ohne neuen Abruf`() = runTest {
        nearby.refresh()
        assertNull(nearby.state.value.overview!!.recommendation)
        val before = calls
        nearby.changeNeed(ChargingNeed.DEFAULT.copy(minPower = Power(0)))
        assertNotNull(nearby.state.value.overview!!.recommendation)
        assertEquals(before, calls)
    }

    @Test fun `ohne Standortfreigabe wird nichts abgefragt`() = runTest {
        position = PositionResult.PermissionMissing
        nearby.refresh()
        assertEquals(Problem.LOCATION_PERMISSION_MISSING, nearby.state.value.problem)
        assertEquals(0, calls)
    }

    @Test fun `beim ersten Mal erst die Nähe, dann der ganze Umkreis`() = runTest {
        nearby.refresh()
        nearby.refresh(force = true)
        assertEquals(listOf(5_000.0, 20_000.0, 20_000.0), areas.map { it.radius.meters })
    }

    @Test fun `abgebrochener Abruf blockiert den nächsten nicht`() = runTest {
        gate = CompletableDeferred()
        val job = launch { nearby.refresh() }
        while (calls == 0) yield()
        job.cancelAndJoin()
        assertFalse(nearby.state.value.isRefreshing)
        gate = null
        nearby.refresh()
        assertNotNull(nearby.state.value.overview)
    }
}
