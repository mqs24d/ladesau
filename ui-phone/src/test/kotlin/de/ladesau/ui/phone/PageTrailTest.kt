package de.ladesau.ui.phone

import de.ladesau.domain.model.Address
import de.ladesau.domain.model.GeoPoint
import de.ladesau.domain.model.Operator
import de.ladesau.domain.model.Station
import de.ladesau.domain.model.StationId
import de.ladesau.ui.map.MapCamera
import de.ladesau.ui.phone.PageTrail.Details
import de.ladesau.ui.phone.PageTrail.Menu
import de.ladesau.ui.phone.PageTrail.OnMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream

class PageTrailTest {
    private val a = station("a", GeoPoint(53.25, 8.5))
    private val b = station("b", GeoPoint(53.5, 8.25))

    private fun station(id: String, position: GeoPoint) =
        Station(StationId(id), Operator("Betreiber"), Address("Straße 1", "26121", "Oldenburg"), position, emptyList())

    @Test fun `von der Karte geht es zurück zu den Details und dann zur Liste`() {
        val onMap = PageTrail().open(a.id).showOnMap(a)
        assertEquals(OnMap("a", MapCamera.on(a.position)), onMap.current)
        assertEquals(Details("a"), onMap.back().current)
        assertNull(onMap.back().back().current)
    }

    @Test fun `die Station selbst antippen führt zu denselben Details, nicht zu weiteren`() {
        val details = PageTrail().open(a.id)
        assertEquals(details, details.showOnMap(a).open(a.id))
    }

    @Test fun `von einer anderen Station führt Zurück zum verschobenen Ausschnitt`() {
        val moved = MapCamera(53.3, 8.4, 13.0, isByHand = true)
        val other = PageTrail().open(a.id).showOnMap(a).moveCamera(moved).open(b.id)
        assertEquals(Details("b"), other.current)
        assertEquals(OnMap("a", moved), other.back().current)
        assertEquals(Details("a"), other.back().back().current)
    }

    @Test fun `eine verspätete Meldung der Karte ändert nichts, wenn sie nicht mehr zu sehen ist`() {
        val details = PageTrail().open(a.id)
        assertEquals(details, details.moveCamera(MapCamera(0.0, 0.0, 1.0)))
        assertEquals(PageTrail(), PageTrail().moveCamera(MapCamera(0.0, 0.0, 1.0)))
    }

    @Test fun `der Weg übersteht das Speichern durch Android`() {
        val trail = PageTrail().open(a.id).showOnMap(a).open(b.id).showOnMap(b)
        for (it in listOf(PageTrail(), trail.back(), trail, trail.goTo(Menu.TARIFFS))) {
            val bytes = ByteArrayOutputStream().also { out -> ObjectOutputStream(out).writeObject(it) }.toByteArray()
            assertEquals(it, ObjectInputStream(ByteArrayInputStream(bytes)).readObject())
        }
    }

    @Test fun `aus dem Menü geht es zurück ins Menü, aus den Details zurück zur Station`() {
        val fromMenu = PageTrail().goTo(Menu.SETTINGS).goTo(Menu.TARIFFS)
        assertEquals(Menu.SETTINGS, fromMenu.back().current)
        val fromDetails = PageTrail().open(a.id).goTo(Menu.TARIFFS)
        assertEquals("die Station bleibt gemerkt", a.id, fromDetails.station)
        assertEquals(Details("a"), fromDetails.back().current)
        assertNull(fromMenu.station)
    }

    @Test fun `ein doppelter Tipp öffnet die Seite nur einmal`() {
        assertEquals(PageTrail().open(a.id), PageTrail().open(a.id).open(a.id))
        assertEquals(PageTrail().goTo(Menu.SETTINGS), PageTrail().goTo(Menu.SETTINGS).goTo(Menu.SETTINGS))
    }
}
