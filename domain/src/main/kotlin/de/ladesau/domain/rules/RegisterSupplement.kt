package de.ladesau.domain.rules

import de.ladesau.domain.model.Distance
import de.ladesau.domain.model.Station
import de.ladesau.domain.port.StationSnapshot
import kotlin.math.abs

/**
 * Ergänzt Stationen, die nur im Ladesäulenregister stehen.
 *
 * Betreibernamen helfen beim Vergleich nicht: Im Register steht oft der Standortpartner, live der Dienstleister.
 * Dieselbe Säule erkennen wir deshalb an der EVSE-Kennung oder daran, dass ganz in der Nähe eine
 * Live-Station derselben Leistungsklasse steht. Die Klasse zählt, weil neben langsamen Säulen oft
 * Schnelllader eines anderen Betreibers stehen.
 *
 * Die Abstände stammen aus einer Stichprobe vom 26.12.2026, siehe PLAN.md, Abschnitt 2.
 */
public object RegisterSupplement {
    /** Von 92 Säulen mit gleicher Kennung lagen 88 so nah beieinander. Dahinter beginnen fremde Nachbarn. */
    public val SAME_COLUMN: Distance = Distance(50.0)

    /** Registerstationen, die in [live] fehlen. */
    public fun missing(registered: List<Station>, live: StationSnapshot): List<Station> {
        val liveIds = live.stations.flatMapTo(mutableSetOf()) { station -> station.chargePoints.map { it.id } }
        val candidates = live.stations.map(::Candidate)
        return registered.filter { station ->
            // Am Rand wäre die passende Live-Station womöglich nicht mehr geladen.
            val fromCenter = live.coveredArea.center.distanceTo(station.position).meters
            fromCenter + SameAddress.REACH.meters <= live.coveredArea.radius.meters &&
                station.chargePoints.none { it.id in liveIds } &&
                Candidate(station).let { registerStation -> candidates.none(registerStation::isSameColumnAs) }
        }
    }

    private class Candidate(val station: Station) {
        private val address = SameAddress.keyOf(station.address)
        private val powers = station.chargePoints.mapNotNull { it.maxPower }
        private val hasFast = powers.any { it >= FAST_CHARGING }
        private val hasSlow = powers.any { it < FAST_CHARGING }

        fun isSameColumnAs(live: Candidate): Boolean {
            // Spart bei Hunderten Stationen fast alle Entfernungsberechnungen.
            if (abs(station.position.latitude - live.station.position.latitude) > MAX_LATITUDE_GAP) return false
            if (if (hasFast) !live.hasFast else !live.hasSlow) return false
            val distance = station.position.distanceTo(live.station.position)
            return distance <= SAME_COLUMN || (distance <= SameAddress.REACH && address != null && address == live.address)
        }
    }

    /** Etwas mehr als [SameAddress.REACH]. */
    private const val MAX_LATITUDE_GAP = 0.0025
}
