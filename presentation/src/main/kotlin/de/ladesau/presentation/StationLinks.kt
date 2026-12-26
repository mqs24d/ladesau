package de.ladesau.presentation

import de.ladesau.domain.model.Station
import java.net.URLEncoder

/** Adressen für die Übergabe an eine Navigations-App. */
public object StationLinks {
    /** Für Handy-Karten-Apps: Ziel mit Beschriftung. */
    public fun phoneMap(station: Station): String {
        val label = URLEncoder.encode(Wording.title(station), "UTF-8").replace("+", "%20")
        return "geo:0,0?q=${coordinates(station)}($label)"
    }

    /** Für die Navigation im Auto, Format laut Car App Library. */
    public fun carNavigation(station: Station): String = "geo:${coordinates(station)}"

    private fun coordinates(station: Station) = "${station.position.latitude},${station.position.longitude}"
}
