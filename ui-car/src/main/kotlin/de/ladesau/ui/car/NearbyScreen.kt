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
import androidx.car.app.model.CarIcon
import androidx.car.app.model.CarLocation
import androidx.car.app.model.Distance
import androidx.car.app.model.DistanceSpan
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Metadata
import androidx.car.app.model.ParkedOnlyOnClickListener
import androidx.car.app.model.Place
import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.model.PlaceMarker
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.car.app.versioning.CarAppApiLevels
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.lifecycleScope
import de.ladesau.domain.model.GeoPoint
import de.ladesau.domain.rules.NearbyOverview
import de.ladesau.domain.rules.NearbyStation
import de.ladesau.presentation.MyTariffs
import de.ladesau.presentation.NearbyStations
import de.ladesau.presentation.Problem
import de.ladesau.presentation.Wording
import de.ladesau.ui.map.MapContent
import de.ladesau.ui.map.MarkerIcon
import de.ladesau.ui.map.MarkerStatus
import de.ladesau.ui.map.StationMarker
import de.ladesau.ui.map.focusOn
import de.ladesau.ui.map.marker
import kotlinx.coroutines.launch

/**
 * Startbildschirm im Auto: Liste und Karte, Empfehlung als erste Zeile.
 *
 * Ab Car-API 7 steht neben der Liste unsere eigene Karte, davor Googles fertige Listenkarte.
 * Zeilen und Reihenfolge sind in beiden Fällen gleich.
 */
