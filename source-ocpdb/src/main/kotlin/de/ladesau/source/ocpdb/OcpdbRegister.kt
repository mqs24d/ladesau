package de.ladesau.source.ocpdb

import de.ladesau.domain.model.SearchArea
import de.ladesau.domain.model.Station
import de.ladesau.domain.port.StationSourceException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.Duration
import java.time.Instant

/**
 * Das Ladesäulenregister, wie OCPDB es führt. Es ändert sich selten, deshalb bleibt es nach dem Laden
 * lange liegen, und nach einem Fehlschlag lassen wir OCPDB erst einmal in Ruhe.
 */
internal class OcpdbRegister(private val api: OcpdbApi, private val clock: Clock) {

    private class Loaded(val requested: SearchArea, val covered: SearchArea, val stations: List<Station>, val at: Instant)

    private class Failed(val problem: StationSourceException, val at: Instant)

    private val loading = Mutex()
    private var last: Loaded? = null
    private var failed: Failed? = null

    suspend fun stationsIn(wanted: SearchArea): List<Station> = loading.withLock {
        last?.takeIf { it.stillFits(wanted) }?.let { return it.stations }
        failed?.takeIf { it.at.age() < PAUSE_AFTER_FAILURE }?.let { throw it.problem }
        try {
            val page = api.wholeArea(Feed.REGISTER, wanted, COMFORTABLE_COUNT, clock)
            val loaded = Loaded(wanted, page.covered, page.locations.mapNotNull { OcpdbTranslator.station(it, isCurrent = true) }, page.askedAt)
            last = loaded
            failed = null
            loaded.stations
        } catch (e: StationSourceException) {
            failed = Failed(e, clock.instant())
            throw e
        }
    }

    /** Der Live-Umkreis schwankt in dichten Gegenden leicht. Dafür lohnt kein neuer Abruf. */
    private fun Loaded.stillFits(wanted: SearchArea): Boolean =
        requested.radius.meters >= wanted.radius.meters * 0.75 &&
            covered.center.distanceTo(wanted.center).meters <= covered.radius.meters / 4 &&
            at.age() < KEEP_FOR

    private fun Instant.age() = Duration.between(this, clock.instant())

    private companion object {
        /** Auf das Register wartet niemand, es darf also mehr sein als bei den Live-Daten. */
        const val COMFORTABLE_COUNT = 400
        val KEEP_FOR: Duration = Duration.ofHours(24)
        val PAUSE_AFTER_FAILURE: Duration = Duration.ofMinutes(5)
    }
}
