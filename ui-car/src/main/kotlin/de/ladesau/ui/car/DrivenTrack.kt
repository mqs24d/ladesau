package de.ladesau.ui.car

import de.ladesau.domain.model.Distance
import de.ladesau.domain.model.GeoPoint
import de.ladesau.domain.rules.NearbyStation

/** Merkt sich, wo du vor mindestens einem Kilometer warst. Daraus folgt, was schon hinter dir liegt. */
internal class DrivenTrack {
    private var earlier: GeoPoint? = null
    private var latest: GeoPoint? = null

    fun moveTo(position: GeoPoint) {
        val last = latest
        if (last == null || last.distanceTo(position) >= NOTICEABLE) {
            earlier = last
            latest = position
        }
    }

    /**
     * Vorbei heißt: Du entfernst dich von der Station und bist schon über einen Kilometer weg.
     * Kehrst du um, gilt sie nach einem Kilometer wieder als vor dir.
     */
    fun hasPassed(station: NearbyStation): Boolean {
        val before = earlier?.distanceTo(station.station.position) ?: return false
        return station.distance > NOTICEABLE && station.distance > before
    }

    private companion object {
        /** Größer als übliche Sprünge der Ortung, klein genug, um in der Stadt noch umzukehren. */
        val NOTICEABLE = Distance(1_000.0)
    }
}
