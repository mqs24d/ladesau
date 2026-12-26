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
import de.ladesau.presentation.NearbyStationsProvider
import de.ladesau.presentation.StationLinks
import de.ladesau.ui.map.MapCamera
import kotlinx.coroutines.launch

class PhoneActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val nearby = (application as NearbyStationsProvider).nearbyStations
        val myTariffs = (application as MyTariffsProvider).myTariffs
        lifecycleScope.launch { myTariffs.load() }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { nearby.keepFresh() }
        }
        setContent {
            LadesauTheme {
                val state by nearby.state.collectAsStateWithLifecycle()
                val tariffs by myTariffs.state.collectAsStateWithLifecycle()
                var isChoosingTariffs by rememberSaveable { mutableStateOf(false) }
                val onTariffs = { isChoosingTariffs = true }
                var isChoosingOperators by rememberSaveable { mutableStateOf(false) }
                val onOperators = { isChoosingOperators = true }
                var openStationId by rememberSaveable { mutableStateOf<String?>(null) }
                var view by rememberSaveable { mutableStateOf(NearbyView.LIST) }
                var camera by rememberSaveable { mutableStateOf<MapCamera?>(null) }
                val scope = rememberCoroutineScope()
                val refresh: () -> Unit = { scope.launch { nearby.refresh(force = true) } }
                val askForLocation = rememberLauncherForActivityResult(RequestMultiplePermissions()) { refresh() }

                val open = state.overview?.stations?.find { it.station.id.value == openStationId }
                if (isChoosingTariffs) {
                    BackHandler { isChoosingTariffs = false }
                    TariffChoice(tariffs, myTariffs::choose, onBack = { isChoosingTariffs = false })
                } else if (isChoosingOperators) {
                    BackHandler { isChoosingOperators = false }
                    OperatorChoice(state, nearby::changeOperatorFilter, onBack = { isChoosingOperators = false })
                } else if (open != null) {
                    BackHandler { openStationId = null }
                    StationDetail(open, tariffs, onBack = { openStationId = null }, onNavigate = { navigateTo(open.station) }, onTariffs)
                } else {
                    val onAskForLocation = { askForLocation.launch(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)) }
                    val onOpen = { id: StationId -> openStationId = id.value }
                    when (view) {
                        NearbyView.LIST -> NearbyList(
                            state, tariffs, onOpen, nearby::changeNeed, refresh, onAskForLocation, { view = it }, onTariffs, onOperators,
                        )
                        NearbyView.MAP -> NearbyMapPage(
                            state, camera, { camera = it }, onOpen, nearby::changeNeed, refresh, onAskForLocation, { view = it }, onOperators,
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
