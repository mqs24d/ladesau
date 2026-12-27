package de.ladesau.ui.phone

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import de.ladesau.domain.model.ChargingNeed
import de.ladesau.domain.model.GeoPoint
import de.ladesau.domain.model.Station
import de.ladesau.domain.model.StationId
import de.ladesau.presentation.MyPreferences
import de.ladesau.presentation.MyPreferencesProvider
import de.ladesau.presentation.MyTariffs
import de.ladesau.presentation.MyTariffsProvider
import de.ladesau.presentation.StationLinks
import de.ladesau.presentation.StationSearch
import de.ladesau.presentation.StationSearchProvider
import de.ladesau.ui.map.MapCamera
import de.ladesau.ui.phone.PageTrail.AboutStation
import de.ladesau.ui.phone.PageTrail.Details
import de.ladesau.ui.phone.PageTrail.Menu
import de.ladesau.ui.phone.PageTrail.OnMap
import kotlinx.coroutines.launch

public class PhoneActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val search = (application as StationSearchProvider).stationSearch
        // Frisch geöffnet geht es immer um deine Umgebung, nicht um die Suche von gestern.
        if (savedInstanceState == null) search.backToMe()
        val myPreferences = (application as MyPreferencesProvider).myPreferences
        val myTariffs = (application as MyTariffsProvider).myTariffs
        lifecycleScope.launch { myTariffs.load() }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { search.keepFresh() }
        }
        setContent { LadesauTheme { Pages(search, myPreferences, myTariffs) } }
    }

    /** Zeigt die Seite, zu der dich dein Weg geführt hat, sonst Liste oder Karte. */
    @Composable
    private fun Pages(search: StationSearch, myPreferences: MyPreferences, myTariffs: MyTariffs) {
        val found by search.state.collectAsStateWithLifecycle(search.current)
        val preferences by myPreferences.state.collectAsStateWithLifecycle()
        val tariffs by myTariffs.state.collectAsStateWithLifecycle()
        val state = found.nearby
        val isElsewhere = found.place != null
        var trail by rememberSaveable { mutableStateOf(PageTrail()) }
        var view by rememberSaveable { mutableStateOf(NearbyView.LIST) }
        var camera by rememberSaveable { mutableStateOf<MapCamera?>(null) }
        // Hält die Liste an ihrer Stelle, während eine andere Seite zu sehen ist.
        val listPlaces = rememberSaveableStateHolder()
        val scope = rememberCoroutineScope()
        val askForLocation = rememberLauncherForActivityResult(RequestMultiplePermissions()) { scope.launch { search.refresh() } }

        val page = trail.current
        val station = rememberStation(trail.station, state)
        // Der Umkreis ist da, die Station aber nicht, und wir kennen sie auch nicht von vorhin: Der Schritt führt ins Leere.
        val isLost = page is AboutStation && station == null && state.overview != null && !state.isRefreshing
        LaunchedEffect(isLost, page) { if (isLost) trail = trail.back() }

        val back = { trail = trail.back() }
        BackHandler(enabled = page != null || isElsewhere) { if (page != null) back() else search.backToMe() }
        when {
            page == Menu.SETTINGS -> SettingsMenu(tariffs, preferences.preferredOperators, onOpen = { trail = trail.goTo(it) }, onBack = back)
            page == Menu.TARIFFS -> TariffChoice(tariffs, myTariffs::choose, onBack = back)
            page == Menu.OPERATOR_FILTER -> OperatorChoice(
                preferences.operatorFilter, state.overview?.operators,
                onFilter = { myPreferences.change { copy(operatorFilter = it) } }, onBack = back,
            )
            page == Menu.PREFERRED_OPERATORS -> PreferredOperatorChoice(
                preferences.preferredOperators, state.overview?.operators,
                onPreferred = { myPreferences.change { copy(preferredOperators = it) } }, onBack = back,
            )
            page is OnMap -> StationOnMapPage(
                found, station, page.camera, onCamera = { trail = trail.moveCamera(it) }, onOpen = { trail = trail.open(it) }, onBack = back,
            )
            page is Details && station != null -> StationDetail(
                station, tariffs, isElsewhere, onBack = back, onNavigate = { navigateTo(station.station) },
                onShowOnMap = { trail = trail.showOnMap(station.station) }, onTariffs = { trail = trail.goTo(Menu.TARIFFS) },
            )
            else -> {
                val actions = object : NearbyActions {
                    // Von hier beginnt der Weg neu, auch wenn er noch auf eine Station wartet, die nicht geladen ist.
                    override fun open(id: StationId) { trail = PageTrail().open(id) }
                    override fun goTo(menu: Menu) { trail = PageTrail().goTo(menu) }
                    override fun show(view: NearbyView) = switchTo(view)
                    override fun changeNeed(need: ChargingNeed) = myPreferences.change { copy(need = need) }
                    override fun refresh() { scope.launch { search.refresh() } }
                    override fun askForLocation() = askForLocation.launch(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION))
                    override fun searchAt(place: GeoPoint) = search.searchAt(place)
                    override fun backToMe() = search.backToMe()
                    private fun switchTo(chosen: NearbyView) { view = chosen }
                }
                when (view) {
                    NearbyView.LIST -> listPlaces.SaveableStateProvider("${found.place}") {
                        NearbyList(state, preferences, isElsewhere, tariffs, actions)
                    }
                    NearbyView.MAP -> NearbyMapPage(found, preferences, camera, onCamera = { camera = it }, actions)
                }
            }
        }
    }

    private fun navigateTo(station: Station) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(StationLinks.phoneMap(station))))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Keine Karten-App gefunden", Toast.LENGTH_LONG).show()
        }
    }
}
