package de.ladesau.ui.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.Header
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Template
import androidx.car.app.annotations.RequiresCarApi
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withStarted
import de.ladesau.presentation.NearbyStations
import kotlinx.coroutines.launch

/**
 * Steht kurz da, während du selbst aktualisierst, und kehrt dann zur Liste zurück.
 *
 * Neben der eigenen Karte zählt eine neu sortierte Liste sonst als Schritt, auch nach einem Druck auf
 * die Schaltfläche. Nach einem „Zurück" darf die Liste dagegen beliebig anders aussehen, und der
 * Schritt für diesen Bildschirm wird wieder gutgeschrieben.
 */
@RequiresCarApi(7)
internal class RefreshScreen(
    carContext: CarContext,
    nearby: NearbyStations,
    onRefreshed: () -> Unit,
) : Screen(carContext) {
    init {
        lifecycleScope.launch {
            // Der Abruf kann fertig sein, bevor der Bildschirm auf dem Stapel liegt. Dann bliebe finish() ohne Wirkung.
            lifecycle.withStarted {}
            nearby.refresh(force = true)
            onRefreshed()
            finish()
        }
    }

    override fun onGetTemplate(): Template = MessageTemplate.Builder("Die Liste wird aktualisiert …")
        .setHeader(Header.Builder().setTitle("Ladesau").setStartHeaderAction(Action.BACK).build())
        .setLoading(true)
        .build()
}
