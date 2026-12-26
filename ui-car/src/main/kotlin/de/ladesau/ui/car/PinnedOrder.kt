package de.ladesau.ui.car

import de.ladesau.domain.model.Distance
import de.ladesau.domain.model.GeoPoint
import de.ladesau.domain.model.StationId
import de.ladesau.domain.rules.NearbyOverview
import de.ladesau.domain.rules.NearbyStation

/**
 * Hält Auswahl und Reihenfolge der Zeilen fest, bis sich neu sortieren lohnt: wenn du selbst
 * aktualisierst, nach [RESORT_AFTER] Fahrt oder wenn die erste Station hinter dir liegt oder wegfällt.
 *
 * Erlaubt Android Auto freie Aktualisierungen, rücken auch bei jeder Lücke Stationen nach.
 * Sonst zählen neue Zeilentitel als einer von fünf Schritten. Dann füllt sich die Liste nur einmal
 * auf, sobald der Abruf fertig ist, und ändert sich höchstens [MAX_COUNTED_CHANGES]-mal von allein.
 * Danach bitten wir darum, selbst zu aktualisieren, denn das zählt nie.
 */
internal class PinnedOrder {
    private val track = DrivenTrack()
    private var pinned: List<NearbyStation>? = null
    private var sortedAt: GeoPoint? = null
    private var countedChanges = 0
    private var hasFilledUp = false
    private var released = false

    /** Du hast selbst aktualisiert: Die nächste Reihenfolge ist frei. */
    fun release() {
        released = true
    }

    /** @param isComplete ob der laufende Abruf fertig ist, also keine weitere Etappe mehr kommt */
    fun arrange(
        overview: NearbyOverview,
        position: GeoPoint,
        limit: Int,
        refreshIsFree: Boolean,
        isComplete: Boolean,
    ): Arrangement {
        track.moveTo(position)
        val shown = pinned
        val isOutdated = shown != null && isOutdated(shown, overview, position)
        val hasGap = shown != null && hasGap(shown, overview, limit)
        val fillsUp = hasGap && (refreshIsFree || (isComplete && !hasFilledUp))
        var needsRefresh = false
        if (shown == null || released || isOutdated || fillsUp || shown.size > limit) {
            val sorted = sort(overview, limit)
            val isFree = shown == null || released || refreshIsFree || sorted.ids() == shown.ids()
            // Mehr Zeilen als erlaubt darf es nie geben, auch wenn das einen Schritt kostet.
            if (isFree || countedChanges < MAX_COUNTED_CHANGES || shown.size > limit) {
                if (!isFree) {
                    countedChanges++
                    if (hasGap) hasFilledUp = true
                }
                pinned = sorted
                sortedAt = position
                released = false
            } else {
                needsRefresh = isOutdated
            }
        }
        val current = overview.stations.associateBy { it.station.id }
        val rows = pinned.orEmpty().map {
            current[it.station.id] ?: it.copy(distance = position.distanceTo(it.station.position))
        }
        pinned = rows
        return Arrangement(
            rows = rows,
            recommended = overview.recommendation?.station?.takeUnless(track::hasPassed)?.station?.id,
            outOfReach = rows.ids().toSet() - current.keys,
            needsRefresh = needsRefresh,
        )
    }

    private fun isOutdated(shown: List<NearbyStation>, overview: NearbyOverview, position: GeoPoint): Boolean {
        val drivenFar = sortedAt?.let { it.distanceTo(position) >= RESORT_AFTER } ?: false
        val first = shown.firstOrNull() ?: return drivenFar
        val firstNow = overview.stations.find { it.station.id == first.station.id }
        return drivenFar || firstNow == null || track.hasPassed(firstNow)
    }

    /** Eine Zeile ist frei oder ihre Station weggefallen. */
    private fun hasGap(shown: List<NearbyStation>, overview: NearbyOverview, limit: Int): Boolean =
        shown.size < minOf(limit, overview.stations.size) ||
            !overview.stations.ids().containsAll(shown.ids())

    /**
     * Empfehlung zuerst, dann wie in [NearbyOverview]: nach Entfernung, Unbekanntes dahinter.
     * Was hinter dir liegt, kommt ganz ans Ende (die Sortierung ist stabil).
     */
    private fun sort(overview: NearbyOverview, limit: Int): List<NearbyStation> {
        val recommended = overview.recommendation?.station?.station?.id
        return overview.stations
            .sortedWith(compareBy({ track.hasPassed(it) }, { it.station.id != recommended }))
            .take(limit)
    }

    private fun List<NearbyStation>.ids() = map { it.station.id }

    companion object {
        /** Auf der Autobahn gut zwei, auf der Landstraße vier Minuten: selten genug, um nicht abzulenken. */
        val RESORT_AFTER = Distance(5_000.0)

        /** Von fünf Schritten bleiben so drei: eine Meldung vorab, die erste Liste und die Stationsansicht. */
        const val MAX_COUNTED_CHANGES = 2
    }
}

/** Was die Liste zeigt. */
internal data class Arrangement(
    val rows: List<NearbyStation>,
    /** Fehlt, wenn du an der empfohlenen Station schon vorbei bist. */
    val recommended: StationId?,
    /** Zeilen, die nur noch stehen, weil ihr Wegfall einen Schritt kosten würde. Ihre Belegung ist veraltet. */
    val outOfReach: Set<StationId>,
    /** Die Reihenfolge ist überholt, darf sich aber nicht mehr von allein ändern. */
    val needsRefresh: Boolean,
)
