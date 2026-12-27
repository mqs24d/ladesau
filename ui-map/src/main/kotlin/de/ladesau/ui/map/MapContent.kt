package de.ladesau.ui.map

import de.ladesau.domain.model.GeoPoint
import de.ladesau.domain.model.StationId
import de.ladesau.domain.rules.Availability
import de.ladesau.domain.rules.NearbyStation
import java.time.Instant

/** Alles, was eine Karte zeigt. Handy und Auto bauen es aus derselben Lage, die auch ihre Liste zeigt. */
public data class MapContent(
    /** Wichtigste zuerst: Überdecken sich zwei Markierungen, liegt die frühere oben. */
    val markers: List<StationMarker>,
    val ownPosition: GeoPoint,
    /** Diese Orte sollen im Bild sein, wenn die Karte ihren Ausschnitt selbst wählt. */
    val focus: List<GeoPoint>,
    /** Stand der Daten. Ein neuer Stand heißt auch: Das Netz ist wieder da. `null`, solange noch keine Daten da sind. */
    val takenAt: Instant?,
    /** Der Suchort, wenn nicht um dich herum gesucht wird. */
    val searchPlace: GeoPoint? = null,
)

/** So viele Stationen wählt die Karte von selbst ins Bild. Mehr lägen in dichten Gegenden übereinander. */
private const val STATIONS_IN_FOCUS = 5

/** Du oder der Suchort, die Empfehlung und die ersten Stationen der Liste. Alle anderen liegen womöglich außerhalb des Bilds. */
public fun focusOn(center: GeoPoint, markers: List<StationMarker>): List<GeoPoint> =
    listOf(center) + markers.sortedBy { !it.isRecommended }.take(STATIONS_IN_FOCUS).map { it.position }

/**
 * Dieselbe Karte, wenn es nur um eine Station geht: [marker] liegt hervorgehoben über allen anderen und
 * steht allein in der Mitte. Seine Nummer behält er, und auch wenn er bisher fehlte, ist er zu sehen.
 */
public fun MapContent.highlighting(marker: StationMarker): MapContent {
    val number = marker.number ?: markers.find { it.station == marker.station }?.number
    return copy(
        markers = listOf(marker.copy(number = number, isHighlighted = true)) + markers.filter { it.station != marker.station },
        focus = listOf(marker.position),
    )
}

public data class StationMarker(
    val station: StationId,
    val position: GeoPoint,
    val status: MarkerStatus,
    /** Nummer der Zeile in der Liste. Ohne Nummer steht in der Markierung ein Zeichen für den Status. */
    val number: Int? = null,
    val isRecommended: Boolean = false,
    /** Nichts frei und mindestens eine Ladesau. Die Dauer dazu steht in Liste und Details. */
    val hasOverstay: Boolean = false,
    /** Die Station, um die es gerade geht. Unabhängig von Status und Empfehlung. */
    val isHighlighted: Boolean = false,
) {
    /** Gleicher Name heißt gleiches Bild: Alles, was das Aussehen ändert, muss hier vorkommen. */
    internal val iconName: String get() = "$status-${number ?: ""}-$isRecommended-$hasOverstay-$isHighlighted"
}

/** Was eine Markierung über die Station sagt. Jeder Status hat eine eigene Form, nicht nur eine Farbe. */
public enum class MarkerStatus {
    FREE,
    OCCUPIED,
    OUT_OF_SERVICE,
    UNKNOWN;

    public companion object {
        public fun of(availability: Availability): MarkerStatus = when {
            availability.free > 0 -> FREE
            availability.occupied > 0 -> OCCUPIED
            availability.unclear > 0 -> UNKNOWN
            else -> OUT_OF_SERVICE
        }
    }
}

public fun NearbyStation.marker(
    number: Int? = null,
    isRecommended: Boolean = false,
    /** Eine veraltete Belegung zeigen wir nicht als frei oder belegt. */
    isCurrent: Boolean = true,
): StationMarker = StationMarker(
    station = station.id,
    position = station.position,
    status = if (isCurrent) MarkerStatus.of(availability) else MarkerStatus.UNKNOWN,
    number = number,
    isRecommended = isRecommended,
    hasOverstay = isCurrent && longestOverstay != null,
)
