package de.ladesau.ui.car

import android.content.Intent
import android.net.Uri
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.HostException
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.lifecycle.lifecycleScope
import de.ladesau.domain.model.Station
import de.ladesau.domain.model.StationId
import de.ladesau.domain.rules.NearbyStation
import de.ladesau.presentation.NearbyStations
import de.ladesau.presentation.StationLinks
import de.ladesau.presentation.Wording
import kotlinx.coroutines.launch

/** Eine Station im Auto. Alle Zeilentitel sind fest, damit Aktualisierungen nicht als Schritt zählen. */
@Suppress("DEPRECATION") // setTitle/setHeaderAction, damit es ab Car-API 1 läuft
internal class StationScreen(
    carContext: CarContext,
    private val nearby: NearbyStations,
    private val stationId: StationId,
) : Screen(carContext) {

    init {
        lifecycleScope.launch { nearby.state.collect { invalidate() } }
    }

    override fun onGetTemplate(): Template {
        val station = nearby.state.value.overview?.stations?.find { it.station.id == stationId }
            ?: return MessageTemplate.Builder("Diese Station liegt nicht mehr im Umkreis.")
                .setTitle("Ladesau").setHeaderAction(Action.BACK).build()

        val limit = carContext.getCarService(ConstraintManager::class.java)
            .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_PANE)
        val pane = Pane.Builder()
        rows(station, limit).forEach { (title, text) -> pane.addRow(Row.Builder().setTitle(title).addText(text).build()) }
        pane.addAction(Action.Builder().setTitle("Navigation").setOnClickListener { navigateTo(station.station) }.build())
        return PaneTemplate.Builder(pane.build())
            .setTitle(Wording.title(station.station))
            .setHeaderAction(Action.BACK)
            .build()
    }

    private fun navigateTo(station: Station) {
        try {
            carContext.startCarApp(Intent(CarContext.ACTION_NAVIGATE, Uri.parse(StationLinks.carNavigation(station))))
        } catch (_: HostException) {
            CarToast.makeText(carContext, "Navigation nicht verfügbar", CarToast.LENGTH_LONG).show()
        }
    }

    companion object {
        /** Je Ladepunkt eine Zeile, wenn alle passen; sonst eine Zusammenfassung. */
        internal fun rows(station: NearbyStation, limit: Int): List<Pair<String, String>> =
            if (station.points.size <= limit) {
                station.points.mapIndexed { index, it ->
                    "Punkt ${index + 1}" to "${Wording.point(it)} · ${Wording.pointEquipment(it)}"
                }
            } else {
                listOf(
                    "Belegung" to Wording.availability(station.availability),
                    "Belegt seit" to (Wording.occupiedDurations(station.points) ?: "keine Angabe"),
                    "Leistung" to "bis ${Wording.power(station.maxPower)}",
                )
            }
    }
}
