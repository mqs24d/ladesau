package de.ladesau.ui.car

import de.ladesau.domain.model.ChargingNeed
import de.ladesau.domain.model.Distance
import de.ladesau.domain.model.GeoPoint
import de.ladesau.domain.model.OperatorFilter
import de.ladesau.domain.model.PreferredOperators
import de.ladesau.domain.model.StationId
import de.ladesau.domain.rules.NearbyOverview
import de.ladesau.domain.rules.NearbyStation

/**
 * Hält Auswahl und Reihenfolge der Zeilen fest, bis sich neu sortieren lohnt: wenn du selbst
 * aktualisierst, am Handy etwas anderes wählst ([Choice]), nach [RESORT_AFTER] Fahrt oder wenn die erste Station
 * hinter dir liegt oder wegfällt.
 *
 * Erlaubt Android Auto freie Aktualisierungen, rücken auch bei jeder Lücke Stationen nach.
 * Sonst zählen neue Zeilentitel als einer von fünf Schritten. Dann füllt sich die Liste nur einmal
 * auf, sobald der Abruf fertig ist. Dabei kommen auch nahe Registerstationen dazu, die zuletzt eintreffen.
 * Insgesamt ändert sie sich höchstens [MAX_COUNTED_CHANGES]-mal von allein.
 * Danach bitten wir darum, selbst zu aktualisieren, denn das zählt nie.
 */
internal class PinnedOrder {
    private val track = DrivenTrack()
    private var pinned: List<NearbyStation>? = null
    private var sortedAt: GeoPoint? = null
    private var sortedFor: Choice? = null
    private var countedChanges = 0
    private var hasFilledUp = false
    private var hasSeenComplete = false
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
        // Der erste fertige Abruf darf auch eine volle Liste noch einmal ordnen: Erst jetzt ist das Register dabei.
        val isFirstComplete = isComplete && !hasSeenComplete
        if (isComplete) hasSeenComplete = true
        val fillsUp = (hasGap && refreshIsFree) || ((hasGap || isFirstComplete) && isComplete && !hasFilledUp)
        var needsRefresh = false
        if (shown == null || released || isOutdated || fillsUp || shown.size > limit) {
            val sorted = sort(overview, limit)
            val isFree = shown == null || released || refreshIsFree || sorted.ids() == shown.ids()
            // Mehr Zeilen als erlaubt darf es nie geben, auch wenn das einen Schritt kostet.
            if (isFree || countedChanges < MAX_COUNTED_CHANGES || shown.size > limit) {
                if (!isFree) {
                    countedChanges++
                    if (fillsUp) hasFilledUp = true
                }
                pinned = sorted
                sortedAt = position
                sortedFor = Choice(overview)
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
            recommended = recommendedAhead(overview)?.station?.id,
            outOfReach = rows.ids().toSet() - current.keys,
            needsRefresh = needsRefresh,
        )
    }

    private fun isOutdated(shown: List<NearbyStation>, overview: NearbyOverview, position: GeoPoint): Boolean {
        if (Choice(overview) != sortedFor) return true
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
     * Zuerst, was wir unter den Stationen vor dir empfehlen. Dann wie in [NearbyOverview]
     * nach Entfernung. Was hinter dir liegt, kommt ganz ans Ende (die Sortierung ist stabil).
     *
     * Reichen die Zeilen nicht, verdrängen Stationen ohne bekannten Status höchstens [MAX_UNKNOWN] andere,
     * die noch vor dir liegen. Zeilen, die sonst leer blieben, dürfen sie alle füllen.
     */
    private fun sort(overview: NearbyOverview, limit: Int): List<NearbyStation> {
        val first = recommendedAhead(overview)
        val sorted = overview.stations
            .sortedWith(compareBy({ track.hasPassed(it) }, { it != first }))
        val surplus = sorted.filter { !it.availability.isKnown }.drop(MAX_UNKNOWN).ids().toSet()
        val chosen = sorted
            .sortedWith(compareBy({ track.hasPassed(it) }, { it.station.id in surplus }))
            .take(limit).ids().toSet()
        return sorted.filter { it.station.id in chosen }
    }

    /** Was hinter dir liegt, empfehlen wir im Auto nicht, dafür die nächste vor dir. */
    private fun recommendedAhead(overview: NearbyOverview): NearbyStation? =
        overview.recommendationAmong { !track.hasPassed(it) }?.station

    /** Was du am Handy gewählt hast und die Liste ändert. */
    private data class Choice(val need: ChargingNeed, val operatorFilter: OperatorFilter, val preferred: PreferredOperators) {
        constructor(overview: NearbyOverview) : this(overview.need, overview.operatorFilter, overview.preferredOperators)
    }

    private fun List<NearbyStation>.ids() = map { it.station.id }

    companion object {
        /** Auf der Autobahn gut zwei, auf der Landstraße vier Minuten: selten genug, um nicht abzulenken. */
        val RESORT_AFTER = Distance(5_000.0)

        /** Genug für die Säule um die Ecke, ohne dass freie Stationen fehlen. */
        const val MAX_UNKNOWN = 2

        /** Von fünf Schritten bleiben so drei: eine Meldung vorab, die erste Liste und die Stationsansicht. */
        const val MAX_COUNTED_CHANGES = 2
    }
}

/** Was die Liste zeigt. */
internal data class Arrangement(
    val rows: List<NearbyStation>,
    /** Liegt immer vor dir. `null`, wenn dort nichts frei ist. */
    val recommended: StationId?,
    /** Zeilen, die nur noch stehen, weil ihr Wegfall einen Schritt kosten würde. Ihre Belegung ist veraltet. */
    val outOfReach: Set<StationId>,
    /** Die Reihenfolge ist überholt, darf sich aber nicht mehr von allein ändern. */
    val needsRefresh: Boolean,
)
