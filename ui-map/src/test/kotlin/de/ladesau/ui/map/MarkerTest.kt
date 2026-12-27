package de.ladesau.ui.map

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import androidx.test.core.app.ApplicationProvider
import de.ladesau.domain.model.GeoPoint
import de.ladesau.domain.model.StationId
import de.ladesau.domain.rules.Availability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "xhdpi")
class MarkerTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun marker(status: MarkerStatus, number: Int? = null) =
        StationMarker(StationId("a"), GeoPoint(53.14, 8.21), status, number)

    @Test fun `Status der Markierung folgt der Belegung`() {
        fun of(free: Int = 0, occupied: Int = 0, broken: Int = 0, unclear: Int = 0) =
            MarkerStatus.of(Availability(free, occupied, broken, unclear))
        assertEquals(MarkerStatus.FREE, of(free = 1, occupied = 3, unclear = 1))
        assertEquals(MarkerStatus.OCCUPIED, of(occupied = 1, broken = 1, unclear = 2))
        assertEquals(MarkerStatus.UNKNOWN, of(unclear = 2))
        assertEquals("Vielleicht ist ja doch etwas frei", MarkerStatus.UNKNOWN, of(broken = 1, unclear = 1))
        assertEquals(MarkerStatus.OUT_OF_SERVICE, of(broken = 2))
    }

    /** Vergleicht nur die Helligkeit, also das, was ohne Farbsehen übrig bleibt. */
    @Test fun `jeder Status ist auch ohne Farbe zu unterscheiden`() {
        for (number in listOf(null, 1)) {
            val icons = MarkerStatus.entries.associateWith { MarkerIcon.pin(context, marker(it, number)) }
            for ((a, first) in icons) for ((b, second) in icons) {
                if (a < b) assertTrue("$a und $b, Nummer $number", differingShare(first, second) > 0.08)
            }
        }
    }

    @Test fun `mit Nummer, also im Auto, sind Markierungen groß genug für den Blick während der Fahrt`() {
        val density = context.resources.displayMetrics.density
        for (status in MarkerStatus.entries) {
            // Die Nummer ist halb so hoch wie die Form: 48 dp ergeben 24 dp Schrift.
            assertTrue("$status", MarkerIcon.pin(context, marker(status, 1)).width >= 48 * density)
            assertEquals("ohne Nummer wie bisher", (32 * density).toInt(), MarkerIcon.pin(context, marker(status)).width)
        }
    }

    @Test fun `das Schwein ändert Bild und Bildnamen, aber weder Ort der Spitze noch Nummer`() {
        val plain = marker(MarkerStatus.OCCUPIED, 3)
        val pig = plain.copy(hasOverstay = true)
        assertNotEquals("sonst bliebe das alte Bild im Zwischenspeicher", plain.iconName, pig.iconName)

        val before = MarkerIcon.pin(context, plain)
        val after = MarkerIcon.pin(context, pig)
        val shift = (after.width - before.width) / 2
        val down = after.height - before.height
        // Links unten, wo Nummer, Form und Spitze stehen, ist das Bild nur verschoben.
        for (x in 0 until before.width * 6 / 10) for (y in before.height * 4 / 10 until before.height) {
            assertEquals("$x/$y", before.getPixel(x, y), after.getPixel(x + shift, y + down))
        }
        // Rechts oben steht jetzt etwas, das über die Form hinausragt.
        assertNotEquals(0, Color.alpha(after.getPixel(after.width - 1 - shift / 2, down)))
    }

    @Test fun `die hervorgehobene Station fällt auch ohne Farbe auf, bei jedem Status und neben der Empfehlung`() {
        for (status in MarkerStatus.entries) for (recommended in listOf(true, false)) {
            val plain = marker(status).copy(isRecommended = recommended)
            val before = MarkerIcon.pin(context, plain)
            val after = MarkerIcon.pin(context, plain.copy(isHighlighted = true))
            assertTrue("$status", after.width > before.width && after.height > before.height)
            // Der Hof reicht rundum über die Form hinaus: links, rechts und oben in der Mitte.
            val density = context.resources.displayMetrics.density
            val middle = after.width / 2
            val inHalo = (4 * density).toInt()
            for ((x, y) in listOf(inHalo to middle, after.width - inHalo to middle, middle to inHalo)) {
                assertEquals("$status bei $x/$y", 0xFFFFC400.toInt(), after.getPixel(x, y))
            }
            // Die Spitze ragt unten in der Mitte heraus, sonst wäre der Ort nicht zu erkennen.
            assertNotEquals("$status", 0xFFFFC400.toInt(), after.getPixel(middle, after.height - (4 * density).toInt()))
            assertEquals("$status", 255, Color.alpha(after.getPixel(middle, after.height - (4 * density).toInt())))
        }
    }

    @Test fun `Hervorheben behält Nummer und andere Markierungen und stellt die Station in die Mitte`() {
        val other = marker(MarkerStatus.FREE, 1).copy(station = StationId("b"))
        val content = MapContent(listOf(other, marker(MarkerStatus.OCCUPIED, 2)), GeoPoint(53.0, 8.0), focus = emptyList(), takenAt = null)
        val shown = content.highlighting(marker(MarkerStatus.UNKNOWN))
        assertEquals(listOf(marker(MarkerStatus.UNKNOWN, 2).copy(isHighlighted = true), other), shown.markers)
        assertEquals(listOf(GeoPoint(53.14, 8.21)), shown.focus)
    }

    @Test fun `der Ausschnitt für eine Station hat sie in der Mitte und gilt nicht als selbst gewählt`() {
        val camera = MapCamera.on(GeoPoint(53.25, 8.5))
        assertEquals(GeoPoint(53.25, 8.5), camera.center)
        assertEquals(false, camera.isByHand)
    }

    @Test fun `ein Bildname gehört zu genau einem Aussehen`() {
        val markers = MarkerStatus.entries.flatMap { status -> listOf(null, 1, 2).flatMap { number -> listOf(true, false).flatMap { recommended ->
            listOf(true, false).flatMap { overstay -> listOf(true, false).map { highlighted ->
                marker(status, number).copy(isRecommended = recommended, hasOverstay = overstay, isHighlighted = highlighted)
            } }
        } } }
        assertEquals(markers.size, markers.map { it.iconName }.toSet().size)
    }

    /** Ohne Dichte bricht MapLibre mit einem Absturz ab. */
    @Test fun `jedes Bild trägt die Dichte des Displays`() {
        val density = context.resources.displayMetrics.densityDpi
        val icons = MarkerStatus.entries.map { MarkerIcon.pin(context, marker(it)) } + MarkerIcon.ownPosition(context) + MarkerIcon.searchPlace(context)
        assertTrue(icons.all { it.density == density })
    }

    private fun differingShare(a: Bitmap, b: Bitmap): Double {
        assertEquals(a.width to a.height, b.width to b.height)
        var differing = 0
        for (x in 0 until a.width) for (y in 0 until a.height) {
            if (abs(brightness(a.getPixel(x, y)) - brightness(b.getPixel(x, y))) > 0.25) differing++
        }
        return differing.toDouble() / (a.width * a.height)
    }

    /** Auf mittelgrauem Grund. */
    private fun brightness(pixel: Int): Double {
        val gray = (0.299 * Color.red(pixel) + 0.587 * Color.green(pixel) + 0.114 * Color.blue(pixel)) / 255
        val alpha = Color.alpha(pixel) / 255.0
        return gray * alpha + 0.75 * (1 - alpha)
    }

    @Test fun `auf jedem Display bleibt mindestens die halbe sichtbare Fläche für die Karte`() {
        val displays = listOf(Rect(400, 0, 800, 480), Rect(0, 0, 200, 150), Rect(900, 80, 1920, 720), Rect(0, 0, 60, 60))
        for (visible in displays) for (density in listOf(0.75f, 1f, 2f, 3f)) {
            val (left, top, right, bottom) = Framing.padding(1920, 720, visible, density).toList()
            assertTrue("$visible", left >= visible.left && right >= 1920 - visible.right)
            assertTrue("$visible", 1920 - left - right >= visible.width() / 2 - 2)
            assertTrue("$visible", 720 - top - bottom >= visible.height() / 2 - 2)
        }
    }

    @Test fun `die Mitte des Ausschnitts ist auch jenseits der Datumsgrenze ein gültiger Ort`() {
        assertEquals(GeoPoint(53.0, 8.0), MapCamera(53.0, 8.0, 10.0).center)
        assertEquals(-170.0, MapCamera(0.0, 190.0, 1.0).center.longitude, 1e-9)
        assertEquals(170.0, MapCamera(0.0, -190.0, 1.0).center.longitude, 1e-9)
    }
}
