package de.ladesau.source.ocpdb

import de.ladesau.domain.port.StationSourceException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.time.Clock
import java.time.Duration
import java.time.Instant

/**
 * Weiß, welche Quellen hinter OCPDB noch liefern. OCPDB selbst führt auch stehengebliebene als `ACTIVE`.
 *
 * `realtime_data_updated_at` nennt bei den meisten Quellen die Veröffentlichung der letzten Lieferung, nicht den
 * letzten Abruf. Geliefert wird oft nur, wenn sich etwas ändert. Ein großes Netz schweigt deshalb nie lange, ein
 * kleines schon: Je weniger Locations eine Quelle hat, desto länger darf sie still sein ([longestSilence]).
 *
 * Nicht für gleichzeitige Aufrufe gedacht, [OcpdbStationSource] ruft nacheinander auf.
 */
internal class OcpdbDeliveries(private val api: OcpdbApi, private val clock: Clock) {

    /** [silence]: wie lange die letzte Lieferung jeder Quelle bei der Antwort her war. */
    private class Answer(val at: Instant, val silence: Map<String, Duration>)

    private var last: Answer? = null
    private var nextQuestionAt: Instant = Instant.MIN

    /** Größe je Quelle. Ändert sich kaum und wird nur für Quellen gebraucht, die länger schweigen. */
    private val sizes = mutableMapOf<String, Int>()

    /** Fragt OCPDB, wenn es wieder Zeit ist. Ein Fehlschlag bleibt folgenlos, siehe [areCurrent]. */
    suspend fun refresh() {
        val now = clock.instant()
        if (now < nextQuestionAt) return
        try {
            val answer = Answer(now, api.sources().mapNotNull { it.silenceAt(now) }.toMap())
            last = answer
            learnSizes(answer.silence.filterValues { it > SHORTEST_LIMIT && it <= LONGEST_LIMIT }.keys - sizes.keys)
            nextQuestionAt = now + ASK_EVERY
        } catch (_: StationSourceException) {
            // Wurde nur das Warten abgebrochen, darf der nächste Aufruf sofort wieder fragen.
            currentCoroutineContext().ensureActive()
            nextQuestionAt = now + PAUSE_AFTER_FAILURE
        }
    }

    /**
     * Ob die Meldungen von [source] noch als aktuell gelten. Ohne brauchbare Antwort von OCPDB zählt nur, was die
     * Daten selbst belegen: Hat sich an [loaded], den Locations dieser Quelle, gerade erst etwas geändert, liefert sie.
     */
    fun areCurrent(source: String, loaded: List<LocationDto>): Boolean {
        val now = clock.instant()
        val answered = last?.takeIf { Duration.between(it.at, now) < TRUST_ANSWER_FOR }?.silence?.get(source)
        val silence = answered ?: loaded.youngestChange(now)?.let { Duration.between(it, now) } ?: return false
        return silence <= longestSilence(sizes[source])
    }

    private suspend fun learnSizes(sources: Set<String>) = coroutineScope {
        sources.map { source -> async { source to sizeOf(source) } }.awaitAll()
            .forEach { (source, size) -> if (size != null) sizes[source] = size }
    }

    private suspend fun sizeOf(source: String): Int? = try {
        api.countOf(source)
    } catch (_: StationSourceException) {
        null
    }

    private fun SourceDto.silenceAt(now: Instant): Pair<String, Duration>? =
        realtimeDataUpdatedAt?.let(OcpdbTranslator::instant)?.let { uid to Duration.between(it, now) }

    /** Zeitpunkte in der Zukunft belegen nichts. Kleine Abweichungen der Uhren sind normal. */
    private fun List<LocationDto>.youngestChange(now: Instant): Instant? =
        asSequence().flatMap { it.evses }
            .mapNotNull { it.statusLastUpdated?.let(OcpdbTranslator::instant) }
            .filter { it <= now + CLOCK_TOLERANCE }
            .maxOrNull()

    private companion object {
        /** EnBW liegt im Normalbetrieb rund 10 Minuten zurück, alle anderen großen Quellen unter 2. */
        val SHORTEST_LIMIT: Duration = Duration.ofMinutes(15)

        /** Auch das kleinste Netz muss sich einmal am Tag melden. */
        val LONGEST_LIMIT: Duration = Duration.ofHours(24)

        /** Ab dieser Größe gilt [SHORTEST_LIMIT]. Gesetzt, nicht gemessen. */
        const val LARGE_SOURCE = 1_000

        val ASK_EVERY: Duration = Duration.ofMinutes(5)
        val PAUSE_AFTER_FAILURE: Duration = Duration.ofMinutes(1)

        /** Überbrückt kurze Ausfälle der Abfrage. */
        val TRUST_ANSWER_FOR: Duration = Duration.ofMinutes(15)

        val CLOCK_TOLERANCE: Duration = Duration.ofMinutes(3)

        /** Halb so viele Locations dürfen doppelt so lange schweigen. Bei unbekannter Größe gilt die strenge Grenze. */
        fun longestSilence(size: Int?): Duration {
            if (size == null) return SHORTEST_LIMIT
            return SHORTEST_LIMIT.multipliedBy(LARGE_SOURCE.toLong()).dividedBy(size.coerceAtLeast(1).toLong())
                .coerceIn(SHORTEST_LIMIT, LONGEST_LIMIT)
        }
    }
}
