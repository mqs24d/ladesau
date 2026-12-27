package de.ladesau.ui.map

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.view.doOnLayout
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import de.ladesau.domain.model.GeoPoint
import de.ladesau.domain.model.StationId
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.AttributionDialogManager
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression.coalesce
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.layers.Property.ICON_ANCHOR_BOTTOM
import org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.iconAnchor
import org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement
import org.maplibre.android.style.layers.PropertyFactory.iconImage
import org.maplibre.android.style.layers.PropertyFactory.symbolSortKey
import org.maplibre.android.style.layers.PropertyFactory.textField
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import java.io.Serializable
import java.time.Instant
import kotlin.math.hypot
import kotlin.math.min

/** Ausschnitt der Karte, zum Merken über Bildschirmwechsel hinweg. */
public data class MapCamera(
    val latitude: Double,
    val longitude: Double,
    val zoom: Double,
    /** Du hast den Ausschnitt selbst gewählt, nicht die Karte. */
    val isByHand: Boolean = false,
) : Serializable {
    /** Mitte des Ausschnitts. Über die Datumsgrenze geschoben, zählt die Karte über 180 Grad hinaus. */
    val center: GeoPoint get() = GeoPoint(latitude.coerceIn(-90.0, 90.0), (longitude + 180).mod(360.0) - 180)

    public companion object {
        /** [place] in der Mitte, so nah, dass die Straßen ringsum zu erkennen sind. */
        public fun on(place: GeoPoint): MapCamera = MapCamera(place.latitude, place.longitude, CLOSEST_ZOOM)
    }
}

/** Näher fährt die Karte nie von selbst heran. */
private const val CLOSEST_ZOOM = 15.0

/**
 * Die Karte mit Stationen und eigenem Standort, für Handy und Auto. Kennt nur [MapContent] und holt
 * selbst keine Stationen. Alle Aufrufe gehören auf den Haupt-Thread.
 *
 * Ohne Netz und ohne zwischengespeicherte Karte erscheinen die Markierungen auf leerem Grund.
 */
