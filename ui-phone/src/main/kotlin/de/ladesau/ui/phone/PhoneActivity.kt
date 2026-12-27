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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import de.ladesau.domain.model.Station
import de.ladesau.domain.model.StationId
import de.ladesau.presentation.MyTariffsProvider
import de.ladesau.presentation.StationLinks
import de.ladesau.presentation.StationSearchProvider
import de.ladesau.ui.map.MapCamera
import kotlinx.coroutines.launch

class PhoneActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val search = (application as StationSearchProvider).stationSearch
        // Frisch geöffnet geht es immer um deine Umgebung, nicht um die Suche von gestern.
        if (savedInstanceState == null) search.backToMe()
        val myTariffs = (application as MyTariffsProvider).myTariffs
        lifecycleScope.launch { myTariffs.load() }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { search.keepFresh() }
        }
        setContent {
            LadesauTheme {
                val found by search.state.collectAsStateWithLifecycle(search.current)
                val state = found.nearby
                val isElsewhere = found.place != null
                val tariffs by myTariffs.state.collectAsStateWithLifecycle()
                var isChoosingTariffs by rememberSaveable { mutableStateOf(false) }
                val onTariffs = { isChoosingTariffs = true }
                var isChoosingOperators by rememberSaveable { mutableStateOf(false) }
                val onOperators = { isChoosingOperators = true }
                var isInSettings by rememberSaveable { mutableStateOf(false) }
                val onSettings = { isInSettings = true }
                var isChoosingPreferred by rememberSaveable { mutableStateOf(false) }
                var openStationId by rememberSaveable { mutableStateOf<String?>(null) }
                var view by rememberSaveable { mutableStateOf(NearbyView.LIST) }
                var camera by rememberSaveable { mutableStateOf<MapCamera?>(null) }
                val scope = rememberCoroutineScope()
                val refresh: () -> Unit = { scope.launch { search.refresh() } }
                val askForLocation = rememberLauncherForActivityResult(RequestMultiplePermissions()) { refresh() }

                val open = state.overview?.stations?.find { it.station.id.value == openStationId }
                if (isChoosingTariffs) {
                    BackHandler { isChoosingTariffs = false }
                    TariffChoice(tariffs, myTariffs::choose, onBack = { isChoosingTariffs = false })
                } else if (isChoosingOperators) {
                    BackHandler { isChoosingOperators = false }
                    OperatorChoice(state, search::changeOperatorFilter, onBack = { isChoosingOperators = false })
                } else if (isChoosingPreferred) {
                    BackHandler { isChoosingPreferred = false }
                    PreferredOperatorChoice(state, search::changePreferredOperators, onBack = { isChoosingPreferred = false })
                } else if (isInSettings) {
                    BackHandler { isInSettings = false }
                    SettingsMenu(tariffs, state.preferredOperators, onTariffs, { isChoosingPreferred = true }, onBack = { isInSettings = false })
                } else if (open != null) {
                    BackHandler { openStationId = null }
                    StationDetail(open, tariffs, isElsewhere, onBack = { openStationId = null }, onNavigate = { navigateTo(open.station) }, onTariffs)
                } else {
                    BackHandler(enabled = isElsewhere) { search.backToMe() }
                    val onAskForLocation = { askForLocation.launch(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)) }
                    val onOpen = { id: StationId -> openStationId = id.value }
                    when (view) {
                        NearbyView.LIST -> NearbyList(
                            state, isElsewhere, search::backToMe, tariffs, onOpen, search::changeNeed, refresh, onAskForLocation,
                            { view = it }, onTariffs, onOperators, onSettings,
                        )
                        NearbyView.MAP -> NearbyMapPage(
                            found, camera, { camera = it }, search::searchAt, search::backToMe, onOpen, search::changeNeed, refresh,
                            onAskForLocation, { view = it }, onOperators, onSettings,
                        )
                    }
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
