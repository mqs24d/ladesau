package de.ladesau.source.ocpdb

import de.ladesau.domain.model.*
import de.ladesau.domain.port.StationSnapshot
import de.ladesau.domain.rules.NearbyOverview
import kotlinx.coroutines.test.runTest
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.time.*
import java.util.Collections
import java.util.concurrent.CountDownLatch

/** Quellen, die nicht mehr liefern. EnBW und Inergia sind nachgebaut wie am 26.12.2026 beobachtet. */
class OcpdbDeliveriesTest {
    private val here = GeoPoint(53.143, 8.215)
    private val area = SearchArea(here, Distance(5_000.0))
    private var now = Instant.parse("2026-12-26T17:00:00Z")
    private val clock = object : Clock() {
        override fun instant() = now
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId) = this
    }

    /** Letzte Lieferung je Quelle, wie OCPDB sie nennt. */
    private val delivered = mutableMapOf<String, Instant>()
    private val sizes = mapOf("datex2_enbw" to 2_484, "datex2_ewe" to 1_149, "datex2_tesla" to 335, "datex2_midorion" to 9, "datex2_inergia" to 3)
    private var locations = listOf<String>()
    private var changes = listOf<String>()
    private var sourcesAnswer: () -> Pair<Int, String> = {
        200 to delivered.entries.joinToString(prefix = """{"items": [""", postfix = "]}") { (uid, at) ->
            """{"uid": "$uid", "realtime_status": "ACTIVE", "realtime_data_updated_at": "$at"}"""
        }
    }
    private val requests: MutableList<HttpUrl> = Collections.synchronizedList(mutableListOf())
    private val sourceQuestions get() = requests.count(::asksSources)
    private val sizeQuestions get() = requests.mapNotNull { it.queryParameter("source_uid") }

    private fun asksSources(url: HttpUrl) = url.pathSegments.last() == "sources"

    private val source = OcpdbStationSource(
        OcpdbApi(OkHttpClient.Builder().addInterceptor { chain ->
            val url = chain.request().url
            requests += url
            val size = url.queryParameter("source_uid")?.let(sizes::getValue)
            val (code, body) = when {
                asksSources(url) -> sourcesAnswer()
                size != null -> 200 to """{"items": [], "total_count": $size}"""
                else -> 200 to (if (url.queryParameter("modified_since") == null) locations else changes)
                    .let { """{"items": $it, "total_count": ${it.size}}""" }
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()),
        clock,
    )

    private fun minutesAgo(minutes: Long): Instant = now - Duration.ofMinutes(minutes)
    private fun pass(minutes: Long) { now += Duration.ofMinutes(minutes) }

    private fun evse(id: String, since: Instant?, status: String = "AVAILABLE") =
        """{"uid": "$id", "evse_id": "$id", "status": "$status", "status_last_updated": ${since?.let { "\"$it\"" }},
            "connectors": [{"standard": "IEC_62196_T2_COMBO", "max_electric_power": 150000}]}"""

    private fun location(uid: String, vararg evses: String, operator: String = "Stadtwerk", north: Double = 0.0) =
        """{"id": "$uid$north", "source": "$uid", "operator": {"name": "$operator"}, "evses": ${evses.toList()},
            "coordinates": {"lat": ${here.latitude + north}, "lon": ${here.longitude}}}"""

    private suspend fun look() = source.stationsIn(area)
    private fun StationSnapshot.status(evse: String) =
        stations.flatMap { it.chargePoints }.single { it.id == EvseId.of(evse) }.status
    private fun StationSnapshot.overview() = NearbyOverview.of(this, here, ChargingNeed.DEFAULT, now)

    private val unknown = StatusReport(PointState.NotReported, null)

    @Test fun `stehengebliebene Quelle gilt als nicht gemeldet, kommt nach hinten und wird nie empfohlen`() = runTest {
        delivered += mapOf("datex2_enbw" to minutesAgo(300), "datex2_ewe" to now)
        locations = listOf(
            location("datex2_enbw", evse("DEEBWE1", minutesAgo(301)), evse("DEEBWE2", minutesAgo(301), "CHARGING")),
            location("datex2_ewe", evse("DEEWEE1", minutesAgo(100), "CHARGING"), north = 0.01),
        )
        val snapshot = look()
        assertEquals(unknown, snapshot.status("DEEBWE1"))
        assertEquals("Auch keine Belegung", unknown, snapshot.status("DEEBWE2"))

        val overview = snapshot.overview()
        assertEquals(listOf("EWE Go", "EnBW"), overview.stations.map { it.station.operator.name })
        assertFalse(overview.stations.last().availability.isKnown)
        assertNull(overview.recommendation)
    }

    @Test fun `aus einer stehengebliebenen Quelle kommt keine Ladesau`() = runTest {
        delivered += mapOf("datex2_enbw" to minutesAgo(300), "datex2_ewe" to now)
        locations = listOf(
            location("datex2_enbw", evse("DEEBWE1", minutesAgo(400), "CHARGING")),
            location("datex2_ewe", evse("DEEWEE1", minutesAgo(400), "CHARGING"), north = 0.01),
        )
        val overstays = look().overview().stations.associate { it.station.operator.name to it.longestOverstay }
        assertEquals(mapOf("EWE Go" to Duration.ofMinutes(400), "EnBW" to null), overstays)
    }

    @Test fun `gleiche Daten werden empfohlen, solange die Quelle liefert`() = runTest {
        delivered["datex2_enbw"] = minutesAgo(10)
        locations = listOf(location("datex2_enbw", evse("DEEBWE1", minutesAgo(301))))
        assertEquals("EnBW", look().overview().recommendation?.station?.station?.operator?.name)
    }

    @Test fun `bleibt die Quelle im Betrieb stehen und kommt wieder, folgt der Status ohne neues Laden`() = runTest {
        delivered["datex2_enbw"] = now
        locations = listOf(location("datex2_enbw", evse("DEEBWE1", minutesAgo(60))))
        assertEquals(PointState.Free, look().status("DEEBWE1").state)
        repeat(4) { pass(5); look() }
        assertEquals(unknown, look().status("DEEBWE1"))

        pass(5)
        delivered["datex2_enbw"] = now
        assertEquals(StatusReport(PointState.Free, minutesAgo(85)), look().status("DEEBWE1"))
    }

    @Test fun `kleine Quelle darf länger schweigen, aber nicht ewig`() = runTest {
        delivered += mapOf("datex2_inergia" to minutesAgo(5 * 60), "datex2_midorion" to minutesAgo(25 * 60))
        locations = listOf(
            location("datex2_inergia", evse("DE960E1", minutesAgo(24 * 60))),
            location("datex2_midorion", evse("DEMIDE1", minutesAgo(26 * 60)), north = 0.01),
        )
        val snapshot = look()
        assertEquals(PointState.Free, snapshot.status("DE960E1").state)
        assertEquals(unknown, snapshot.status("DEMIDE1"))
        assertEquals("Über 24 Stunden ist die Größe egal", listOf("datex2_inergia"), sizeQuestions)

        pass(20 * 60)
        assertEquals(unknown, look().status("DE960E1"))
    }

    @Test fun `Station mit zwei Quellen wird je Ladepunkt bewertet`() = runTest {
        delivered += mapOf("datex2_tesla" to minutesAgo(300), "datex2_wirelane" to now)
        // Gleicher Betreiber am selben Ort, also eine Station. E9 melden beide Quellen.
        locations = listOf(
            location("datex2_tesla", evse("DEXYZE1", minutesAgo(301)), evse("DEXYZE9", minutesAgo(301))),
            location("datex2_wirelane", evse("DEXYZE2", minutesAgo(400)), evse("DEXYZE9", minutesAgo(500), "CHARGING")),
        )

        val points = look().overview().stations.single().station.chargePoints.associate { it.id.normalized to it.status.state }
        assertEquals(
            mapOf(
                "DEXYZE1" to PointState.NotReported,
                "DEXYZE2" to PointState.Free,
                "DEXYZE9" to PointState.Occupied(OccupiedReason.CHARGING),
            ),
            points,
        )
    }

    @Test fun `ohne Quellenstand zählt, was die Daten selbst belegen`() = runTest {
        for (failure in listOf<() -> Pair<Int, String>>({ 503 to "" }, { 429 to "" }, { 200 to "<html>" }, { throw IOException("offline") })) {
            pass(60)
            sourcesAnswer = failure
            locations = listOf(
                location("datex2_ewe", evse("DEEWEE1", minutesAgo(300)), evse("DEEWEE2", minutesAgo(2), "CHARGING")),
                location("datex2_enbw", evse("DEEBWE1", minutesAgo(300)), evse("DEEBWE2", now + Duration.ofHours(1)), north = 0.01),
            )
            val snapshot = look()
            assertEquals("Eine Änderung vor 2 Minuten belegt die ganze Quelle", PointState.Free, snapshot.status("DEEWEE1").state)
            assertEquals("Zeitpunkte in der Zukunft belegen nichts", unknown, snapshot.status("DEEBWE1"))
        }
    }

    @Test fun `kurzer Ausfall der Quellenabfrage ändert nichts, ein langer schon`() = runTest {
        delivered["datex2_ewe"] = now
        locations = listOf(location("datex2_ewe", evse("DEEWEE1", minutesAgo(300))))
        look()
        val answer = sourcesAnswer
        sourcesAnswer = { 503 to "" }
        pass(14)
        assertEquals(PointState.Free, look().status("DEEWEE1").state)
        pass(1)
        assertEquals(unknown, look().status("DEEWEE1"))

        sourcesAnswer = answer
        delivered["datex2_ewe"] = now
        pass(1)
        assertEquals(PointState.Free, look().status("DEEWEE1").state)
    }

    @Test fun `fragt sparsam nach`() = runTest {
        delivered += mapOf("datex2_enbw" to minutesAgo(300), "datex2_ewe" to now)
        locations = listOf(location("datex2_ewe", evse("DEEWEE1", now)))
        repeat(11) { look(); pass(1) }
        assertEquals("Alle 5 Minuten", 3, sourceQuestions)
        assertEquals("Größe nur einmal und nur bei Schweigen", listOf("datex2_enbw"), sizeQuestions)
    }

    @Test fun `Änderungsabfragen halten den Quellenstand nicht künstlich frisch`() = runTest {
        delivered += mapOf("datex2_enbw" to now, "datex2_ewe" to now)
        locations = listOf(
            location("datex2_enbw", evse("DEEBWE1", minutesAgo(60))),
            location("datex2_ewe", evse("DEEWEE1", minutesAgo(60)), north = 0.01),
        )
        look()
        repeat(4) {
            pass(5)
            delivered["datex2_ewe"] = now
            changes = listOf(location("datex2_ewe", evse("DEEWEE1", now, "CHARGING"), north = 0.01))
            look()
        }
        val snapshot = look()
        assertEquals(unknown, snapshot.status("DEEBWE1"))
        assertEquals(PointState.Occupied(OccupiedReason.CHARGING), snapshot.status("DEEWEE1").state)
    }

    @Test fun `abweichende Uhr des Handys kippt nichts`() = runTest {
        locations = listOf(location("datex2_ewe", evse("DEEWEE1", minutesAgo(300))))
        for (deviation in listOf(-3L, 3L)) {
            pass(30)
            delivered["datex2_ewe"] = minutesAgo(deviation)
            assertEquals(PointState.Free, look().status("DEEWEE1").state)
        }
    }

    @Test(timeout = 10_000) fun `hängende Quellenabfrage hält die Liste nicht auf`() {
        val released = CountDownLatch(1)
        val answer = sourcesAnswer
        sourcesAnswer = { released.await(); answer() }
        delivered["datex2_ewe"] = now
        locations = listOf(location("datex2_ewe", evse("DEEWEE1", minutesAgo(300))))
        try {
            runTest {
                val started = System.nanoTime()
                assertEquals(unknown, look().status("DEEWEE1"))
                assertTrue(Duration.ofNanos(System.nanoTime() - started) < Duration.ofSeconds(4))

                sourcesAnswer = answer
                assertEquals("Der nächste Aufruf fragt sofort wieder", PointState.Free, look().status("DEEWEE1").state)
            }
        } finally {
            released.countDown()
        }
    }
}