public class StationMap(
    private val context: Context,
    isDark: Boolean,
    /** `null`: Die Karte reagiert nicht auf Berührung, so im Auto. */
    private val touch: Touch? = null,
) {
    public interface Touch {
        public fun onStation(id: StationId)
        public fun onCamera(camera: MapCamera)
    }

    private val mapView: MapView
    private val credit = TextView(context)

    /** Tippfläche der Quellenangabe, höher als ihr Text. */
    private val creditArea = FrameLayout(context)
    public val view: View

    private var map: MapLibreMap? = null
    private var style: Style? = null
    private var content: MapContent? = null

    /** Gesetzt, solange der leere Ersatzgrund zu sehen ist: Stand der Daten, als die Karte nicht lud. */
    private var failedAt: Failure? = null
    private var isClosed = false
    private var isByHand = false
    private var lifecycle: Lifecycle? = null
    private var reached = Lifecycle.State.INITIALIZED

    /** Ohne Netz meldet MapLibre keinen Fehler, sondern wartet. So lange sollen die Markierungen nicht fehlen. */
    private val giveUpWaiting = Runnable { showPlainGround() }

    private class Failure(val takenAt: Instant?)

    public var isDark: Boolean = isDark
        set(value) {
            if (field == value) return
            field = value
            loadStyle()
        }

    init {
        MapLibre.getInstance(context)
        val isTouchable = touch != null
        val options = MapLibreMapOptions.createFromAttributes(context)
            .logoEnabled(false)
            // Unsere Quellenangabe steht immer da und führt auf Tippen zu denselben Angaben.
            .attributionEnabled(false)
            .compassEnabled(false)
            .rotateGesturesEnabled(false)
            .tiltGesturesEnabled(false)
            .scrollGesturesEnabled(isTouchable)
            .zoomGesturesEnabled(isTouchable)
            .doubleTapGesturesEnabled(isTouchable)
            .quickZoomGesturesEnabled(isTouchable)
            .foregroundLoadColor(if (isDark) DARK_GROUND else LIGHT_GROUND)
        // Vorgelesen würde nur ein englischer Hinweis auf MapLibre. Was die Karte zeigt, sagt, wer sie einbaut.
        mapView = MapView(context, options).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
        view = FrameLayout(context).apply {
            addView(mapView, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            addView(
                creditArea,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END,
                ),
            )
        }
        credit.apply {
            text = BaseMap.CREDIT
            textSize = 11f
            val side = dp(6)
            setPadding(side, dp(2), side, dp(2))
        }
        creditArea.apply {
            addView(credit, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
            if (isTouchable) {
                minimumHeight = dp(48)
                setOnClickListener { openCopyright() }
            }
        }
        colorCredit()
        mapView.addOnDidFailLoadingMapListener {
            // Kommt auch bei wiederholten Versuchen. Steht schon ein Stil, bleibt er.
            if (style == null && !isClosed) mapView.post(giveUpWaiting)
        }
    }

    /** Lässt die Karte mit der Oberfläche leben. Danach [close] aufrufen, sobald sie verschwindet. */
    public fun attachTo(lifecycle: Lifecycle) {
        this.lifecycle = lifecycle
        lifecycle.addObserver(observer)
        mapView.getMapAsync { ready ->
            if (isClosed) return@getMapAsync
            map = ready
            touch?.let { listen(ready, it) }
            loadStyle()
        }
    }

    private val observer = LifecycleEventObserver { _, event ->
        when (event) {
            Lifecycle.Event.ON_CREATE -> mapView.onCreate(null)
            Lifecycle.Event.ON_START -> mapView.onStart()
            Lifecycle.Event.ON_RESUME -> mapView.onResume()
            Lifecycle.Event.ON_PAUSE -> mapView.onPause()
            Lifecycle.Event.ON_STOP -> mapView.onStop()
            else -> close()
        }
        if (event != Lifecycle.Event.ON_DESTROY) reached = event.targetState
    }

    public fun close() {
        if (isClosed) return
        isClosed = true
        mapView.removeCallbacks(giveUpWaiting)
        lifecycle?.removeObserver(observer)
        if (reached.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
        if (reached.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
        if (reached.isAtLeast(Lifecycle.State.CREATED)) mapView.onDestroy()
        map = null
        style = null
    }

    public fun show(content: MapContent) {
        if (this.content == content) return
        val isFirst = this.content == null
        this.content = content
        val failure = failedAt
        // Neue Daten heißen: Das Netz ist da, also lohnt ein neuer Versuch mit der richtigen Karte.
        if (isFirst || (failure != null && failure.takenAt != content.takenAt)) loadStyle() else draw()
    }

    /** Hält die Quellenangabe in dem Teil der Karte, den nichts verdeckt. */
    public fun keepClear(right: Int, bottom: Int): Unit = creditArea.updateLayoutParams<FrameLayout.LayoutParams> {
        setMargins(0, 0, right, bottom)
    }

    public fun moveTo(camera: MapCamera): Unit = whenLaidOut {
        isByHand = camera.isByHand
        it.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(camera.latitude, camera.longitude), camera.zoom))
    }

    /** Wählt den Ausschnitt so, dass alle [points] im Bild sind, im Auto nur im sichtbaren Teil [visible]. */
    public fun frame(points: List<GeoPoint>, visible: Rect? = null): Unit = whenLaidOut { map ->
        isByHand = false
        val corners = points.map { LatLng(it.latitude, it.longitude) }.distinct()
        val area = visible?.takeUnless { it.isEmpty } ?: Rect(0, 0, view.width, view.height)
        val padding = Framing.padding(view.width, view.height, area, context.resources.displayMetrics.density)
        val fitted = when (corners.size) {
            0 -> return@whenLaidOut
            1 -> CameraPosition.Builder().target(corners.single()).zoom(CLOSEST_ZOOM).build()
            else -> map.getCameraForLatLngBounds(LatLngBounds.Builder().includes(corners).build(), padding)
                ?: return@whenLaidOut
        }
        if (corners.size > 1 && fitted.zoom <= CLOSEST_ZOOM) {
            map.moveCamera(CameraUpdateFactory.newCameraPosition(fitted))
        } else {
            // Alles liegt dicht beisammen: nicht bis auf einzelne Häuser heranfahren.
            val center = if (corners.size == 1) corners.single() else LatLngBounds.Builder().includes(corners).build().center
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(center, CLOSEST_ZOOM))
            map.scrollBy(
                (view.width / 2 - area.centerX()).toFloat(),
                (view.height / 2 - area.centerY()).toFloat(),
            )
        }
    }

    private fun whenLaidOut(action: (MapLibreMap) -> Unit) {
        mapView.getMapAsync { map -> view.doOnLayout { if (!isClosed) action(map) } }
    }

    private fun loadStyle() {
        colorCredit()
        val map = map ?: return
        // Ohne Inhalt fehlt auch der Ausschnitt, und die ganze Welt wäre zu sehen. Bis dahin bleibt der leere Grund.
        if (content == null) return
        style = null
        failedAt = null
        mapView.removeCallbacks(giveUpWaiting)
        mapView.postDelayed(giveUpWaiting, PATIENCE_MILLIS)
        map.setStyle(Style.Builder().fromUri(BaseMap.style(isDark))) { loaded ->
            useGermanNames(loaded)
            use(loaded)
        }
    }

    private fun showPlainGround() {
        val map = map ?: return
        if (style != null || isClosed) return
        failedAt = Failure(content?.takenAt)
        map.setStyle(Style.Builder().fromJson(BaseMap.plainStyle(if (isDark) DARK_GROUND else LIGHT_GROUND)), ::use)
    }

    private fun use(loaded: Style) {
        if (isClosed) return
        mapView.removeCallbacks(giveUpWaiting)
        loaded.addImage(OWN_POSITION, MarkerIcon.ownPosition(context))
        loaded.addImage(SEARCH_PLACE, MarkerIcon.searchPlace(context))
        loaded.addSource(GeoJsonSource(OWN_POSITION))
        loaded.addSource(GeoJsonSource(SEARCH_PLACE))
        loaded.addSource(GeoJsonSource(STATIONS))
        loaded.addLayer(
            SymbolLayer(OWN_POSITION, OWN_POSITION)
                .withProperties(iconImage(OWN_POSITION), iconAllowOverlap(true), iconIgnorePlacement(true)),
        )
        loaded.addLayer(
            SymbolLayer(SEARCH_PLACE, SEARCH_PLACE)
                .withProperties(iconImage(SEARCH_PLACE), iconAllowOverlap(true), iconIgnorePlacement(true)),
        )
        loaded.addLayer(
            SymbolLayer(STATIONS, STATIONS).withProperties(
                iconImage(get(ICON)),
                iconAnchor(ICON_ANCHOR_BOTTOM),
                // Jede Station der Liste ist zu sehen, auch wenn sich Markierungen überdecken.
                iconAllowOverlap(true),
                iconIgnorePlacement(true),
                symbolSortKey(get(ORDER)),
            ),
        )
        style = loaded
        draw()
    }

    /** Die Stile bevorzugen englische Namen, etwa „Munich". */
    private fun useGermanNames(style: Style) = style.layers.filterIsInstance<SymbolLayer>()
        .filter { "name_en" in it.textField.expression?.toString().orEmpty() }
        .forEach { it.setProperties(textField(coalesce(get("name:de"), get("name")))) }

    private fun draw() {
        val style = style ?: return
        val content = content ?: return
        val features = content.markers.mapIndexed { index, marker ->
            val icon = marker.iconName
            if (style.getImage(icon) == null) style.addImage(icon, MarkerIcon.pin(context, marker))
            marker.position.feature().apply {
                addStringProperty(STATION, marker.station.value)
                addStringProperty(ICON, icon)
                addNumberProperty(ORDER, -index)
            }
        }
        style.getSourceAs<GeoJsonSource>(STATIONS)?.setGeoJson(FeatureCollection.fromFeatures(features))
        style.getSourceAs<GeoJsonSource>(OWN_POSITION)?.setGeoJson(content.ownPosition.feature())
        style.getSourceAs<GeoJsonSource>(SEARCH_PLACE)
            ?.setGeoJson(FeatureCollection.fromFeatures(listOfNotNull(content.searchPlace?.feature())))
    }

    private fun listen(map: MapLibreMap, touch: Touch) {
        map.addOnCameraMoveStartedListener { reason ->
            if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) isByHand = true
        }
        map.addOnCameraIdleListener {
            map.cameraPosition.target?.let { touch.onCamera(MapCamera(it.latitude, it.longitude, map.cameraPosition.zoom, isByHand)) }
        }
        map.addOnMapClickListener { at ->
            stationNear(map, map.projection.toScreenLocation(at))?.let(touch::onStation) != null
        }
    }

    /** Ein Finger trifft selten genau: Es zählt die nächste Markierung im Umkreis der Fingerkuppe. */
    private fun stationNear(map: MapLibreMap, tap: PointF): StationId? {
        val reach = dp(14).toFloat()
        val area = RectF(tap.x - reach, tap.y - reach, tap.x + reach, tap.y + reach)
        return map.queryRenderedFeatures(area, STATIONS).minByOrNull {
            val place = it.geometry() as Point
            val tip = map.projection.toScreenLocation(LatLng(place.latitude(), place.longitude()))
            hypot(tip.x - tap.x, tip.y - dp(20) - tap.y)
        }?.getStringProperty(STATION)?.let(::StationId)
    }

    private fun colorCredit() {
        credit.setTextColor(if (isDark) Color.WHITE else Color.BLACK)
        credit.setBackgroundColor(if (isDark) 0xB3101417.toInt() else 0xB3FFFFFF.toInt())
    }

    /** Alle Quellen mit ihren Seiten. Ohne geladene Karte bleibt der Weg zu OpenStreetMap. */
    private fun openCopyright() {
        val map = map
        if (map != null && style != null && failedAt == null) return AttributionDialogManager(context, map).onClick(creditArea)
        val page = Intent(Intent.ACTION_VIEW, Uri.parse(BaseMap.COPYRIGHT_PAGE))
        // Ohne Browser passiert nichts, der Hinweis selbst steht ja da.
        runCatching { context.startActivity(page) }
    }

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).toInt()

    private fun GeoPoint.feature(): Feature = Feature.fromGeometry(Point.fromLngLat(longitude, latitude))

    private companion object {
        const val STATIONS = "ladesau-stations"
        const val OWN_POSITION = "ladesau-own-position"
        const val SEARCH_PLACE = "ladesau-search-place"
        const val STATION = "station"
        const val ICON = "icon"
        const val ORDER = "order"
        const val PATIENCE_MILLIS = 5_000L
        const val LIGHT_GROUND = 0xFFF2F3F0.toInt()
        const val DARK_GROUND = 0xFF45516E.toInt()
    }
}

/** Platz um die Markierungen, damit keine am Rand abgeschnitten wird. */
internal object Framing {
    /** Links, oben, rechts, unten in Pixeln. Oben mehr, denn Markierungen stehen über ihrem Ort. */
    fun padding(width: Int, height: Int, visible: Rect, density: Float): IntArray {
        // Auf kleinen Displays bleibt mindestens die halbe Fläche für die Karte.
        val side = min(32 * density, visible.width() / 4f)
        val top = min(68 * density, visible.height() * 0.3f)
        val bottom = min(30 * density, visible.height() * 0.2f)
        return intArrayOf(
            (visible.left + side).toInt(),
            (visible.top + top).toInt(),
            (width - visible.right + side).toInt(),
            (height - visible.bottom + bottom).toInt(),
        )
    }
}
