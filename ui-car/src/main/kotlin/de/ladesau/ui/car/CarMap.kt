package de.ladesau.ui.car

import android.app.Presentation
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import de.ladesau.domain.model.GeoPoint
import de.ladesau.ui.map.MapContent
import de.ladesau.ui.map.StationMap

/**
 * Zeichnet unsere Karte auf die Fläche, die Android Auto neben der Liste freigibt. Den Weg über ein
 * virtuelles Display beschreibt Google unter „Draw maps". Gehört der Session, damit die Karte
 * Bildschirmwechsel übersteht. Der Ausschnitt folgt von selbst, Gesten gibt es nicht.
 */
internal class CarMap(private val carContext: CarContext, private val lifecycle: Lifecycle) : SurfaceCallback {
    private class Drawing(val display: VirtualDisplay, val presentation: Presentation, val map: StationMap, val width: Int, val height: Int)

    private var drawing: Drawing? = null
    private var content: MapContent? = null
    private var framed: List<GeoPoint>? = null
    private var visible = Rect()

    init {
        // Endet die Session, ohne dass die Fläche vorher abgemeldet wird, bliebe das Display sonst übrig.
        lifecycle.addObserver(LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_DESTROY) tearDown() })
    }

    override fun onSurfaceAvailable(surfaceContainer: SurfaceContainer) {
        // Kommt auch, wenn sich nur Größe oder Dichte ändern.
        tearDown()
        val surface = surfaceContainer.surface ?: return
        with(surfaceContainer) { if (width <= 0 || height <= 0 || dpi <= 0) return }
        val display = carContext.getSystemService(DisplayManager::class.java).createVirtualDisplay(
            "ladesau-map",
            surfaceContainer.width,
            surfaceContainer.height,
            surfaceContainer.dpi,
            surface,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY,
        ) ?: return
        val presentation = Presentation(carContext, display.display)
        val map = StationMap(presentation.context, carContext.isDarkMode)
        presentation.setContentView(map.view)
        presentation.show()
        map.attachTo(lifecycle)
        drawing = Drawing(display, presentation, map, surfaceContainer.width, surfaceContainer.height)
        content?.let(map::show)
        frame()
    }

    override fun onVisibleAreaChanged(visibleArea: Rect) {
        visible = Rect(visibleArea)
        frame()
    }

    override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) = tearDown()

    fun show(content: MapContent) {
        this.content = content
        drawing?.map?.show(content)
        if (content.focus != framed) frame()
    }

    fun updateDarkMode() {
        drawing?.map?.isDark = carContext.isDarkMode
    }

    private fun frame() {
        val drawing = drawing ?: return
        val focus = content?.focus ?: return
        framed = focus
        // Leer heißt: Android Auto kennt den sichtbaren Teil noch nicht.
        if (!visible.isEmpty) drawing.map.keepClear(drawing.width - visible.right, drawing.height - visible.bottom)
        drawing.map.frame(focus, visible)
    }

    private fun tearDown() {
        drawing?.run {
            map.close()
            presentation.dismiss()
            // Gibt auch die Zeichenfläche frei.
            display.release()
        }
        drawing = null
    }
}
