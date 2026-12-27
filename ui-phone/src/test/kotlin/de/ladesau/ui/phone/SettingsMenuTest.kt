package de.ladesau.ui.phone

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import de.ladesau.domain.model.*
import de.ladesau.domain.port.StationSnapshot
import de.ladesau.domain.rules.NearbyOverview
import de.ladesau.presentation.MyTariffsState
import de.ladesau.presentation.NearbyState
import de.ladesau.presentation.Wording
import de.ladesau.ui.phone.PageTrail.Menu
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SettingsMenuTest {
    @get:Rule val compose = createComposeRule()

    private val home = GeoPoint(53.14, 8.21)
    private val now = Instant.parse("2026-12-26T12:00:00Z")

    private val state: NearbyState = run {
        val station = Station(
            StationId("a"), Operator("Muster AG"), Address("Weg 1", "26121", "Oldenburg"), home,
            listOf(ChargePoint(EvseId.of("a"), listOf(Connector(PlugType.CCS, Power.kilowatts(150))), StatusReport(PointState.Free, now))),
        )
        val snapshot = StationSnapshot(listOf(station), SearchArea(home, Distance(20_000.0)), now)
        NearbyState(overview = NearbyOverview.of(snapshot, home, Preferences(), now))
    }

    private val opened = mutableListOf<Menu>()
    private val actions = object : NearbyActions {
        override fun open(id: StationId) = Unit
        override fun goTo(menu: Menu) { opened += menu }
        override fun show(view: NearbyView) = Unit
        override fun changeNeed(need: ChargingNeed) = Unit
        override fun refresh() = Unit
        override fun askForLocation() = Unit
        override fun searchAt(place: GeoPoint) = Unit
        override fun backToMe() = Unit
    }

    @Test fun `über Liste und Karte führt derselbe Knopf in die Einstellungen`() {
        var view by mutableStateOf(NearbyView.LIST)
        compose.setContent { Header(state, Preferences(), view, actions) }
        compose.onNodeWithContentDescription("Einstellungen").performClick()
        view = NearbyView.MAP
        compose.onNodeWithContentDescription("Einstellungen").performClick()
        compose.onNodeWithText("Betreiber").performClick()
        compose.runOnIdle { assertEquals(listOf(Menu.SETTINGS, Menu.SETTINGS, Menu.OPERATOR_FILTER), opened) }
    }

    @Test fun `stehen Liste und Karte nebeneinander, gibt es nichts umzuschalten`() {
        compose.setContent { Header(state, Preferences(), view = null, actions) }
        compose.onNodeWithText("Karte").assertDoesNotExist()
        compose.onNodeWithText("Betreiber").assertIsDisplayed()
    }

    @Test fun `nebeneinander nur, wenn beide genug Platz haben`() {
        assertEquals("Handy hochkant", null, listWidthBesideMap(411.dp))
        for (window in listOf(600.dp, 914.dp, 1280.dp)) {
            val list = listWidthBesideMap(window)!!
            assertTrue("$window", list >= 300.dp && window - list >= 300.dp)
        }
    }

    @Test fun `das Menü nennt die Auswahl und führt zu beiden Seiten`() {
        var isBack = false
        compose.setContent {
            SettingsMenu(MyTariffsState(available = emptyList()), PreferredOperators(setOf("Süd", "Nord")), onOpen = { opened += it }, onBack = { isBack = true })
        }
        compose.onNodeWithText("Keine gewählt").assertIsDisplayed()
        compose.onNodeWithText("Nord, Süd").assertIsDisplayed()
        compose.onNodeWithText("Meine Tarife").performClick()
        compose.onNodeWithText("Bevorzugte Betreiber").performClick()
        compose.onNodeWithContentDescription("Zurück").performClick()
        compose.runOnIdle {
            assertEquals(listOf(Menu.TARIFFS, Menu.PREFERRED_OPERATORS), opened)
            assertEquals(true, isBack)
        }
    }

    @Test fun `bevorzugte Betreiber lassen sich wählen und abwählen, auch ohne Station im Umkreis`() {
        var preferred by mutableStateOf(PreferredOperators(setOf("Woanders")))
        compose.setContent { PreferredOperatorChoice(preferred, state.overview!!.operators, { preferred = it }, onBack = {}) }
        compose.onNodeWithText("Muster").assertIsOff().performClick()
        compose.onNodeWithText("Muster").assertIsOn()
        compose.onNodeWithText("Woanders").assertIsOn().performClick()
        compose.runOnIdle { assertEquals(setOf("Muster"), preferred.names) }
        compose.onNodeWithText("Keine bevorzugen").performClick()
        compose.runOnIdle { assertEquals(PreferredOperators.NONE, preferred) }
    }

    @Test fun `ohne geladene Stationen sagt die Seite, warum keine Betreiber da sind`() {
        compose.setContent { PreferredOperatorChoice(PreferredOperators.NONE, inReach = null, {}, onBack = {}) }
        compose.onNodeWithText(Wording.OPERATORS_NOT_LOADED).assertIsDisplayed()
    }
}
