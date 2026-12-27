package de.ladesau.ui.phone

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.ladesau.domain.model.*
import de.ladesau.domain.port.*
import de.ladesau.presentation.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = PhoneActivityTest.TestApplication::class)
class PhoneActivityTest {
    @get:Rule val compose = createAndroidComposeRule<PhoneActivity>()

    /** Steckt die Oberfläche mit erfundenen Daten zusammen, sonst wie die echte. */
    class TestApplication : Application(), StationSearchProvider, MyPreferencesProvider, MyTariffsProvider {
        @Volatile var isReported = true
        private val home = GeoPoint(53.14, 8.21)
        private val source = object : StationSource {
            override suspend fun stationsIn(area: SearchArea): StationSnapshot {
                val station = Station(
                    StationId("a"), Operator("Muster"), Address("Weg 1", "26121", "Oldenburg"), home,
                    listOf(ChargePoint(EvseId.of("a"), listOf(Connector(PlugType.CCS, Power.kilowatts(150))), StatusReport(PointState.Free, Instant.now()))),
                )
                return StationSnapshot(if (isReported) listOf(station) else emptyList(), area, Instant.now())
            }
        }
        override val myPreferences by lazy {
            MyPreferences(object : PreferencesStore {
                override suspend fun load() = Preferences()
                override fun save(preferences: Preferences) = Unit
            })
        }
        val nearby = NearbyStations(
            source,
            object : PositionSource { override suspend fun currentPosition() = PositionResult.Found(home) },
            myPreferences,
        )
        override val stationSearch = StationSearch(nearby, myPreferences, source)
        override val myTariffs = MyTariffs(
            object : TariffSource { override suspend fun tariffs() = emptyList<Tariff>() },
            object : TariffChoiceStore {
                override suspend fun load() = emptySet<TariffId>()
                override fun save(chosen: Set<TariffId>) = Unit
            },
        )
    }

    private val application get() = compose.activity.application as TestApplication

    private fun waitFor(text: String) =
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun refresh(isReported: Boolean) {
        val application = application // nur vom Haupt-Thread aus erreichbar
        application.isReported = isReported
        runBlocking(Dispatchers.Default) { application.nearby.refresh(force = true) }
    }

    @Test fun `fehlt die Station plötzlich, bleiben ihre Details mit unbekanntem Status stehen`() {
        waitFor("Muster · Weg 1")
        compose.onNodeWithText("Muster · Weg 1").performClick()
        waitFor("1 von 1 frei")
        refresh(isReported = false)
        compose.waitUntil(10_000) { compose.onAllNodesWithText("1 von 1 frei").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Navigation starten").assertIsDisplayed()
        refresh(isReported = true)
        waitFor("1 von 1 frei")
        compose.onNodeWithContentDescription("Zurück").performClick()
        waitFor("Aktualisieren")
        refresh(isReported = false)
        refresh(isReported = true)
        waitFor("Muster · Weg 1")
        compose.onNodeWithText("Navigation starten").assertDoesNotExist()
    }

    @Test fun `der Weg durchs Menü führt Schritt für Schritt zurück, und die Auswahl gilt`() {
        waitFor("Muster · Weg 1")
        compose.onNodeWithContentDescription("Einstellungen").performClick()
        compose.onNodeWithText("Bevorzugte Betreiber").performClick()
        compose.onNodeWithText("Muster").performClick()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Meine Tarife").assertIsDisplayed()
        compose.onNodeWithText("Muster").assertIsDisplayed()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Aktualisieren").assertIsDisplayed()
        compose.waitUntil(10_000) { application.nearby.state.value.overview!!.preferences.preferredOperators.names == setOf("Muster") }
    }
}
