package de.ladesau.ui.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import androidx.annotation.ColorInt
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withRotation

/**
 * Zeichnet die Markierungen. Frei ist ein voller Kreis, belegt ein volles Quadrat, außer Betrieb eine
 * Raute, unbekannt ein hohler, gestrichelter Kreis: So bleibt der Status auch ohne Farbe lesbar.
 */
public object MarkerIcon {
    /**
     * Für die Karte: mit Spitze, die unten in der Bildmitte auf den Ort zeigt. Mit Nummer, also im Auto,
     * größer: Google empfiehlt dort Markierungen ab 36 dp und Schrift ab 24 dp.
     */
    internal fun pin(context: Context, marker: StationMarker): Bitmap =
        draw(
            context, marker,
            size = when {
                marker.number != null -> if (marker.isRecommended || marker.isHighlighted) 56f else 48f
                else -> if (marker.isRecommended || marker.isHighlighted) 42f else 32f
            },
            // Länger, damit die Spitze unter dem Hof hervorschaut.
            tip = if (marker.isHighlighted) 14f else 7f,
            overhang = if (marker.hasOverstay || marker.isHighlighted) 9f else 0f,
        )

    /** Für eine Listenzeile, damit sie zur Markierung auf der Karte passt. Ohne Schwein, das steht samt Dauer im Text daneben. */
    public fun badge(context: Context, marker: StationMarker): Bitmap = draw(context, marker, size = 88f, tip = 0f)

    /** Der eigene Standort: blauer Punkt mit weißem Rand und Hof. */
    internal fun ownPosition(context: Context): Bitmap = canvas(context, 28f, 28f) {
        drawCircle(14f, 14f, 14f, fill(0x400B5CA8))
        drawCircle(14f, 14f, 9f, fill(Color.WHITE))
        drawCircle(14f, 14f, 6.5f, fill(BLUE))
    }

    /** Der Suchort: ein Fadenkreuz, damit ihn niemand mit dir oder einer Station verwechselt. */
    internal fun searchPlace(context: Context): Bitmap = canvas(context, 32f, 32f) {
        for ((color, width) in listOf(Color.WHITE to 5f, BLUE to 2.5f)) {
            val paint = stroke(color, width)
            drawCircle(16f, 16f, 8f, paint)
            drawLine(16f, 3f, 16f, 11f, paint)
            drawLine(16f, 21f, 16f, 29f, paint)
            drawLine(3f, 16f, 11f, 16f, paint)
            drawLine(21f, 16f, 29f, 16f, paint)
        }
    }

    /** @param overhang Platz für Schwein und Hof, links und rechts gleich viel, damit die Spitze in der Mitte bleibt */
    private fun draw(context: Context, marker: StationMarker, size: Float, tip: Float, overhang: Float = 0f): Bitmap =
        canvas(context, size + 2 * overhang, size + tip + overhang) {
            translate(overhang, overhang)
            val look = Look.of(marker.status)
            val center = size / 2
            val edge = if (marker.isRecommended) BLUE else look.edge
            // Rund um jede Form gleich, damit die Hervorhebung nicht wie ein Status aussieht.
            if (marker.isHighlighted && overhang > 0) {
                drawCircle(center, center, center + overhang - 1f, fill(DARK))
                drawCircle(center, center, center + overhang - 2.5f, fill(YELLOW))
            }
            if (tip > 0) {
                val path = Path().apply {
                    moveTo(center - tip, size - tip / 2)
                    lineTo(center + tip, size - tip / 2)
                    lineTo(center, size + tip - 1.5f)
                    close()
                }
                // Der weiße Rand hebt die Spitze auch von dunklem Grund ab.
                drawPath(path, stroke(Color.WHITE, 2f))
                drawPath(path, fill(edge))
            }
            // Von außen nach innen: Rand der Empfehlung, weißer Rand, Form.
            var radius = center
            if (marker.isRecommended) {
                shape(marker.status, center, radius, fill(BLUE))
                radius -= size * 0.08f
            }
            shape(marker.status, center, radius, fill(Color.WHITE))
            radius -= size * 0.06f
            shape(marker.status, center, radius, fill(look.body))
            if (marker.status == MarkerStatus.UNKNOWN) {
                val dash = size * 0.1f
                val stroke = stroke(look.edge, size * 0.07f).apply { pathEffect = DashPathEffect(floatArrayOf(dash, dash * 0.7f), 0f) }
                shape(marker.status, center, radius - size * 0.03f, stroke)
            }
            val number = marker.number
            when {
                number != null -> label(number.toString(), center, size * 0.5f, look.ink)
                marker.status == MarkerStatus.FREE -> check(center, size, look.ink)
                else -> label(look.sign, center, size * 0.55f, look.ink)
            }
            if (marker.hasOverstay && overhang > 0) pig(size - 1f, 1f)
        }

