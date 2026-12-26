package de.ladesau.source.ocpdb

import de.ladesau.domain.model.Distance
import de.ladesau.domain.model.SearchArea
import de.ladesau.domain.port.StationSourceException
import de.ladesau.domain.port.StationSourceException.Reason
import java.time.Clock
import java.time.Instant
import kotlin.math.sqrt

/** Vollständiger Inhalt eines Umkreises. [covered] kann kleiner sein als gewünscht. */
internal class WholeArea(val covered: SearchArea, val locations: List<LocationDto>, val askedAt: Instant)

private const val MAX_ATTEMPTS = 5
private val ALWAYS_MANAGEABLE = Distance(5_000.0)

/** Lädt [wanted] in einer Antwort, in dichten Gegenden einen kleineren Umkreis mit rund [comfortableCount] Einträgen. */
internal suspend fun OcpdbApi.wholeArea(feed: Feed, wanted: SearchArea, comfortableCount: Int, clock: Clock): WholeArea {
    var covered = wanted.copy(radius = manageableRadius(feed, wanted, comfortableCount))
    repeat(MAX_ATTEMPTS) {
        val askedAt = clock.instant()
        val page = locations(feed, covered)
        if (!page.isCut) return WholeArea(covered, page.items, askedAt)
        // Zu viele Treffer. Blättern ist bei OCPDB stark begrenzt, also lieber ein kleinerer Umkreis.
        covered = covered.copy(radius = Distance(covered.radius.meters / 2))
    }
    throw StationSourceException(Reason.UNUSABLE_ANSWER)
}

/** Zählen ist billig. In dichten Gegenden den Umkreis gleich passend wählen, statt zweimal groß abzufragen. */
private suspend fun OcpdbApi.manageableRadius(feed: Feed, wanted: SearchArea, comfortableCount: Int): Distance {
    if (wanted.radius <= ALWAYS_MANAGEABLE) return wanted.radius
    val total = count(feed, wanted)
    if (total <= comfortableCount) return wanted.radius
    val shrunk = wanted.radius.meters * sqrt(comfortableCount.toDouble() / total)
    return maxOf(Distance(shrunk), ALWAYS_MANAGEABLE)
}
