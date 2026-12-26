package de.ladesau.ui.car

import android.app.Application
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.model.Row
import androidx.car.app.testing.TestCarContext
import androidx.test.core.app.ApplicationProvider
import de.ladesau.domain.model.*
import de.ladesau.domain.port.*
import de.ladesau.presentation.NearbyStations
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@Suppress("DEPRECATION")
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CarScreensTest {
    private val home = GeoPoint(53.14, 8.21)
    private val carContext = TestCarContext.createCarContext(ApplicationProvider.getApplicationContext())
    private var position: PositionResult = PositionResult.Found(home)
    private var stations = listOf(
        station("voll", 0.01, PointState.Occupied(OccupiedReason.CHARGING)),
        station("frei", 0.02, PointState.Free),
    )

    private var register = emptyList<Station>()

    /** Läuft vor jeder Antwort der Quelle, also wenn die vorige Etappe zu sehen ist. */
    private var beforeAnswer: () -> Unit = {}

    private fun station(id: String, north: Double, vararg states: PointState) = Station(
        StationId(id), Operator("EWE Go"), Address(id, "26121", "Oldenburg"), GeoPoint(home.latitude + north, home.longitude),
        states.mapIndexed { i, state ->
            ChargePoint(EvseId.of("$id$i"), listOf(Connector(PlugType.CCS, Power.kilowatts(150))), StatusReport(state, Instant.now().minusSeconds(1_830)))
        },
    )

    private val nearby = NearbyStations(
        object : StationSource {
            override suspend fun stationsIn(area: SearchArea): StationSnapshot {
                beforeAnswer()
                return StationSnapshot(stations.within(area), area, Instant.now())
            }
            override suspend fun registeredIn(area: SearchArea): List<Station> {
                beforeAnswer()
                return register.within(area)
            }
            private fun List<Station>.within(area: SearchArea) = filter { area.center.distanceTo(it.position) <= area.radius }
        },
        object : PositionSource {
            override suspend fun currentPosition() = position
        },
    )

    private fun refresh() = runBlocking { nearby.refresh(force = true) }
    private fun rows(screen: NearbyScreen) =
        (screen.onGetTemplate() as PlaceListMapTemplate).itemList!!.items.map { it as Row }
    private fun titles(screen: NearbyScreen) = rows(screen).map { it.title.toString() }

    /** Ohne freie Aktualisierung gelten die strengeren Regeln. */
    private fun screen(refreshIsFree: Boolean = false) = NearbyScreen(carContext, nearby) { refreshIsFree }

    @Test fun `Empfehlung steht oben, Dauer nur im Text`() {
        refresh()
        val rows = rows(screen())
        assertEquals(listOf("EWE Go · frei", "EWE Go · voll"), rows.map { it.title.toString() })
        assertEquals("Hinfahren · 1 frei", rows[0].texts[0].toString())
        assertEquals("0 von 1 frei", rows[1].texts[0].toString())
        assertTrue(rows[1].texts[1].toString().contains("längste Belegung 30 min"))
    }

    @Test fun `automatisches Update lässt Titel und Reihenfolge stehen`() {
        refresh()
        val screen = screen()
        val before = titles(screen)
        stations = listOf(station("voll", 0.01, PointState.Free), station("frei", 0.02, PointState.Occupied(OccupiedReason.CHARGING)))
        refresh()
        assertEquals(before, titles(screen))
        assertFalse("Veraltete Empfehlung muss weg sein", rows(screen)[0].texts.any { "Hinfahren" in it.toString() })
    }

    @Test fun `ohne Freigabe erscheint die Bitte um den Standort`() {
        position = PositionResult.PermissionMissing
        refresh()
        val template = screen().onGetTemplate() as MessageTemplate
        assertEquals("Freigeben", template.actions.single().title.toString())
    }

    @Test fun `Detail zeigt Punkte einzeln oder zusammengefasst`() {
        stations = listOf(station("klein", 0.01, PointState.Free), station("groß", 0.02, *Array(8) { PointState.Occupied(OccupiedReason.BLOCKED) }))
        refresh()
        fun titlesOf(id: String) = (StationScreen(carContext, nearby, StationId(id)).onGetTemplate() as PaneTemplate).pane.rows.map { it.title.toString() }
        assertEquals(listOf("Punkt 1"), titlesOf("klein"))
        assertEquals(listOf("Belegung", "Belegt seit", "Leistung"), titlesOf("groß"))
    }

    @Test fun `Liste füllt sich auf, wenn der größere Umkreis dazukommt`() {
        val all = stations
        stations = all.take(1)
        refresh()
        val screen = screen()
        assertEquals(1, titles(screen).size)
        stations = all
        refresh()
        assertEquals(2, titles(screen).size)
    }

    private fun texts(row: Row) = row.texts.map { it.toString() }

    /** Alle 5 km eine freie Station direkt an der Strecke nach Norden. */
    private fun stationsAlongTheRoad() {
        stations = (0..20).map { station("km${it * 5}", it * 5 / KM_PER_DEGREE, PointState.Free) }
            .map { it.copy(address = it.address.copy(street = it.id.value)) }
    }

    /** Eine Minute je Schritt. Wie OCPDB liefert die Quelle nur, was im Umkreis liegt. */
    private fun driveTo(km: Double) {
        position = PositionResult.Found(GeoPoint(home.latitude + km / KM_PER_DEGREE, home.longitude))
        refresh()
    }

    private fun kilometre(row: Row) = row.title.toString().substringAfter("km").toInt()

    @Test fun `45 Minuten Autobahn mit freier Aktualisierung, die Liste rückt mit`() {
        stationsAlongTheRoad()
        val screen = screen(refreshIsFree = true)
        var sortings = 0
        var before = emptyList<String>()
        for (minute in 0..45) {
            val here = minute * 2.0 // 120 km/h
            driveTo(here)
            val rows = rows(screen)
            assertFalse("Minute $minute: vorbei an ${rows[0].title}", kilometre(rows[0]) < here - 3)
            rows.filter { "Hinfahren" in texts(it)[0] }.forEach { assertTrue("Minute $minute", kilometre(it) >= here - 3) }
            assertTrue("Minute $minute: nächste Station fehlt", rows.any { kilometre(it) - here in 0.0..5.0 })
            if (titles(screen) != before) sortings++
            before = titles(screen)
        }
        assertTrue("$sortings Sortierungen in 45 Minuten", sortings in 10..23)
    }

    @Test fun `ohne freie Aktualisierung bleibt die Fahrt unter der Schrittgrenze und bittet ums Aktualisieren`() {
        stationsAlongTheRoad()
        val screen = screen()
        var steps = 0
        var before = emptyList<String>()
        for (minute in 0..45) {
            val here = minute * 2.0
            driveTo(here)
            val rows = rows(screen)
            if (titles(screen) != before) steps++
            before = titles(screen)
            val first = kilometre(rows[0])
            assertTrue("Minute $minute", first >= here - 3 || texts(rows[0])[0] == "Aktualisieren ↻")
            rows.filter { "Hinfahren" in texts(it)[0] }.forEach { assertTrue("Minute $minute", kilometre(it) >= here - 3) }
        }
        assertEquals("erste Liste und zwei Änderungen", 3, steps)
        assertTrue(rows(screen).drop(1).all { texts(it)[0] == "nicht im Umkreis" })

        (screen.onGetTemplate() as PlaceListMapTemplate).onContentRefreshDelegate!!
            .sendContentRefreshRequested(object : androidx.car.app.OnDoneCallback {})
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals(90, kilometre(rows(screen)[0]))
        assertTrue("Hinfahren" in texts(rows(screen)[0])[0])
    }

    @Test fun `im Stand und bei kleinen Bewegungen springt nichts`() {
        stationsAlongTheRoad()
        val screen = screen(refreshIsFree = true)
        driveTo(2.4)
        val before = titles(screen)
        listOf(2.6, 2.9, 2.4, 3.1, 2.5).forEach { driveTo(it); assertEquals(before, titles(screen)) }
    }

    @Test fun `nach dem Umkehren liegt die Station wieder vor dir`() {
        stationsAlongTheRoad()
        val screen = screen(refreshIsFree = true)
        listOf(4.0, 6.0, 7.0).forEach { driveTo(it); rows(screen) }
        assertEquals(10, kilometre(rows(screen)[0]))
        listOf(6.5, 5.5, 4.5, 3.0, 1.0).forEach { driveTo(it); rows(screen) }
        assertEquals(0, kilometre(rows(screen)[0]))
        assertTrue("Hinfahren" in texts(rows(screen)[0])[0])
    }

    /** Dünn versorgt: eine Station nah, zwei im weiten Umkreis, eine nur im Register; auf der Strecke alle 10 km eine. */
    private fun thinlySupplied() {
        fun at(km: Int, state: PointState) = station("km$km", km / KM_PER_DEGREE, state)
            .let { it.copy(address = it.address.copy(street = "km$km")) }
        stations = listOf(at(2, PointState.Free)) + (10..100 step 10).map { at(it, PointState.Free) }
        register = (5..95 step 10).map { at(it, PointState.NotReported) }
    }

    /** Zeichnet wie Android Auto jede Etappe und merkt sich jeden neuen Listenstand. */
    private fun recordLists(screen: NearbyScreen): List<List<String>> {
        val lists = mutableListOf<List<String>>()
        fun draw() {
            val list = (screen.onGetTemplate() as PlaceListMapTemplate).itemList ?: return
            val titles = list.items.map { (it as Row).title.toString() }
            if (titles != lists.lastOrNull()) lists += titles
        }
        beforeAnswer = ::draw
        lastDraw = ::draw
        return lists
    }
    private var lastDraw: () -> Unit = {}

    @Test fun `Start in Etappen lässt ohne freie Aktualisierung noch eine Sortierung für die Fahrt übrig`() {
        thinlySupplied()
        val screen = screen()
        val lists = recordLists(screen)
        driveTo(0.0)
        lastDraw()
        assertEquals("Die nahe Station steht sofort da", 1, lists.first().size)
        assertEquals("nah und einmal aufgefüllt", 2, lists.size)
        assertEquals(listOf("km2", "km10", "km20", "km5", "km15"), lists.last().map { it.substringAfter("· ") })

        for (minute in 1..3) { driveTo(minute * 2.0); lastDraw() }
        assertEquals("sortiert von allein", 3, lists.size)
        assertEquals("km10", lists.last().first().substringAfter("· "))
        for (minute in 4..45) { driveTo(minute * 2.0); lastDraw() }
        assertEquals("bleibt unter der Schrittgrenze", 3, lists.size)
        assertEquals("Aktualisieren ↻", texts(rows(screen)[0])[0])
    }

    @Test fun `mit freier Aktualisierung erscheint jede Etappe sofort`() {
        thinlySupplied()
        val lists = recordLists(screen(refreshIsFree = true))
        driveTo(0.0)
        lastDraw()
        assertEquals(listOf(1, 3, 5), lists.map { it.size })
    }

    @Test fun `Register während der Fahrt ändert weder erste Zeile noch Empfehlung`() {
        thinlySupplied()
        val later = register
        register = emptyList()
        val screen = screen(refreshIsFree = true)
        listOf(0.0, 2.0, 4.0, 6.0).forEach { driveTo(it); rows(screen) }
        val before = rows(screen)
        register = later
        driveTo(6.0)
        val after = rows(screen)
        assertTrue("Register kommt dazu", after.size > before.size)
        assertEquals("km10", after[0].title.toString().substringAfter("· "))
        assertEquals(before[0].title.toString(), after[0].title.toString())
        assertEquals(texts(before[0]), texts(after[0]))
        // km 5 ist noch keinen Kilometer entfernt. Unbekanntes vor dir steht hinter Bekanntem vor dir, aber vor allem, was schon hinter dir liegt.
        assertEquals(listOf(10, 20, 5, 15, 25, 2), after.map(::kilometre))
    }

    private companion object {
        const val KM_PER_DEGREE = 111.195
    }
}