    private class Look(@ColorInt val body: Int, @ColorInt val edge: Int, @ColorInt val ink: Int, val sign: String) {
        companion object {
            private val FREE = Look(0xFF1B6E2B.toInt(), 0xFF1B6E2B.toInt(), Color.WHITE, "")
            private val OCCUPIED = Look(0xFF9A4A00.toInt(), 0xFF9A4A00.toInt(), Color.WHITE, "–")
            private val OUT_OF_SERVICE = Look(0xFF4C5963.toInt(), 0xFF4C5963.toInt(), Color.WHITE, "×")
            private val UNKNOWN = Look(Color.WHITE, 0xFF4C5963.toInt(), 0xFF12181D.toInt(), "?")

            fun of(status: MarkerStatus) = when (status) {
                MarkerStatus.FREE -> FREE
                MarkerStatus.OCCUPIED -> OCCUPIED
                MarkerStatus.OUT_OF_SERVICE -> OUT_OF_SERVICE
                MarkerStatus.UNKNOWN -> UNKNOWN
            }
        }
    }

    private fun Canvas.shape(status: MarkerStatus, center: Float, radius: Float, paint: Paint) {
        when (status) {
            MarkerStatus.FREE, MarkerStatus.UNKNOWN -> drawCircle(center, center, radius, paint)
            MarkerStatus.OCCUPIED -> square(center, radius * 0.88f, paint)
            MarkerStatus.OUT_OF_SERVICE -> withRotation(45f, center, center) { square(center, radius * 0.74f, paint) }
        }
    }

    private fun Canvas.square(center: Float, half: Float, paint: Paint) =
        drawRoundRect(center - half, center - half, center + half, center + half, half * 0.2f, half * 0.2f, paint)

    private fun Canvas.check(center: Float, size: Float, @ColorInt color: Int) {
        val path = Path().apply {
            moveTo(center - size * 0.18f, center + size * 0.01f)
            lineTo(center - size * 0.05f, center + size * 0.14f)
            lineTo(center + size * 0.19f, center - size * 0.13f)
        }
        drawPath(path, stroke(color, size * 0.1f))
    }

    /** Sitzt auf der Ecke, damit Nummer und Form darunter lesbar bleiben. */
    private fun Canvas.pig(x: Float, y: Float) {
        drawCircle(x, y, 9.5f, fill(Color.WHITE))
        val paint = fill(Color.BLACK).apply {
            textSize = 13.5f
            textAlign = Paint.Align.CENTER
        }
        drawText("🐷", x, y - (paint.ascent() + paint.descent()) / 2, paint)
    }

    private fun Canvas.label(text: String, center: Float, size: Float, @ColorInt color: Int) {
        val paint = fill(color).apply {
            textSize = size
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        drawText(text, center, center - (paint.ascent() + paint.descent()) / 2, paint)
    }

    private fun fill(@ColorInt color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    private fun stroke(@ColorInt color: Int, width: Float) = fill(color).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    /** Gezeichnet wird in dp. Die Dichte steht im Bild, damit die Karte es in richtiger Größe zeigt. */
    private fun canvas(context: Context, width: Float, height: Float, draw: Canvas.() -> Unit): Bitmap {
        val metrics = context.resources.displayMetrics
        val bitmap = createBitmap((width * metrics.density).toInt(), (height * metrics.density).toInt())
        bitmap.density = metrics.densityDpi
        val canvas = Canvas(bitmap)
        canvas.scale(metrics.density, metrics.density)
        canvas.draw()
        return bitmap
    }

    private const val BLUE = 0xFF0B5CA8.toInt()
    private const val YELLOW = 0xFFFFC400.toInt()
    private const val DARK = 0xFF12181D.toInt()
}
