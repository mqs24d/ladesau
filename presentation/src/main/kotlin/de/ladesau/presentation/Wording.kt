package de.ladesau.presentation

import de.ladesau.domain.model.Distance
import de.ladesau.domain.model.OccupiedReason
import de.ladesau.domain.model.Money
import de.ladesau.domain.model.OperatorFilter
import de.ladesau.domain.model.PlugType
import de.ladesau.domain.model.Power
import de.ladesau.domain.model.PreferredOperators
import de.ladesau.domain.model.PriceRange
import de.ladesau.domain.model.Station
import de.ladesau.domain.model.Tariff
import de.ladesau.domain.model.TimeFee
import de.ladesau.domain.rules.AssessedPoint
import de.ladesau.domain.rules.Availability
import de.ladesau.domain.rules.NearbyOverview
import de.ladesau.domain.rules.NearbyStation
import de.ladesau.domain.rules.PointAssessment
import de.ladesau.domain.rules.PriceComparison
import de.ladesau.domain.rules.Recommendation
import de.ladesau.domain.rules.StationPrice
import de.ladesau.domain.rules.TariffPrice
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Alle Formulierungen, die Handy und Auto gemeinsam nutzen. */
public object Wording {
    private val time = DateTimeFormatter.ofPattern("HH:mm", Locale.GERMANY)
    private val date = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.GERMANY)

    /** Enthält nie veränderliche Werte: Android Auto wertet neue Titel als neuen Schritt. */
    public fun title(station: Station): String =
        listOf(station.operator.shortName, station.address.street).filter(String::isNotBlank).joinToString(" · ")

    /**
     * Derselbe Titel in immer kürzeren Fassungen, die längste zuerst. Betreiber und Straße bleiben in jeder
     * erkennbar, denn zwei Stationen desselben Betreibers unterscheidet nur die Straße.
     */
    public fun titles(station: Station): List<String> {
        val street = station.address.street.replace("straße", "str.").replace("Straße", "Str.").replace("Platz", "Pl.").replace("platz", "pl.")
        val operator = station.operator.shortName
        val firstWord = operator.split(' ', '-').first().takeIf { it.length >= MIN_OPERATOR_LETTERS } ?: operator
        val shorter = listOf(operator, firstWord).map { listOf(it, street).filter(String::isNotBlank).joinToString(" · ") }
        return (listOf(title(station)) + shorter).distinct()
    }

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

    /** Hinter einer Entfernung in den Details. Sie gilt ab dem Suchort, wenn nicht um dich herum gesucht wird. */
    public fun asTheCrowFlies(isElsewhere: Boolean): String = if (isElsewhere) "Luftlinie vom Suchort" else "Luftlinie"

    public const val SEARCHED_ELSEWHERE: String = "Suche an der gewählten Kartenstelle, Entfernungen ab dort"
    public const val SEARCH_HERE: String = "Hier suchen"
    public const val SEARCHING: String = "Sucht …"
    public const val AROUND_ME: String = "Mein Umkreis"

    /** Was TalkBack zur Karte sagt. */
    public fun map(stations: Int): String =
        if (stations == 0) "Karte ohne Stationen" else "Karte, ${stationCount(stations)}. Alle stehen auch in der Liste."

    public fun openStation(nearby: NearbyStation): String =
        "${title(nearby.station)} öffnen, ${availability(nearby.availability)}, ${distance(nearby.distance)}"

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
        "Keine passende Station ${if (overview.preferences.operatorFilter.isActive) "der gewählten Betreiber " else ""}" +
            "im Umkreis von ${(overview.coveredArea.radius.meters / 1_000).roundToInt()} km"

    /** Beschriftung des Betreiberfilters: „Betreiber", „EWE Go" oder „3 Betreiber". */
    public fun operatorFilter(filter: OperatorFilter): String = when (filter.names.size) {
        0 -> "Betreiber"
        1 -> filter.names.single()
        else -> "${filter.names.size} Betreiber"
    }

    public fun stationCount(count: Int): String = when (count) {
        0 -> "Gerade keine passende Station im Umkreis"
        1 -> "1 Station"
        else -> "$count Stationen"
    }

    /** Preis in der Liste am Handy: „0,62 €/kWh, falls Partner · EWE Go". */
    public fun price(price: StationPrice): String = price.uniform?.let(::price) ?: PRICE_VARIES

    /** Preis samt Tarif und Vorbehalten. Der Vorbehalt steht direkt hinter dem Preis, damit er nicht zuerst wegfällt. */
    public fun price(comparison: PriceComparison): String = comparison.cheapest?.let {
        listOfNotNull(conditionalPrice(it), it.tariff.name, if (it.maybeOutdated) PRICE_OUTDATED else null).joinToString(" · ")
    } ?: PRICE_UNKNOWN

    /**
     * Preis in der Liste im Auto, wo jede Zeile jederzeit abgeschnitten werden kann. Deshalb steht alles, was den
     * Preis einschränkt, schon davor: „bis 0,89 €" bei einer Spanne, „evtl." bei jedem Vorbehalt. Der Grund folgt dahinter.
     */
    public fun priceShort(price: StationPrice): String = price.uniform?.let(::comparisonShort) ?: PRICE_VARIES

    /** Wie [priceShort], für einen einzelnen Ladepunkt. */
    public fun comparisonShort(comparison: PriceComparison): String {
        val cheapest = comparison.cheapest ?: return PRICE_UNKNOWN
        val range = cheapest.price.perKwh
        val amount = listOfNotNull(
            if (cheapest.onlyIfPartner || cheapest.maybeOutdated) "evtl." else null,
            if (range.isExact) null else "bis",
            money(range.highest),
            cheapest.tariff.name,
        ).joinToString(" ")
        return listOfNotNull(
            amount,
            if (cheapest.onlyIfPartner) ONLY_IF_PARTNER else null,
            if (cheapest.maybeOutdated) PRICE_OUTDATED else null,
        ).joinToString(", ")
    }

    /** Was in den Details zum günstigsten Preis gehört: Zeitgebühr und Tarife, die günstiger sein könnten. */
    public fun priceNotes(comparison: PriceComparison): List<String> = listOfNotNull(
        comparison.cheapest?.price?.timeFee?.let(::timeFee),
        comparison.maybeCheaper.takeIf { it.isNotEmpty() }
            ?.joinToString("; ", prefix = "Evtl. günstiger: ") {
                "${it.tariff.name} ${conditionalPrice(it)}" + if (it.maybeOutdated) ", $PRICE_OUTDATED" else ""
            },
    )

    private fun conditionalPrice(price: TariffPrice): String =
        perKwh(price.price.perKwh) + if (price.onlyIfPartner) ", $ONLY_IF_PARTNER" else ""

    public fun perKwh(range: PriceRange): String =
        if (range.isExact) "${money(range.highest)}/kWh" else "${amount(range.lowest)} bis ${money(range.highest)}/kWh"

    public fun timeFee(fee: TimeFee): String {
        val minutes = fee.after.toMinutes()
        val after = if (minutes >= 60 && minutes % 60 == 0L) "${minutes / 60} Std." else duration(fee.after)
        return "Zeitgebühr ab $after: ${money(fee.perMinute)}/min" + fee.atMost?.let { ", höchstens ${money(it)}" }.orEmpty()
    }

    public fun monthlyFee(tariff: Tariff): String =
        if (tariff.monthlyFee == Money.ZERO) "Keine Grundgebühr" else "Grundgebühr ${money(tariff.monthlyFee)} im Monat"

    /** Preise eines Tarifs in der Auswahl, je Art von Säule eine Zeile. */
    public fun tariffPrices(tariff: Tariff): List<String> = listOf(
        "Säulen von ${tariff.provider.name}: ${tariff.ownPrice?.let { perKwh(it.perKwh) } ?: PRICE_UNKNOWN}",
        "Fremde Säulen: ${tariff.partnerPrice?.let { "${perKwh(it.perKwh)}, $ONLY_IF_PARTNER" } ?: PRICE_UNKNOWN}",
    )

    public fun checkedOn(tariff: Tariff, today: LocalDate = LocalDate.now()): String =
        "Preise geprüft am ${date.format(tariff.check.on)}" + if (tariff.check.isOutdated(today)) ", evtl. veraltet" else ""

    /** Hinweis auf die Tarifauswahl, solange es keine Preise gibt. `null`, wenn du Tarife gewählt hast oder sie noch laden. */
    public fun wayToTariffs(tariffs: MyTariffsState): String? = when {
        tariffs.isListBroken -> "Preise sind gerade nicht verfügbar"
        tariffs.available == null -> null
        tariffs.mine.isEmpty() -> "Tarife wählen, um Preise zu sehen"
        else -> null
    }

    /** Was im Einstellungsmenü unter „Meine Tarife" steht. */
    public fun chosenTariffs(tariffs: MyTariffsState): String = when {
        tariffs.isListBroken -> "Preise sind gerade nicht verfügbar"
        tariffs.available == null -> "Lädt …"
        else -> tariffs.mine.joinToString(", ") { it.name }.ifEmpty { NOTHING_CHOSEN }
    }

    /** Was im Einstellungsmenü unter „Bevorzugte Betreiber" steht. */
    public fun preferredOperators(preferred: PreferredOperators): String =
        preferred.names.sorted().joinToString(", ").ifEmpty { NOTHING_CHOSEN }

    public const val SETTINGS: String = "Einstellungen"
    public val PREFERRED_OPERATORS_EXPLAINED: String =
        "Ist bei einem bevorzugten Betreiber etwas frei, wird er zuerst empfohlen. Das gilt, solange seine Station höchstens " +
            "${(Recommendation.MAX_DETOUR.meters / 1_000).roundToInt()} km weiter weg ist als die nächste freie (Luftlinie). " +
            "Zu sehen bleiben alle. Die Auswahl gilt auch im Auto und bleibt gespeichert."
    public const val OPERATORS_NOT_LOADED: String = "Die Betreiber in deiner Umgebung erscheinen hier, sobald die Stationen geladen sind."

    public const val TARIFF_LIST_BROKEN: String = "Die Tarifliste ist nicht lesbar. Stationen und Status siehst du trotzdem, nur ohne Preise."
    public const val PRICES_WITHOUT_GUARANTEE: String = "Preise ohne Gewähr. Verbindlich ist die App des Anbieters."
    /** Kürzere erste Wörter wie „EWE" oder „Die" sagen allein zu wenig. */
    private const val MIN_OPERATOR_LETTERS = 4
    private const val NOTHING_CHOSEN = "Keine gewählt"
    private const val PRICE_UNKNOWN = "Preis unbekannt"
    private const val PRICE_VARIES = "Preis je nach Ladepunkt"
    private const val PRICE_OUTDATED = "Preis evtl. veraltet"
    private const val ONLY_IF_PARTNER = "falls Partner"

    private fun money(money: Money): String = "${amount(money)} €"

    private fun amount(money: Money): String = String.format(Locale.GERMANY, "%d,%02d", money.cents / 100, money.cents % 100)

    public fun problem(problem: Problem): String = when (problem) {
        Problem.LOCATION_PERMISSION_MISSING -> "Ladesau braucht deinen Standort, um Stationen in der Nähe zu finden."
        Problem.LOCATION_UNAVAILABLE -> "Dein Standort ist gerade nicht verfügbar."
        Problem.SOURCE_UNREACHABLE -> "Keine Verbindung zu den Ladedaten."
        Problem.SOURCE_BUSY -> "Zu viele Abfragen. Gleich geht es weiter."
        Problem.SOURCE_BROKEN -> "Die Ladedaten sind gerade nicht lesbar."
    }

    /** „Tesla" statt „Tesla, Inc.": Beim Fahren zählt jedes Zeichen. */
    private fun plug(plug: PlugType): String = when (plug) {
        PlugType.CCS -> "CCS"
        PlugType.TYPE_2 -> "Typ 2"
        PlugType.CHADEMO -> "CHAdeMO"
        PlugType.OTHER -> "anderer Stecker"
    }
}
