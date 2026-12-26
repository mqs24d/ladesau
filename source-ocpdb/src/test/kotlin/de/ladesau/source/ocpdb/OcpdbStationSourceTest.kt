package de.ladesau.source.ocpdb

import de.ladesau.domain.model.*
import de.ladesau.domain.port.StationSnapshot
import de.ladesau.domain.port.StationSourceException
import de.ladesau.domain.port.StationSourceException.Reason
import de.ladesau.domain.rules.RegisterSupplement
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.time.*

class OcpdbStationSourceTest {
    private val area = SearchArea(GeoPoint(53.143456, 8.214567), Distance(5_000.0))
    private var now = Instant.parse("2026-12-26T12:00:00Z")
    private val clock = object : Clock() {
        override fun instant() = now
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId) = this
    }
    private val requests = mutableListOf<HttpUrl>()

    private fun source(answer: (HttpUrl) -> Pair<Int, String>) = OcpdbStationSource(
        OcpdbApi(OkHttpClient.Builder().addInterceptor { chain ->
            // Der Stand der Quellen wird nebenher abgefragt und hat eigene Tests: OcpdbDeliveriesTest.
            val url = chain.request().url
            val aboutSources = url.pathSegments.last() == "sources"
            if (!aboutSources) requests += url
            val (code, body) = if (aboutSources) 200 to freshSources() else answer(url)
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()),
        clock,
    )

    private fun freshSources() = listOf("ewe", "enbw", "e_clearing_net", "ecomovement")
        .joinToString(prefix = """{"items": [""", postfix = "]}") { """{"uid": "datex2_$it", "realtime_data_updated_at": "$now"}""" }

    /** Echte, gekürzte Antwort vom 26.12.2026. */
    private val recorded = javaClass.getResource("/locations.json")!!.readText()

    @Test fun `übersetzt eine echte Antwort`() = runTest {
        val stations = source { 200 to recorded }.stationsIn(area).stations
        val points = stations.flatMap { it.chargePoints }

        assertTrue(stations.map { it.operator.name }.containsAll(listOf("EWE Go", "EnBW")))
        val charging = points.first { it.status.state == PointState.Occupied(OccupiedReason.CHARGING) }
        assertNotNull(charging.status.since)
        assertTrue(points.any { it.connectors.any { c -> c.plug == PlugType.CCS && c.maxPower >= Power.kilowatts(50) } })
        assertTrue("Punkte ohne Stecker bleiben erhalten", points.any { it.connectors.isEmpty() })
        assertTrue("Punkte ohne Zeitstempel bleiben erhalten", points.any { it.status.since == null })
    }

    @Test fun `abgebaute Ladepunkte verschwinden`() = runTest {
        val removed = Regex("\"evse_id\": \"([^\"]+)\",\\s+\"status\": \"REMOVED\"").findAll(recorded).map { EvseId.of(it.groupValues[1]) }.toList()
        assertTrue(removed.isNotEmpty())
        val ids = source { 200 to recorded }.stationsIn(area).stations.flatMap { it.chargePoints }.map { it.id }
        assertTrue(ids.none { it in removed })
    }

    @Test fun `sendet nur den gerundeten Standort und bleibt unter dem Abruflimit`() = runTest {
        source { 200 to recorded }.stationsIn(area)
        val url = requests.single()
        assertEquals("53.143", url.queryParameter("lat"))
        assertEquals("8.215", url.queryParameter("lon"))
        assertTrue(url.queryParameter("limit")!!.toInt() < 500)
    }

    @Test fun `verkleinert den Umkreis bei abgeschnittener Antwort`() = runTest {
        val snapshot = source { url ->
            200 to if (url.queryParameter("radius") == "5000") total(900) else recorded
        }.stationsIn(area)
        assertEquals(2_500.0, snapshot.coveredArea.radius.meters, 0.0)
        assertEquals(2, requests.size)
    }

    @Test fun `zählt bei großem Umkreis erst und wählt ihn dann passend`() = runTest {
        val snapshot = source { url ->
            200 to if (url.queryParameter("limit") == "1") total(1_000) else recorded
        }.stationsIn(area.copy(radius = Distance(20_000.0)))
        assertEquals(10_000.0, snapshot.coveredArea.radius.meters, 0.0)
        assertEquals(listOf("1", "490"), requests.map { it.queryParameter("limit") })
    }

    @Test fun `holt danach nur Änderungen und trägt sie nach`() = runTest {
        val enbw = EvseId.of("DE*EBW*E906748*1")
        val source = source { url ->
            200 to if (url.queryParameter("modified_since") == null) recorded else changedEnbw()
        }
        fun state(snapshot: StationSnapshot) = snapshot.stations.flatMap { it.chargePoints }.single { it.id == enbw }.status.state
        val before = source.stationsIn(area)
        assertEquals(PointState.Occupied(OccupiedReason.CHARGING), state(before))

        now = now.plusSeconds(60)
        val after = source.stationsIn(area)
        assertEquals("2026-12-26T11:57:00Z", requests.last().queryParameter("modified_since"))
        assertEquals(PointState.Free, state(after))
        assertEquals(before.stations.size, after.stations.size)
        assertEquals(now, after.takenAt)
    }

    @Test fun `lädt neu nach Ortswechsel, anderem Umkreis und spätestens nach 15 Minuten`() = runTest {
        val source = source { 200 to recorded }
        fun lastWasFull() = requests.last().queryParameter("modified_since") == null
        source.stationsIn(area)
        source.stationsIn(area); assertFalse(lastWasFull())
        source.stationsIn(area.copy(center = GeoPoint(53.17, 8.21))); assertTrue(lastWasFull())
        source.stationsIn(area); assertTrue(lastWasFull())
        source.stationsIn(area.copy(radius = Distance(4_000.0))); assertTrue(lastWasFull())
        now = now.plusSeconds(15 * 60)
        source.stationsIn(area.copy(radius = Distance(4_000.0))); assertTrue(lastWasFull())
    }

    private val city = SearchArea(GeoPoint(49.009, 8.404), Distance(5_000.0))
    private fun karlsruhe(part: String) = javaClass.getResource("/karlsruhe-$part.json")!!.readText()
    private fun isRegister(url: HttpUrl) = url.queryParameter("source_uid") == "bnetza_api"

    @Test fun `Register ergänzt Pfalzwerke, aber keine Säule doppelt`() = runTest {
        val source = source { url -> 200 to karlsruhe(if (isRegister(url)) "register" else "live") }
        val live = source.stationsIn(city)
        val registered = source.registeredIn(city)
        assertTrue(registered.flatMap { it.chargePoints }.all { it.status == StatusReport(PointState.NotReported, null) })

        val added = RegisterSupplement.missing(registered, live)
        assertEquals(setOf("Pfalzwerke AG"), added.map { it.operator.name }.toSet())
        assertEquals(registered.count { it.operator.name == "Pfalzwerke AG" }, added.size)
        assertTrue("Die Stichprobe enthält auch Dubletten", registered.size > added.size)
    }

    @Test fun `Register wird einmal geladen und lange behalten, Änderungen nur live`() = runTest {
        val source = source { url -> 200 to karlsruhe(if (isRegister(url)) "register" else "live") }
        repeat(3) {
            source.stationsIn(city)
            source.registeredIn(city.copy(radius = Distance(5_000.0 + it * 100)))
            now = now.plusSeconds(60)
        }
        assertEquals(1, requests.count(::isRegister))
        assertTrue(requests.filter { it.queryParameter("modified_since") != null }.let { it.size == 2 && it.none(::isRegister) })
        assertTrue(requests.filterNot(::isRegister).all { it.queryParameter("exclude_source_uid") == "bnetza_api" })

        source.registeredIn(city.copy(center = GeoPoint(49.03, 8.404)))
        assertEquals("Nach Ortswechsel neu", 2, requests.count(::isRegister))
        now = now.plus(Duration.ofHours(24))
        source.registeredIn(city.copy(center = GeoPoint(49.03, 8.404)))
        assertEquals("Nach einem Tag neu", 3, requests.count(::isRegister))
    }

    @Test fun `Registerausfall stört die Live-Daten nicht und wird erst nach einer Pause wiederholt`() = runTest {
        var broken = true
        val source = source { url -> if (isRegister(url) && broken) 503 to "" else 200 to karlsruhe(if (isRegister(url)) "register" else "live") }
        suspend fun registerFails() = try { source.registeredIn(city); false } catch (_: StationSourceException) { true }
        assertTrue(registerFails())
        assertTrue(source.stationsIn(city).stations.isNotEmpty())
        broken = false
        assertTrue(registerFails())
        assertEquals(1, requests.count(::isRegister))
        now = now.plus(Duration.ofMinutes(5))
        assertFalse(registerFails())
    }

    @Test fun `Kennung verrät den Betreiber, Ersatzkennungen aus dem Register nicht`() = runTest {
        val source = source { url -> 200 to if (url.queryParameter("lat") == "53.143") recorded else karlsruhe(if (isRegister(url)) "register" else "live") }
        val live = source.stationsIn(area).stations + source.stationsIn(city).stations
        fun idsOf(operator: String) = live.filter { it.operator.name == operator }.flatMap { it.chargePoints }.map { it.id.operatorId?.value }.toSet()
        assertEquals(setOf("DEEWE"), idsOf("EWE Go"))
        assertEquals(setOf("DEEBW"), idsOf("EnBW"))
        assertTrue(live.flatMap { it.chargePoints }.all { it.id.operatorId != null })

        val (replaced, genuine) = source.registeredIn(city).flatMap { it.chargePoints }.map { it.id }.partition { it.normalized.startsWith("BNETZA") }
        assertTrue(replaced.isNotEmpty() && replaced.all { it.operatorId == null })
        assertTrue(genuine.isNotEmpty() && genuine.all { it.operatorId != null })
    }

    private fun total(count: Int) = recorded.replace(Regex("\"total_count\": \\d+"), "\"total_count\": $count")

    private fun changedEnbw(): String {
        val items = Json.parseToJsonElement(recorded).jsonObject.getValue("items").jsonArray
        val enbw = items.single { it.jsonObject.getValue("source").jsonPrimitive.content == "datex2_enbw" }
        return """{"items": [${enbw.toString().replace("CHARGING", "AVAILABLE")}], "total_count": 1}"""
    }

    @Test fun `meldet Fehler in unserer Sprache`() = runTest {
        assertEquals(Reason.RATE_LIMITED, reasonOf { 429 to "" })
        assertEquals(Reason.UNREACHABLE, reasonOf { 503 to "" })
        assertEquals(Reason.UNREACHABLE, reasonOf { throw IOException("offline") })
        assertEquals(Reason.UNUSABLE_ANSWER, reasonOf { 200 to "<html>" })
    }

    private suspend fun reasonOf(answer: (HttpUrl) -> Pair<Int, String>): Reason = try {
        source(answer).stationsIn(area)
        error("Kein Fehler gemeldet")
    } catch (e: StationSourceException) {
        e.reason
    }
}
