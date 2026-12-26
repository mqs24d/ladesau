package de.ladesau.presentation

import de.ladesau.domain.model.Distance
import de.ladesau.domain.model.OccupiedReason
import de.ladesau.domain.model.Operator
import de.ladesau.domain.model.PlugType
import de.ladesau.domain.model.Power
import de.ladesau.domain.model.Station
import de.ladesau.domain.rules.AssessedPoint
import de.ladesau.domain.rules.Availability
import de.ladesau.domain.rules.NearbyOverview
import de.ladesau.domain.rules.NearbyStation
import de.ladesau.domain.rules.PointAssessment
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Alle Formulierungen, die Handy und Auto gemeinsam nutzen. */
public object Wording {
    private val time = DateTimeFormatter.ofPattern("HH:mm", Locale.GERMANY)

    /** Enthält nie veränderliche Werte: Android Auto wertet neue Titel als neuen Schritt. */
    public fun title(station: Station): String =
        listOf(shortName(station.operator), station.address.street).filter(String::isNotBlank).joinToString(" · ")

    public fun town(station: Station): String =
        "${station.address.postalCode} ${station.address.city}".trim()

    public fun availability(availability: Availability): String = with(availability) {
        when {
            free > 0 -> "$free von $total frei"
            unclear == total -> "Status unbekannt"
            outOfService == total -> "Außer Betrieb"
            unclear > 0 -> "Keiner sicher frei ($unclear von $total unklar)"
            else -> "0 von $total frei"
        }
    }

    public fun distance(distance: Distance): String =
        if (distance.meters < 950) {
            "${(distance.meters / 50).roundToInt() * 50} m"
        } else {
            String.format(Locale.GERMANY, "%.1f km", distance.meters / 1_000)
        }

    public fun power(power: Power): String = "${power.watts / 1_000} kW"

    public fun point(assessed: AssessedPoint): String = when (val it = assessed.assessment) {
        PointAssessment.Free -> "frei"
        PointAssessment.OutOfService -> "außer Betrieb"
        is PointAssessment.Occupied.Overstay -> overstay(it.elapsed)
        is PointAssessment.Occupied.Normal -> {
            val what = when (it.reason) {
                OccupiedReason.CHARGING -> "lädt"
                OccupiedReason.BLOCKED -> "blockiert"
                OccupiedReason.RESERVED -> "reserviert"
            }
            it.elapsed?.let { elapsed -> "$what seit ${duration(elapsed)}" } ?: "$what, Beginn unbekannt"
        }
        is PointAssessment.Unclear ->
            it.implausiblyOccupiedFor?.let { elapsed -> "unklar, belegt gemeldet seit ${duration(elapsed)}" }
                ?: "Status unbekannt"
    }

    public fun pointEquipment(assessed: AssessedPoint): String =
        assessed.point.connectors.sortedByDescending { it.maxPower }.map { "${plug(it.plug)} ${power(it.maxPower)}" }.distinct().joinToString(", ")

    /** Die Dauer steht immer dabei, das Symbol nie allein. */
    public fun overstay(vararg elapsed: Duration): String = "🐷 Ladesau seit ${elapsed.joinToString(", ", transform = ::duration)}"

    /** Nur für die Liste im Auto, wo [overstay] nicht in eine Zeile passt: lieber ohne das Wort als ohne die Dauer. */
    public fun overstayShort(elapsed: Duration): String = "🐷 ${duration(elapsed)}"

    /**
     * Was eine volle Station in der Liste erklärt: die Ladesau, sonst die längste Belegung.
     * `null`, wenn etwas frei ist oder kein Punkt mit bekanntem Beginn belegt ist.
     */
    public fun longestOccupied(station: NearbyStation): String? = when {
        station.availability.free > 0 -> null
        else -> station.longestOverstay?.let { overstay(it) }
            ?: elapsed<PointAssessment.Occupied>(station.points).firstOrNull()?.let { "längste Belegung ${duration(it)}" }
    }

    /** Alle bekannten Belegungsdauern, Ladesäue zuerst, sonst längste zuerst: „🐷 Ladesau seit 1 Std. 50 min · 34 min, 6 min". */
    public fun occupiedDurations(points: List<AssessedPoint>): String? {
        val overstays = elapsed<PointAssessment.Occupied.Overstay>(points)
        val others = elapsed<PointAssessment.Occupied.Normal>(points)
        return listOfNotNull(
            if (overstays.isEmpty()) null else overstay(*overstays.toTypedArray()),
            if (others.isEmpty()) null else others.joinToString(", ", transform = ::duration),
        ).joinToString(" · ").ifEmpty { null }
    }

    private inline fun <reified T : PointAssessment.Occupied> elapsed(points: List<AssessedPoint>): List<Duration> =
        points.mapNotNull { (it.assessment as? T)?.elapsed }.sortedDescending()

    public fun duration(duration: Duration): String {
        val minutes = duration.toMinutes()
        return when {
            minutes < 1 -> "unter 1 min"
            minutes < 60 -> "$minutes min"
            minutes < 24 * 60 -> "${minutes / 60} Std. ${minutes % 60} min"
            minutes < 48 * 60 -> "1 Tag"
            else -> "${minutes / (24 * 60)} Tagen"
        }
    }

    public fun takenAt(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): String =
        "Stand ${time.format(instant.atZone(zone))} Uhr"

    public fun nothingFound(overview: NearbyOverview): String =
        "Keine passende Station im Umkreis von ${(overview.coveredArea.radius.meters / 1_000).roundToInt()} km"

    public fun problem(problem: Problem): String = when (problem) {
        Problem.LOCATION_PERMISSION_MISSING -> "Ladesau braucht deinen Standort, um Stationen in der Nähe zu finden."
        Problem.LOCATION_UNAVAILABLE -> "Dein Standort ist gerade nicht verfügbar."
        Problem.SOURCE_UNREACHABLE -> "Keine Verbindung zu den Ladedaten."
        Problem.SOURCE_BUSY -> "Zu viele Abfragen. Gleich geht es weiter."
        Problem.SOURCE_BROKEN -> "Die Ladedaten sind gerade nicht lesbar."
    }

    /** „Tesla" statt „Tesla, Inc.": Beim Fahren zählt jedes Zeichen. */
    private fun shortName(operator: Operator): String =
        operator.name.replace(LEGAL_FORM, "").trim().ifEmpty { operator.name }

    private val LEGAL_FORM = Regex("[, ]+(GmbH|AG|SE|Inc\\.?|KG|eG|B\\.?V\\.?|mbH|& Co\\.?)(?=[ ,.]|$).*$")

    private fun plug(plug: PlugType): String = when (plug) {
        PlugType.CCS -> "CCS"
        PlugType.TYPE_2 -> "Typ 2"
        PlugType.CHADEMO -> "CHAdeMO"
        PlugType.OTHER -> "anderer Stecker"
    }
}
