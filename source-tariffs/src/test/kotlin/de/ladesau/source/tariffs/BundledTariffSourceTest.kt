package de.ladesau.source.tariffs

import de.ladesau.domain.model.*
import de.ladesau.domain.port.TariffSourceException
import de.ladesau.domain.rules.PriceComparison
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.time.Duration

class BundledTariffSourceTest {
    private fun point(id: String) = ChargePoint(EvseId.of(id), emptyList(), StatusReport(PointState.NotReported, null))

    private suspend fun tariff(id: String) = BundledTariffSource().tariffs().single { it.id == TariffId(id) }

    @Test fun `EWE Go wie auf der Anbieterseite`() = runTest {
        val ewe = tariff("ewe-go")
        assertEquals(TariffProvider("EWE Go", setOf(OperatorId("DEEWE"))), ewe.provider)
        assertEquals(Money.ZERO, ewe.monthlyFee)
        assertEquals(ChargingPrice(PriceRange.exactly(Money(52)), timeFee = null), ewe.ownPrice)
        val fee = TimeFee(Duration.ofHours(4), perMinute = Money(10), atMost = Money(2_400))
        assertEquals(ChargingPrice(PriceRange.exactly(Money(62)), fee), ewe.partnerPrice)
    }

    @Test fun `EnBW wie auf der Anbieterseite`() = runTest {
        val fee = TimeFee(Duration.ofHours(4), perMinute = Money(10), atMost = Money(1_200))
        for ((id, cents, monthly) in listOf(Triple("enbw-s", 54, 0), Triple("enbw-m", 44, 599), Triple("enbw-l", 37, 1_199))) {
            val enbw = tariff(id)
            assertEquals(Money(monthly), enbw.monthlyFee)
            assertEquals(ChargingPrice(PriceRange.exactly(Money(cents)), fee), enbw.ownPrice)
            assertEquals(ChargingPrice(PriceRange(Money(54), Money(89)), fee), enbw.partnerPrice)
        }
    }

    @Test fun `jeder Tarif nennt eine Quelle beim Anbieter`() = runTest {
        assertTrue(BundledTariffSource().tariffs().all { it.check.sourceUrl.startsWith("https://") })
    }

    @Test fun `Liste und Preisregel passen zusammen`() = runTest {
        val tariffs = BundledTariffSource().tariffs()
        fun cheapestAt(id: String) = PriceComparison.of(point(id), tariffs, tariffs.first().check.on).cheapest
        assertEquals("ewe-go", cheapestAt("DE*EWE*E1")?.tariff?.id?.value)
        assertEquals("enbw-l", cheapestAt("DE*EBW*E1")?.tariff?.id?.value)
        assertTrue(cheapestAt("DE*XYZ*E1")!!.onlyIfPartner)
        assertNull(cheapestAt("BNETZA*1109965*1"))
    }

    private fun list(price: String = "null", date: String = "2026-12-26", copies: Int = 1) = """{"providers": [{"name": "A", "operatorIds": [],
        "tariffs": [${List(copies) { """{"id": "a", "name": "A", "monthlyFeeCents": 0, "ownStations": null, "partnerStations": $price,
        "checkedOn": "$date", "sourceUrl": "https://example.org"}""" }.joinToString()}]}]}"""

    @Test fun `unbekannter Preis und neue Felder sind erlaubt`() {
        assertNull(TariffListReader.read(list()).single().partnerPrice)
        assertEquals(1, TariffListReader.read(list().replaceFirst("{", """{"neu": 1, """)).size)
    }

    @Test fun `fehlerhafte Liste wird ganz abgelehnt`() {
        val broken = listOf(
            "<html>",
            list(date = "26.12.2026"),
            list(copies = 2),
            list(price = """{"minCentsPerKwh": 89, "maxCentsPerKwh": 54, "timeFee": null}"""),
            // Zeitgebühr vergessen
            list(price = """{"minCentsPerKwh": 54, "maxCentsPerKwh": 89}"""),
        )
        for (text in broken) assertThrows(text, TariffSourceException::class.java) { TariffListReader.read(text) }
    }
}
