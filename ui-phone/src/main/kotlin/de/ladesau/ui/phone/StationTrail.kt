package de.ladesau.ui.phone

import de.ladesau.domain.model.Station
import de.ladesau.domain.model.StationId
import de.ladesau.ui.map.MapCamera
import java.io.Serializable

/**
 * Dein Weg von Station zu Station, seit du Liste oder Karte verlassen hast. „Zurück" geht ihn Schritt für
 * Schritt rückwärts. Ist er leer, sind wieder Liste oder Karte zu sehen.
 */
internal data class StationTrail(private val stops: List<Stop> = emptyList()) : Serializable {
    sealed interface Stop : Serializable {
        val id: StationId
    }

    data class Details(private val station: String) : Stop {
        override val id: StationId get() = StationId(station)
    }

    /** Die Station auf der Karte. Der Ausschnitt gehört nur hierher, der von der Karte aller Stationen bleibt unberührt. */
    data class OnMap(private val station: String, val camera: MapCamera) : Stop {
        override val id: StationId get() = StationId(station)
    }

    val current: Stop? get() = stops.lastOrNull()

    /** Führt von der Karte zu den Details, aus denen du kamst, statt sie ein zweites Mal zu öffnen. */
    fun open(id: StationId): StationTrail {
        val details = Details(id.value)
        return if (stops.getOrNull(stops.lastIndex - 1) == details) back() else StationTrail(stops + details)
    }

    fun showOnMap(station: Station): StationTrail =
        StationTrail(stops + OnMap(station.id.value, MapCamera.on(station.position)))

    /** Merkt sich, wohin du die Karte geschoben hast. */
    fun moveCamera(camera: MapCamera): StationTrail =
        (current as? OnMap)?.let { StationTrail(stops.dropLast(1) + it.copy(camera = camera)) } ?: this

    fun back(): StationTrail = StationTrail(stops.dropLast(1))
}
