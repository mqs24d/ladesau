package de.ladesau.domain.model

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Ein Punkt auf der Erde. */
public data class GeoPoint(val latitude: Double, val longitude: Double) {
    init {
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0) { "Ungültige Koordinate" }
    }

    /** Luftlinie, nicht Fahrstrecke. */
    public fun distanceTo(other: GeoPoint): Distance {
        val dLat = Math.toRadians(other.latitude - latitude)
        val dLon = Math.toRadians(other.longitude - longitude)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(latitude)) * cos(Math.toRadians(other.latitude)) * sin(dLon / 2).pow(2)
        return Distance(2 * EARTH_RADIUS_METERS * asin(sqrt(a.coerceAtMost(1.0))))
    }

    private companion object {
        const val EARTH_RADIUS_METERS = 6_371_000.0
    }
}

@JvmInline
public value class Distance(public val meters: Double) : Comparable<Distance> {
    override fun compareTo(other: Distance): Int = meters.compareTo(other.meters)
}

/** Umkreis, in dem gesucht wird. */
public data class SearchArea(val center: GeoPoint, val radius: Distance)