@Suppress("DEPRECATION") // PlaceListMapTemplate für Autos ohne eigene Karte
internal class NearbyScreen(
    carContext: CarContext,
    private val nearby: NearbyStations,
    private val tariffs: MyTariffs,
    private val showOnMap: (MapContent) -> Unit = {},
    private val refreshIsFree: () -> Boolean = { carContext.allowsFreeRefresh() },
) : Screen(carContext) {
    private val order = PinnedOrder()

    init {
        lifecycleScope.launch { nearby.state.collect { invalidate() } }
        lifecycleScope.launch { tariffs.state.collect { invalidate() } }
    }

    override fun onGetTemplate(): Template {
        val state = nearby.state.value
        val overview = state.overview
        val position = state.position
        val problem = state.problem
        return when {
            overview != null && position != null -> stationList(overview, position, isComplete = !state.isRefreshing)
            problem != null -> problemMessage(problem)
            else -> loading()
        }
    }

    private fun loading(): Template = if (carContext.allowsOwnMap()) {
        withOwnMap(ListTemplate.Builder().setHeader(Header.Builder().setTitle(TITLE).setStartHeaderAction(Action.APP_ICON).build()).setLoading(true))
    } else {
        PlaceListMapTemplate.Builder().setTitle(TITLE).setHeaderAction(Action.APP_ICON).setLoading(true).build()
    }

    private fun stationList(overview: NearbyOverview, position: GeoPoint, isComplete: Boolean): Template {
        val arrangement = order.arrange(overview, position, rowLimit(), refreshIsFree(), isComplete)
        val lines = arrangement.rows.mapIndexed { index, station -> line(index, station, arrangement) }
        val items = ItemList.Builder().setNoItemsMessage(Wording.nothingFound(overview))
        val markers = lines.map { it.marker }
        lines.forEach { items.addItem(row(it, markers)) }
        if (!carContext.allowsOwnMap()) {
            return PlaceListMapTemplate.Builder()
                .setTitle(TITLE)
                .setHeaderAction(Action.APP_ICON)
                .setItemList(items.build())
                .setCurrentLocationEnabled(true)
                .setOnContentRefreshListener { sortAndRefresh() }
                .build()
        }
        // Was nicht mehr im Umkreis liegt, darf den Ausschnitt nicht in die Länge ziehen.
        val inReach = lines.filter { it.station.station.id !in arrangement.outOfReach }
        showOnMap(
            MapContent(
                markers = markers,
                ownPosition = position,
                focus = focusOn(position, inReach.map { it.marker }),
                takenAt = overview.takenAt,
            ),
        )
        val header = Header.Builder()
            .setTitle(TITLE)
            .setStartHeaderAction(Action.APP_ICON)
            .addEndHeaderAction(refreshAction())
            .build()
        return withOwnMap(ListTemplate.Builder().setHeader(header).setSingleList(items.build()))
    }

    private fun withOwnMap(list: ListTemplate.Builder): Template =
        MapWithContentTemplate.Builder().setContentTemplate(list.build()).build()

    private fun rowLimit(): Int {
        val limits = carContext.getCarService(ConstraintManager::class.java)
        val besideMap = limits.getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_PLACE_LIST)
        // Neben der eigenen Karte steht eine gewöhnliche Liste, also gilt auch deren Grenze.
        return if (carContext.allowsOwnMap()) {
            minOf(besideMap, limits.getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST))
        } else {
            besideMap
        }
    }

    /** Eine Zeile und ihre Markierung. Beide tragen dieselbe Nummer und denselben Status. */
    private class Line(val station: NearbyStation, val status: String, val isCurrent: Boolean, val marker: StationMarker)

    private fun line(index: Int, station: NearbyStation, arrangement: Arrangement): Line {
        val id = station.station.id
        val isRecommended = id == arrangement.recommended
        val (status, isCurrent) = when {
            index == 0 && arrangement.needsRefresh -> "Aktualisieren ↻" to false
            id in arrangement.outOfReach -> "nicht im Umkreis" to false
            isRecommended -> "Hinfahren · ${station.availability.free} frei" to true
            else -> Wording.availability(station.availability) to true
        }
        return Line(station, status, isCurrent, station.marker(index + 1, isRecommended && isCurrent, isCurrent))
    }

    /** Der Titel hängt nur von der Station ab, denn neue Titel können als Schritt zählen. */
    private fun row(line: Line, markers: List<StationMarker>): Row {
        val station = line.station
        val overstay = station.longestOverstay.takeIf { line.isCurrent }
        // Eine Zeile fasst neben der Karte nur rund 17 Zeichen. Während der Fahrt wird jeder Text nach einer Zeile gekürzt.
        val row = Row.Builder()
            .setTitle(carContext.titleOf(station.station))
            .addText(overstay?.let(Wording::overstayShort) ?: line.status)
            .addText(details(line, hasOverstay = overstay != null))
            .setBrowsable(true)
            .setOnClickListener { screenManager.push(StationScreen(carContext, nearby, tariffs, station.station.id, markers, showOnMap)) }
        if (carContext.allowsOwnMap()) {
            val icon = IconCompat.createWithBitmap(MarkerIcon.badge(carContext, line.marker))
            row.setImage(CarIcon.Builder(icon).build(), Row.IMAGE_TYPE_SMALL)
        } else {
            row.setMetadata(placeOf(line))
        }
        return row.build()
    }

    /** Daraus zeichnet Googles Listenkarte ihre Markierung. */
    private fun placeOf(line: Line): Metadata {
        val position = line.station.station.position
        val marker = PlaceMarker.Builder()
            .setLabel(line.marker.number.toString())
            .setColor(if (line.marker.status == MarkerStatus.FREE) CarColor.GREEN else CarColor.SECONDARY)
            .build()
        val place = Place.Builder(CarLocation.create(position.latitude, position.longitude)).setMarker(marker).build()
        return Metadata.Builder().setPlace(place).build()
    }

    private fun details(line: Line, hasOverstay: Boolean): CharSequence {
        val power = Wording.power(line.station.maxPower)
        val occupancy = when {
            // Oben steht schon die Ladesau, dafür rückt der Status hierher.
            hasOverstay -> line.status
            // Nur wenn nichts frei ist, hilft die Belegungsdauer weiter. Sonst kostet sie nur Platz.
            line.isCurrent -> Wording.longestOccupied(line.station)
            else -> null
        }
        val price = if (line.isCurrent) tariffs.state.value.priceAt(line.station) else null
        // Ein bekannter Preis steht vor der Leistung, denn nur dort übersteht er das Kürzen während der Fahrt.
        // Der Belegung nimmt er keinen Platz weg: Steht sie in dieser Zeile, kommt er zuletzt.
        val priceFirst = occupancy == null && price?.uniform?.cheapest != null
        val priceText = price?.let(Wording::priceShort)
        val parts = if (priceFirst) listOf(priceText, power) else listOf(power, occupancy, priceText)
        return withDistance(line.station, parts.filterNotNull().joinToString(" · "))
    }

    /** Android Auto verlangt die Entfernung als eigenes Element, damit es sie selbst formatieren kann. */
    private fun withDistance(station: NearbyStation, text: String) = SpannableString("  · $text").apply {
        val distance = Distance.create(station.distance.meters / 1_000, Distance.UNIT_KILOMETERS_P1)
        setSpan(DistanceSpan.create(distance), 0, 1, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
    }

    private fun refreshAction(): Action = Action.Builder()
        .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_refresh)).build())
        .setOnClickListener {
            if (refreshIsFree()) sortAndRefresh() else screenManager.push(RefreshScreen(carContext, nearby, order::release))
        }
        .build()

    /** Sortiert sofort neu, frische Daten folgen. */
    private fun sortAndRefresh() {
        order.release()
        invalidate()
        retry()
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

/** Ob neue Listeninhalte ohne Schritt erlaubt sind. Die Abfrage gibt es erst ab Car-API 6. */
private fun CarContext.allowsFreeRefresh(): Boolean =
    carAppApiLevel >= CarAppApiLevels.LEVEL_6 && getCarService(ConstraintManager::class.java).isAppDrivenRefreshEnabled

/** Ob neben der Liste unsere eigene Karte stehen darf. */
internal fun CarContext.allowsOwnMap(): Boolean = carAppApiLevel >= CarAppApiLevels.LEVEL_7
