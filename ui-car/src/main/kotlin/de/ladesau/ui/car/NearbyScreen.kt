package de.ladesau.ui.car

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.text.SpannableString
import android.text.Spanned
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarLocation
import androidx.car.app.model.Distance
import androidx.car.app.model.DistanceSpan
import androidx.car.app.model.ItemList
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Metadata
import androidx.car.app.model.ParkedOnlyOnClickListener
import androidx.car.app.model.Place
import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.model.PlaceMarker
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.lifecycle.lifecycleScope
import de.ladesau.domain.rules.NearbyOverview
import de.ladesau.domain.rules.NearbyStation
import de.ladesau.presentation.NearbyStations
import de.ladesau.presentation.Problem
import de.ladesau.presentation.Wording
import kotlinx.coroutines.launch

/** Startbildschirm im Auto: Liste und Karte, Empfehlung als erste Zeile. */
@Suppress("DEPRECATION") // Googles fertige Listenkarte; eine eigene Karte folgt in Phase 3.
internal class NearbyScreen(carContext: CarContext, private val nearby: NearbyStations) : Screen(carContext) {
    private val order = PinnedOrder()

    init {
        lifecycleScope.launch { nearby.state.collect { invalidate() } }
    }

    override fun onGetTemplate(): Template {
        val state = nearby.state.value
        val overview = state.overview
        val problem = state.problem
        return when {
            overview != null -> stationList(overview)
            problem != null -> problemMessage(problem)
            else -> PlaceListMapTemplate.Builder().setTitle(TITLE).setHeaderAction(Action.APP_ICON).setLoading(true).build()
        }
    }

    private fun stationList(overview: NearbyOverview): Template {
        val limit = carContext.getCarService(ConstraintManager::class.java)
            .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_PLACE_LIST)
        val items = ItemList.Builder().setNoItemsMessage(Wording.nothingFound(overview))
        order.arrange(overview, limit).forEachIndexed { index, station ->
            items.addItem(row(index + 1, station, isRecommended = station == overview.recommendation?.station))
        }
        return PlaceListMapTemplate.Builder()
            .setTitle(TITLE)
            .setHeaderAction(Action.APP_ICON)
            .setItemList(items.build())
            .setCurrentLocationEnabled(true)
            .setOnContentRefreshListener {
                order.release()
                invalidate()
                retry()
            }
            .build()
    }

    private fun row(number: Int, station: NearbyStation, isRecommended: Boolean): Row {
        val status = Wording.availability(station.availability)
        val position = station.station.position
        val marker = PlaceMarker.Builder()
            .setLabel(number.toString())
            .setColor(if (station.availability.free > 0) CarColor.GREEN else CarColor.SECONDARY)
            .build()
        // Eine Zeile fasst neben der Karte nur rund 17 Zeichen.
        return Row.Builder()
            .setTitle(Wording.title(station.station))
            .addText(if (isRecommended) "Hinfahren · ${station.availability.free} frei" else status)
            .addText(
                withDistance(
                    station,
                    listOfNotNull(
                        Wording.power(station.maxPower),
                        // Nur wenn nichts frei ist, hilft die Belegungsdauer weiter. Sonst kostet sie nur Platz.
                        Wording.longestOccupied(station.points).takeIf { station.availability.free == 0 },
                    ).joinToString(" · "),
                ),
            )
            .setMetadata(
                Metadata.Builder()
                    .setPlace(Place.Builder(CarLocation.create(position.latitude, position.longitude)).setMarker(marker).build())
                    .build(),
            )
            .setBrowsable(true)
            .setOnClickListener { screenManager.push(StationScreen(carContext, nearby, station.station.id)) }
            .build()
    }

    /** Android Auto verlangt die Entfernung als eigenes Element, damit es sie selbst formatieren kann. */
    private fun withDistance(station: NearbyStation, text: String) = SpannableString("  · $text").apply {
        val distance = Distance.create(station.distance.meters / 1_000, Distance.UNIT_KILOMETERS_P1)
        setSpan(DistanceSpan.create(distance), 0, 1, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
    }

    private fun retry() {
        lifecycleScope.launch { nearby.refresh(force = true) }
    }

    private fun problemMessage(problem: Problem): Template {
        val action = if (problem == Problem.LOCATION_PERMISSION_MISSING) {
            Action.Builder().setTitle("Freigeben").setOnClickListener(
                ParkedOnlyOnClickListener.create {
                    carContext.requestPermissions(listOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)) { _, _ -> retry() }
                },
            )
        } else {
            Action.Builder().setTitle("Erneut versuchen").setOnClickListener { retry() }
        }
        return MessageTemplate.Builder(Wording.problem(problem))
            .setTitle(TITLE)
            .setHeaderAction(Action.APP_ICON)
            .addAction(action.build())
            .build()
    }

    private companion object {
        const val TITLE = "Ladesau"
    }
}
