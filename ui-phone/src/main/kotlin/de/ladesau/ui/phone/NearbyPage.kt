package de.ladesau.ui.phone

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.ladesau.domain.model.Preferences
import de.ladesau.presentation.MyTariffsState
import de.ladesau.presentation.SearchState
import de.ladesau.ui.map.MapCamera

/** Ab dieser Breite haben Liste und Karte nebeneinander Platz: quer gehaltene Handys, Faltgeräte, Tablets. */
private val BOTH_FROM = 600.dp

/** So breit ist die Liste neben der Karte. `null`: zu schmal für beide. */
internal fun listWidthBesideMap(window: Dp): Dp? = if (window < BOTH_FROM) null else (window * 0.42f).coerceIn(300.dp, 400.dp)

/**
 * Die Startseite: Liste oder Karte, bei genug Breite beide nebeneinander.
 *
 * @param view gilt nur, wenn nicht beide Platz haben
 * @param listPlaces hält die Liste an ihrer Stelle, je Suchort
 */
@Composable
internal fun NearbyPage(
    search: SearchState,
    preferences: Preferences,
    tariffs: MyTariffsState,
    view: NearbyView,
    camera: MapCamera?,
    onCamera: (MapCamera) -> Unit,
    listPlaces: SaveableStateHolder,
    actions: NearbyActions,
) {
    val window = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val listWidth = listWidthBesideMap(window)
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { insets ->
        val whole = Modifier.fillMaxSize().padding(insets)
        val list = @Composable { modifier: Modifier ->
            listPlaces.SaveableStateProvider("${search.place}") {
                NearbyList(search, preferences, tariffs, hasSwitch = listWidth == null, actions, modifier)
            }
        }
        when {
            listWidth != null -> Row(whole) {
                list(Modifier.width(listWidth).fillMaxHeight())
                NearbyMap(search, camera, onCamera, actions, Modifier.weight(1f).fillMaxHeight())
            }
            view == NearbyView.LIST -> list(whole)
            else -> NearbyMapPage(search, preferences, camera, onCamera, actions, whole)
        }
    }
}
