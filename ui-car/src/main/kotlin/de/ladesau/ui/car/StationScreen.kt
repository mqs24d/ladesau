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
import de.ladesau.domain.rules.PriceComparison
import de.ladesau.domain.rules.StationPrice
import de.ladesau.presentation.MyTariffs
import de.ladesau.presentation.NearbyStations
import de.ladesau.presentation.StationLinks
import de.ladesau.presentation.Wording
import kotlinx.coroutines.launch

/** Eine Station im Auto. Alle Zeilentitel sind fest, damit Aktualisierungen nicht als Schritt zählen. */
@Suppress("DEPRECATION") // setTitle/setHeaderAction, damit es ab Car-API 1 läuft
internal class StationScreen(
    carContext: CarContext,
    private val nearby: NearbyStations,
    private val tariffs: MyTariffs,
    private val stationId: StationId,
) : Screen(carContext) {

    init {
        lifecycleScope.launch { nearby.state.collect { invalidate() } }
        lifecycleScope.launch { tariffs.state.collect { invalidate() } }
    }

    override fun onGetTemplate(): Template {
        val station = nearby.state.value.overview?.stations?.find { it.station.id == stationId }
            ?: return MessageTemplate.Builder("Diese Station liegt nicht mehr im Umkreis.")
                .setTitle("Ladesau").setHeaderAction(Action.BACK).build()

        val limit = carContext.getCarService(ConstraintManager::class.java)
            .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_PANE)
        val pane = Pane.Builder()
        rows(station, tariffs.state.value.priceAt(station), limit).forEach { line ->
            pane.addRow(Row.Builder().setTitle(line.title).apply { line.texts.forEach(::addText) }.build())
        }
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

    /** Android Auto erlaubt unter dem Titel höchstens zwei Texte. */
    internal class Line(val title: String, val texts: List<String>)

    companion object {
        /**
         * Je Ladepunkt eine Zeile, wenn alle passen; sonst eine Zusammenfassung. Der Preis bekommt eine eigene
         * Zeile, solange dafür kein Ladepunkt weichen muss. Sonst steht er unter den Angaben der Ladepunkte.
         */
        internal fun rows(station: NearbyStation, price: StationPrice?, limit: Int): List<Line> {
            val showsPoints = station.points.size <= limit
            val hasPriceRow = price != null &&
                (if (showsPoints) price.uniform != null && station.points.size < limit else limit > SUMMARY_ROWS)
            val priceRow = if (price != null && hasPriceRow) Line("Preis", priceTexts(price)) else null
            val rows = if (showsPoints) {
                station.points.mapIndexed { index, it ->
                    val priceHere = if (price != null && !hasPriceRow) priceAndNotes(price.points[index]) else null
                    Line("Punkt ${index + 1}", listOfNotNull("${Wording.point(it)} · ${Wording.pointEquipment(it)}", priceHere))
                }
            } else {
                listOf(
                    Line("Belegung", listOf(Wording.availability(station.availability))),
                    Line("Belegt seit", listOf(Wording.occupiedDurations(station.points) ?: "keine Angabe")),
                    Line("Leistung", listOfNotNull("bis ${Wording.power(station.maxPower)}", price?.takeIf { !hasPriceRow }?.let(Wording::price))),
                )
            }
            return rows + listOfNotNull(priceRow)
        }

        private const val SUMMARY_ROWS = 3

        private fun priceTexts(price: StationPrice): List<String> {
            val comparison = price.uniform ?: return listOf(Wording.price(price))
            return listOf(Wording.price(comparison), Wording.priceNotes(comparison).joinToString(" · ")).filter(String::isNotEmpty)
        }

        private fun priceAndNotes(comparison: PriceComparison): String =
            (listOf(Wording.price(comparison)) + Wording.priceNotes(comparison)).joinToString(" · ")
    }
}
