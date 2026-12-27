package de.ladesau.presentation

import de.ladesau.domain.model.*
import de.ladesau.domain.port.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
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
    private var registered = emptyList<Station>()
    private var registerCalls = 0
    private var registerGate: CompletableDeferred<Unit>? = null
    private var registerFailure: StationSourceException? = null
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

        override suspend fun registeredIn(area: SearchArea): List<Station> {
            registerCalls++
            registerGate?.await()
            registerFailure?.let { throw it }
            return registered
        }
    }
    private var saved = Preferences()
    private val preferences = MyPreferences(object : PreferencesStore {
        override suspend fun load() = saved
        override fun save(preferences: Preferences) { saved = preferences }
    })
    private val nearby = NearbyStations(source, { position }.let { get -> object : PositionSource { override suspend fun currentPosition() = get() } }, preferences, clock)

    /** Ändert die Auswahl. Neu bewertet wird ohne neuen Abruf, denn der letzte Versuch ist gerade erst her. */
    private suspend fun choose(change: Preferences.() -> Preferences) {
        preferences.change(change)
        val before = calls
        nearby.refresh()
        assertEquals("kein neuer Abruf", before, calls)
    }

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
        choose { copy(need = ChargingNeed.DEFAULT.copy(minPower = Power(0))) }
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

    private val pfalzwerke = Station(
        StationId("R"), Operator("Pfalzwerke AG"), Address("Weg 2", "26655", "Westerstede"), GeoPoint(53.141, 8.21),
        listOf(ChargePoint(EvseId.of("R"), listOf(Connector(PlugType.CCS, Power.kilowatts(300))), StatusReport(PointState.NotReported, null))),
    )
    private fun shown() = nearby.state.value.overview!!.stations.map { it.station.id.value }

    @Test fun `Live-Daten sind schon zu sehen, während das Register lädt`() = runTest {
        registered = listOf(pfalzwerke)
        registerGate = CompletableDeferred()
        val job = launch { nearby.refresh() }
        while (registerCalls == 0) yield()
        assertEquals(listOf("1"), shown())
        assertEquals(20_000.0, nearby.state.value.overview!!.coveredArea.radius.meters, 0.0)
        registerGate!!.complete(Unit)
        job.join()
        assertEquals(listOf("1", "R"), shown())
        assertEquals("Status unbekannt", Wording.availability(nearby.state.value.overview!!.stations.last().availability))
    }

    @Test fun `Registerausfall ist kein Problem, Bekanntes bleibt stehen`() = runTest {
        registerFailure = StationSourceException(StationSourceException.Reason.UNREACHABLE)
        registered = listOf(pfalzwerke)
        nearby.refresh()
        assertNull(nearby.state.value.problem)
        assertEquals(listOf("1"), shown())
        registerFailure = null
        nearby.refresh(force = true)
        assertEquals(listOf("1", "R"), shown())
        registerFailure = StationSourceException(StationSourceException.Reason.UNREACHABLE)
        nearby.refresh(force = true)
        assertEquals(listOf("1", "R"), shown())
    }

    @Test fun `gespeicherter Betreiberfilter gilt ab der ersten Liste`() = runTest {
        saved = Preferences(operatorFilter = OperatorFilter(setOf("EnBW")))
        nearby.refresh()
        val overview = nearby.state.value.overview!!
        assertTrue(overview.stations.isEmpty())
        assertTrue(Wording.nothingFound(overview).startsWith("Keine passende Station der gewählten Betreiber im Umkreis"))
    }

    @Test fun `Betreiberfilter wirkt ohne neuen Abruf, bleibt gespeichert und übersteht den nächsten`() = runTest {
        nearby.refresh()
        val before = calls
        choose { copy(operatorFilter = OperatorFilter(setOf("EnBW"))) }
        assertTrue(nearby.state.value.overview!!.stations.isEmpty())
        assertEquals(before, calls)
        assertEquals(setOf("EnBW"), saved.operatorFilter.names)
        nearby.refresh(force = true)
        assertTrue(nearby.state.value.overview!!.stations.isEmpty())
        choose { copy(operatorFilter = OperatorFilter.ALL) }
        assertEquals(1, nearby.state.value.overview!!.stations.size)
    }

    /** Eine zweite, freie Station von „Muster", rund 1,1 km weiter weg als die freie von „EWE Go". */
    private fun freeAtBoth() {
        registered = listOf(
            pfalzwerke.copy(
                operator = Operator("Muster AG"), position = GeoPoint(53.15, 8.21),
                chargePoints = pfalzwerke.chargePoints.map { it.copy(status = StatusReport(PointState.Free, since)) },
            ),
        )
        preferences.change { copy(need = ChargingNeed.DEFAULT.copy(minPower = Power(0))) }
    }
    private fun recommended() = nearby.state.value.overview!!.recommendation?.station?.station?.id?.value

    @Test fun `gespeicherte bevorzugte Betreiber gelten nach einem Neustart`() = runTest {
        freeAtBoth()
        saved = Preferences(preferredOperators = PreferredOperators(setOf("Muster")))
        nearby.refresh()
        assertEquals("R", recommended())
        assertEquals(listOf("1", "R"), shown())
    }

    @Test fun `bevorzugen wirkt ohne neuen Abruf, bleibt gespeichert und übersteht den nächsten`() = runTest {
        freeAtBoth()
        nearby.refresh()
        assertEquals("1", recommended())
        val before = calls
        choose { copy(preferredOperators = PreferredOperators(setOf("Muster"))) }
        assertEquals("R", recommended())
        assertEquals(before, calls)
        assertEquals(setOf("Muster"), saved.preferredOperators.names)
        nearby.refresh(force = true)
        assertEquals("R", recommended())
    }

    @Test fun `bevorzugen während eines Abrufs geht nicht verloren`() = runTest {
        freeAtBoth()
        nearby.refresh()
        gate = CompletableDeferred()
        val running = launch { nearby.refresh(force = true) }
        testScheduler.runCurrent()
        preferences.change { copy(preferredOperators = PreferredOperators(setOf("Muster"))) }
        gate!!.complete(Unit)
        running.join()
        assertEquals("R", recommended())
    }

    @Test fun `Filterwechsel während eines Abrufs geht nicht verloren`() = runTest {
        nearby.refresh()
        gate = CompletableDeferred()
        val running = launch { nearby.refresh(force = true) }
        testScheduler.runCurrent()
        preferences.change { copy(operatorFilter = OperatorFilter(setOf("EnBW"))) }
        gate!!.complete(Unit)
        running.join()
        assertTrue(nearby.state.value.overview!!.stations.isEmpty())
        assertEquals(setOf("EnBW"), nearby.state.value.overview!!.preferences.operatorFilter.names)
    }

    @Test fun `nach einer Pause fällt die alte Empfehlung weg, bevor neue Daten da sind`() = runTest {
        preferences.change { copy(need = ChargingNeed.DEFAULT.copy(minPower = Power(0))) }
        nearby.refresh()
        assertNotNull(nearby.state.value.overview!!.recommendation)
        now = now.plusSeconds(3_600)
        val waiting = CompletableDeferred<Unit>()
        gate = waiting
        val before = calls
        val refreshing = launch { nearby.refresh() }
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (calls == before) delay(5) } }
        val meanwhile = nearby.state.value
        assertTrue(meanwhile.isRefreshing)
        assertEquals("die Station bleibt zu sehen", 1, meanwhile.overview!!.stations.size)
        assertNull(meanwhile.overview.recommendation)
        waiting.complete(Unit)
        refreshing.join()
        assertNotNull(nearby.state.value.overview!!.recommendation)
    }

    @Test fun `solange eine Oberfläche zu sehen ist, wirkt eine neue Auswahl von selbst`() = runTest {
        val visible = launch { nearby.keepFresh() }
        nearby.state.first { it.overview != null && !it.isRefreshing }
        val before = calls
        preferences.change { copy(operatorFilter = OperatorFilter(setOf("EnBW"))) }
        nearby.state.first { it.overview!!.stations.isEmpty() }
        assertEquals(before, calls)
        visible.cancel()
    }
}
