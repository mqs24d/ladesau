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

    private fun station(id: String, north: Double, vararg states: PointState) = Station(
        StationId(id), Operator("EWE Go"), Address(id, "26121", "Oldenburg"), GeoPoint(home.latitude + north, home.longitude),
        states.mapIndexed { i, state ->
            ChargePoint(EvseId.of("$id$i"), listOf(Connector(PlugType.CCS, Power.kilowatts(150))), StatusReport(state, Instant.now().minusSeconds(1_830)))
        },
    )

    private val nearby = NearbyStations(
        object : StationSource {
            override suspend fun stationsIn(area: SearchArea) = StationSnapshot(stations, area, Instant.now())
        },
        object : PositionSource {
            override suspend fun currentPosition() = position
        },
    )

    private fun refresh() = runBlocking { nearby.refresh(force = true) }
    private fun rows(screen: NearbyScreen) =
        (screen.onGetTemplate() as PlaceListMapTemplate).itemList!!.items.map { it as Row }
    private fun titles(screen: NearbyScreen) = rows(screen).map { it.title.toString() }

    @Test fun `Empfehlung steht oben, Dauer nur im Text`() {
        refresh()
        val rows = rows(NearbyScreen(carContext, nearby))
        assertEquals(listOf("EWE Go · frei", "EWE Go · voll"), rows.map { it.title.toString() })
        assertEquals("Hinfahren · 1 frei", rows[0].texts[0].toString())
        assertEquals("0 von 1 frei", rows[1].texts[0].toString())
        assertTrue(rows[1].texts[1].toString().contains("längste Belegung 30 min"))
    }

    @Test fun `automatisches Update lässt Titel und Reihenfolge stehen`() {
        refresh()
        val screen = NearbyScreen(carContext, nearby)
        val before = titles(screen)
        stations = listOf(station("voll", 0.01, PointState.Free), station("frei", 0.02, PointState.Occupied(OccupiedReason.CHARGING)))
        refresh()
        assertEquals(before, titles(screen))
        assertFalse("Veraltete Empfehlung muss weg sein", rows(screen)[0].texts.any { "Hinfahren" in it.toString() })
    }

    @Test fun `ohne Freigabe erscheint die Bitte um den Standort`() {
        position = PositionResult.PermissionMissing
        refresh()
        val template = NearbyScreen(carContext, nearby).onGetTemplate() as MessageTemplate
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
        val screen = NearbyScreen(carContext, nearby)
        assertEquals(1, titles(screen).size)
        stations = all
        refresh()
        assertEquals(2, titles(screen).size)
    }
}
