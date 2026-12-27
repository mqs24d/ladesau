package de.ladesau.ui.car

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import androidx.car.app.AppManager
import androidx.car.app.CarAppService
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import de.ladesau.presentation.MyTariffs
import de.ladesau.presentation.MyTariffsProvider
import de.ladesau.presentation.NearbyStations
import de.ladesau.presentation.NearbyStationsProvider
import kotlinx.coroutines.launch

/** Einstieg für Android Auto. */
public class LadesauCarService : CarAppService() {
    override fun createHostValidator(): HostValidator =
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        } else {
            HostValidator.Builder(applicationContext)
                .addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample)
                .build()
        }

    @Deprecated("Deprecated in Java")
    override fun onCreateSession(): Session = 
        CarSession((application as NearbyStationsProvider).nearbyStations, (application as MyTariffsProvider).myTariffs)
}

internal class CarSession(private val nearby: NearbyStations, private val tariffs: MyTariffs) : Session() {
    /** Nur wo Android Auto eine eigene Karte neben der Liste erlaubt. */
    private var map: CarMap? = null

    override fun onCreateScreen(intent: Intent): Screen {
        lifecycleScope.launch { tariffs.load() }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { nearby.keepFresh() }
        }
        if (carContext.allowsOwnMap()) {
            map = CarMap(carContext, lifecycle).also {
                carContext.getCarService(AppManager::class.java).setSurfaceCallback(it)
            }
        }
        return NearbyScreen(carContext, nearby, tariffs, showOnMap = { map?.show(it) })
    }

    override fun onCarConfigurationChanged(newConfiguration: Configuration) {
        map?.updateDarkMode()
    }
}
