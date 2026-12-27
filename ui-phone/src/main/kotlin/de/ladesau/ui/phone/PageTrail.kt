package de.ladesau.ui.phone

import de.ladesau.domain.model.Station
import de.ladesau.domain.model.StationId
import de.ladesau.ui.map.MapCamera
import java.io.Serializable

/**
 * Dein Weg durch die Seiten, seit du Liste oder Karte verlassen hast. „Zurück" geht ihn Schritt für
 * Schritt rückwärts. Ist er leer, sind wieder Liste oder Karte zu sehen.
 */
internal data class PageTrail(private val pages: List<Page> = emptyList()) : Serializable {
    sealed interface Page : Serializable

    /** Seiten, auf denen du etwas auswählst. */
    enum class Menu : Page { SETTINGS, TARIFFS, PREFERRED_OPERATORS, OPERATOR_FILTER }

    /** Seiten, auf denen es um eine Station geht. */
    sealed interface AboutStation : Page {
        val id: StationId
    }

    data class Details(private val station: String) : AboutStation {
        override val id: StationId get() = StationId(station)
    }

    /** Die Station auf der Karte. Der Ausschnitt gehört nur hierher, der von der Karte aller Stationen bleibt unberührt. */
    data class OnMap(private val station: String, val camera: MapCamera) : AboutStation {
        override val id: StationId get() = StationId(station)
    }

    val current: Page? get() = pages.lastOrNull()

    /** Um diese Station geht es, auch während darüber eine Auswahlseite offen ist. */
    val station: StationId? get() = pages.filterIsInstance<AboutStation>().lastOrNull()?.id

    fun goTo(menu: Menu): PageTrail = forward(menu)

    /** Führt von der Karte zu den Details, aus denen du kamst, statt sie ein zweites Mal zu öffnen. */
    fun open(id: StationId): PageTrail {
        val details = Details(id.value)
        return if (pages.getOrNull(pages.lastIndex - 1) == details) back() else forward(details)
    }

    fun showOnMap(station: Station): PageTrail = forward(OnMap(station.id.value, MapCamera.on(station.position)))

    /** Merkt sich, wohin du die Karte geschoben hast. */
    fun moveCamera(camera: MapCamera): PageTrail =
        (current as? OnMap)?.let { PageTrail(pages.dropLast(1) + it.copy(camera = camera)) } ?: this

    fun back(): PageTrail = PageTrail(pages.dropLast(1))

    /** Ein doppelter Tipp führt nicht zweimal auf dieselbe Seite. */
    private fun forward(page: Page) = if (page == current) this else PageTrail(pages + page)
}
