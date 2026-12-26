package de.ladesau.domain.rules

import de.ladesau.domain.model.OperatorFilter

/** Ein Betreiber, der im Umkreis passende Stationen hat, und wie viele es sind. */
public data class OperatorInReach(val name: String, val stations: Int) {
    public companion object {
        /** Alphabetisch. Schreibweisen, die sich nur in Groß- und Kleinschreibung unterscheiden, zählen zusammen. */
        internal fun of(stations: List<NearbyStation>): List<OperatorInReach> =
            stations.map { it.station.operator.shortName }
                .groupBy(OperatorFilter::key)
                .toSortedMap()
                .values
                .map { spellings ->
                    val mostCommon = spellings.groupingBy { it }.eachCount().maxBy { it.value }.key
                    OperatorInReach(mostCommon, spellings.size)
                }
    }
}
