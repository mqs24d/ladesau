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
import de.ladesau.domain.model.*
import de.ladesau.domain.port.StationSnapshot
import de.ladesau.domain.rules.NearbyOverview
import de.ladesau.presentation.MyTariffsState
import de.ladesau.presentation.NearbyState
import de.ladesau.presentation.Wording
import org.junit.Assert.assertEquals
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

    private fun state(preferred: PreferredOperators): NearbyState {
        val station = Station(
            StationId("a"), Operator("Muster AG"), Address("Weg 1", "26121", "Oldenburg"), home,
            listOf(ChargePoint(EvseId.of("a"), listOf(Connector(PlugType.CCS, Power.kilowatts(150))), StatusReport(PointState.Free, now))),
        )
        val snapshot = StationSnapshot(listOf(station), SearchArea(home, Distance(20_000.0)), now)
        return NearbyState(overview = NearbyOverview.of(snapshot, home, ChargingNeed.DEFAULT, now), preferredOperators = preferred)
    }

    @Test fun `über Liste und Karte führt derselbe Knopf in die Einstellungen`() {
        var opened = 0
        var view by mutableStateOf(NearbyView.LIST)
        compose.setContent {
            Header(state(PreferredOperators.NONE), view, onView = {}, onNeed = {}, onOperators = {}, onRefresh = {}, onSettings = { opened++ })
        }
        compose.onNodeWithContentDescription("Einstellungen").performClick()
        view = NearbyView.MAP
        compose.onNodeWithContentDescription("Einstellungen").performClick()
        compose.runOnIdle { assertEquals(2, opened) }
    }

    @Test fun `das Menü nennt die Auswahl und führt zu beiden Seiten`() {
        val opened = mutableListOf<String>()
        compose.setContent {
            SettingsMenu(
                MyTariffsState(available = emptyList()), PreferredOperators(setOf("Süd", "Nord")),
                onTariffs = { opened += "Tarife" }, onPreferredOperators = { opened += "Betreiber" }, onBack = { opened += "zurück" },
            )
        }
        compose.onNodeWithText("Keine gewählt").assertIsDisplayed()
        compose.onNodeWithText("Nord, Süd").assertIsDisplayed()
        compose.onNodeWithText("Meine Tarife").performClick()
        compose.onNodeWithText("Bevorzugte Betreiber").performClick()
        compose.onNodeWithText("Zurück").performClick()
        compose.runOnIdle { assertEquals(listOf("Tarife", "Betreiber", "zurück"), opened) }
    }

    @Test fun `bevorzugte Betreiber lassen sich wählen und abwählen, auch ohne Station im Umkreis`() {
        var preferred by mutableStateOf(PreferredOperators(setOf("Woanders")))
        compose.setContent { PreferredOperatorChoice(state(preferred), { preferred = it }, onBack = {}) }
        compose.onNodeWithText("Muster").assertIsOff().performClick()
        compose.onNodeWithText("Muster").assertIsOn()
        compose.onNodeWithText("Woanders").assertIsOn().performClick()
        compose.runOnIdle { assertEquals(setOf("Muster"), preferred.names) }
        compose.onNodeWithText("Keine bevorzugen").performClick()
        compose.runOnIdle { assertEquals(PreferredOperators.NONE, preferred) }
    }

    @Test fun `ohne geladene Stationen sagt die Seite, warum keine Betreiber da sind`() {
        compose.setContent { PreferredOperatorChoice(NearbyState(), {}, onBack = {}) }
        compose.onNodeWithText(Wording.OPERATORS_NOT_LOADED).assertIsDisplayed()
    }
}
