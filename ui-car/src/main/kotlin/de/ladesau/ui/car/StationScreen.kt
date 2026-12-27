package de.ladesau.ui.car

import android.content.Intent
import android.net.Uri
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.HostException
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Header
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.lifecycleScope
import de.ladesau.domain.model.Station
import de.ladesau.domain.model.StationId
import de.ladesau.domain.rules.AssessedPoint
import de.ladesau.domain.rules.NearbyStation
import de.ladesau.domain.rules.PointAssessment
import de.ladesau.domain.rules.PriceComparison
import de.ladesau.domain.rules.StationPrice
import de.ladesau.presentation.MyTariffs
import de.ladesau.presentation.NearbyState
import de.ladesau.presentation.NearbyStations
import de.ladesau.presentation.StationLinks
import de.ladesau.presentation.Wording
import de.ladesau.ui.map.MapContent
import de.ladesau.ui.map.MarkerStatus
import de.ladesau.ui.map.StationMarker
import de.ladesau.ui.map.highlighting
import de.ladesau.ui.map.marker
import kotlinx.coroutines.launch
import java.time.Duration

/**
 * Eine Station im Auto. Alle Zeilentitel sind fest, damit Aktualisierungen nicht als Schritt zählen.
 *
 * Wo es unsere eigene Karte gibt, steht sie daneben und hebt die Station hervor. Ein eigener Bildschirm
 * dafür wäre ein Schritt mehr, und den lässt [PinnedOrder] nicht übrig.
 */
@Suppress("DEPRECATION") // setTitle/setHeaderAction, damit es ab Car-API 1 läuft
internal class StationScreen(
    carContext: CarContext,
    private val nearby: NearbyStations,
    private val tariffs: MyTariffs,
    private val stationId: StationId,
    /** Die Markierungen der Liste, aus der du kommst. */
    private val listed: List<StationMarker> = emptyList(),
    private val showOnMap: (MapContent) -> Unit = {},
) : Screen(carContext) {

    init {
        lifecycleScope.launch { nearby.state.collect { invalidate() } }
        lifecycleScope.launch { tariffs.state.collect { invalidate() } }
    }

    override fun onGetTemplate(): Template {
        val state = nearby.state.value
        val station = state.overview?.stations?.find { it.station.id == stationId }
            ?: return MessageTemplate.Builder("Diese Station liegt nicht mehr im Umkreis.")
                .setTitle("Ladesau").setHeaderAction(Action.BACK).build()

        val limit = carContext.getCarService(ConstraintManager::class.java)
            .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_PANE)
        val besideMap = carContext.allowsOwnMap()
        val pane = Pane.Builder()
        rows(station, tariffs.state.value.priceAt(station), limit, besideMap).forEach { line ->
            pane.addRow(Row.Builder().setTitle(line.title).apply { line.texts.forEach(::addText) }.build())
        }
        val icon = CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_navigation)).build()
        pane.addAction(Action.Builder().setTitle("Navigation").setIcon(icon).setOnClickListener { navigateTo(station.station) }.build())
        if (besideMap) {
            mapAround(station, state)?.let(showOnMap)
            val header = Header.Builder().setTitle(carContext.titleOf(station.station)).setStartHeaderAction(Action.BACK).build()
            return MapWithContentTemplate.Builder()
                .setContentTemplate(PaneTemplate.Builder(pane.build()).setHeader(header).build())
                .build()
        }
        return PaneTemplate.Builder(pane.build())
            .setTitle(Wording.title(station.station))
            .setHeaderAction(Action.BACK)
            .build()
    }

    /** Dieselben Markierungen wie in der Liste, aber mit dem jetzigen Status: Die Liste ruht, solange sie verdeckt ist. */
    private fun mapAround(station: NearbyStation, state: NearbyState): MapContent? {
        val current = state.overview?.stations.orEmpty().associateBy { it.station.id }
        val markers = listed.map { old ->
            current[old.station]?.let { it.marker(old.number, isRecommended = old.isRecommended && it.availability.free > 0) }
                ?: old.copy(status = MarkerStatus.UNKNOWN, isRecommended = false, hasOverstay = false)
        }
        return MapContent(
            markers = markers,
            ownPosition = state.position ?: return null,
            focus = emptyList(),
            takenAt = state.overview?.takenAt,
        ).highlighting(markers.find { it.station == stationId } ?: station.marker())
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
         *
         * @param besideMap Wenig Platz: Was während der Fahrt nicht wegfallen darf, steht am Anfang jeder Textzeile.
         */
        internal fun rows(station: NearbyStation, price: StationPrice?, limit: Int, besideMap: Boolean = false): List<Line> {
            val showsPoints = station.points.size <= limit
            val hasPriceRow = price != null &&
                (if (showsPoints) price.uniform != null && station.points.size < limit else limit > SUMMARY_ROWS)
            val priceRow = if (price != null && hasPriceRow) Line("Preis", priceTexts(price, besideMap)) else null
            val rows = if (showsPoints) {
                station.points.mapIndexed { index, it ->
                    val comparison = if (hasPriceRow) null else price?.points?.get(index)
                    val texts = if (besideMap) {
                        listOf(pointShort(it), equipmentAndPrice(it, comparison)).filter(String::isNotEmpty)
                    } else {
                        listOfNotNull("${Wording.point(it)} · ${Wording.pointEquipment(it)}", comparison?.let(::priceAndNotes))
                    }
                    Line("Punkt ${index + 1}", texts)
                }
            } else {
                val overstay = if (besideMap) longestOverstay(station.points)?.let(Wording::overstayShort) else null
                val durations = Wording.occupiedDurations(station.points) ?: "keine Angabe"
                val priceText: (StationPrice) -> String = if (besideMap) Wording::priceShort else Wording::price
                listOf(
                    Line("Belegung", listOf(Wording.availability(station.availability))),
                    Line("Belegt seit", listOfNotNull(overstay, durations)),
                    Line("Leistung", listOfNotNull("bis ${Wording.power(station.maxPower)}", price?.takeIf { !hasPriceRow }?.let(priceText))),
                )
            }
            return rows + listOfNotNull(priceRow)
        }

        private const val SUMMARY_ROWS = 3

        private fun longestOverstay(points: List<AssessedPoint>): Duration? =
            points.mapNotNull { (it.assessment as? PointAssessment.Occupied.Overstay)?.elapsed }.maxOrNull()

        private fun pointShort(point: AssessedPoint): String =
            longestOverstay(listOf(point))?.let(Wording::overstayShort) ?: Wording.point(point)

        /** Wie in der Liste: Ein bekannter Preis steht vorn, denn nur dort übersteht er das Kürzen. */
        private fun equipmentAndPrice(point: AssessedPoint, comparison: PriceComparison?): String {
            val equipment = Wording.pointEquipment(point)
            if (comparison == null) return equipment
            val price = Wording.comparisonShort(comparison)
            val parts = if (comparison.cheapest != null) listOf(price, equipment) else listOf(equipment, price)
            return (parts + Wording.priceNotes(comparison)).filter(String::isNotEmpty).joinToString(" · ")
        }

        private fun priceTexts(price: StationPrice, besideMap: Boolean): List<String> {
            val comparison = price.uniform ?: return listOf(Wording.price(price))
            val text = if (besideMap) Wording.comparisonShort(comparison) else Wording.price(comparison)
            return listOf(text, Wording.priceNotes(comparison).joinToString(" · ")).filter(String::isNotEmpty)
        }

        private fun priceAndNotes(comparison: PriceComparison): String =
            (listOf(Wording.price(comparison)) + Wording.priceNotes(comparison)).joinToString(" · ")
    }
}
