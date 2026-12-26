package de.ladesau.ui.map

/**
 * Der Kartenanbieter: OpenFreeMap, ohne Konto und Schlüssel. Ein anderer wird nur hier eingetragen,
 * wenn er MapLibre-Stile liefert. Warum dieser: PLAN.md, Abschnitt 7.
 */
internal object BaseMap {
    /** OpenStreetMap und OpenMapTiles verlangen die Nennung, OpenFreeMap bittet darum. */
    const val CREDIT = "© OpenStreetMap · © OpenMapTiles · OpenFreeMap"
    const val COPYRIGHT_PAGE = "https://www.openstreetmap.org/copyright"

    /** „fiord" statt „dark": Dort sind Straßen auf dem Autodisplay kaum zu erkennen. */
    fun style(isDark: Boolean): String =
        "https://tiles.openfreemap.org/styles/" + if (isDark) "fiord" else "positron"

    /** Nur eine Fläche, ohne Netz nutzbar. */
    fun plainStyle(ground: Int): String {
        val color = "#%06X".format(ground and 0xFFFFFF)
        return """{"version":8,"sources":{},"layers":[{"id":"ground","type":"background","paint":{"background-color":"$color"}}]}"""
    }
}
