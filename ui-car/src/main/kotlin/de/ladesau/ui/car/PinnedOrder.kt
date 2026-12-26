package de.ladesau.ui.car

import de.ladesau.domain.model.StationId
import de.ladesau.domain.rules.NearbyOverview
import de.ladesau.domain.rules.NearbyStation

/**
 * Hält Auswahl und Reihenfolge der Zeilen fest.
 *
 * Android Auto erlaubt nur fünf Schritte. Eine Aktualisierung zählt nicht als Schritt, solange
 * Zeilenzahl und Titel gleich bleiben. Automatische Updates ändern deshalb nur die Texte;
 * neu sortiert wird, wenn du selbst aktualisierst eine Station weggefallen
 * oder noch Platz für weitere ist.
 */
internal class PinnedOrder {
    private var pinned: List<StationId> = emptyList()

    fun release() {
        pinned = emptyList()
    }

    fun arrange(overview: NearbyOverview, limit: Int): List<NearbyStation> {
        val byId = overview.stations.associateBy { it.station.id }
        val rowCount = minOf(limit, overview.stations.size)
        if (pinned.size > limit || pinned.size < rowCount || !byId.keys.containsAll(pinned)) {
            val recommended = overview.recommendation?.station?.station?.id
            // Empfehlung zuerst, sonst nach Entfernung (die Sortierung ist stabil).
            pinned = overview.stations.map { it.station.id }.sortedByDescending { it == recommended }.take(limit)
        }
        return pinned.map(byId::getValue)
    }
}
