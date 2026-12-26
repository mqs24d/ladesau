package de.ladesau.domain.rules

import de.ladesau.domain.model.*
import de.ladesau.domain.point
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class StationPriceTest {
    private val today = LocalDate.parse("2026-12-26")
    private val home = GeoPoint(53.14, 8.21)
    private val nord = Tariff(
        TariffId("nord"), "Nord", TariffProvider("Nord", setOf(OperatorId("DENOR"))), Money.ZERO,
        ownPrice = ChargingPrice(PriceRange.exactly(Money(52)), null), partnerPrice = null, PriceCheck(today, "https://example.org"),
    )

    private fun priceAt(vararg points: String, tariffs: List<Tariff> = listOf(nord)): StationPrice? {
        val station = Station(StationId("1"), Operator("Nord"), Address("Weg 1", "", ""), home, points.map { point(it) })
        val nearby = NearbyStation.of(station, home, ChargingNeed(Power(0), PlugType.entries.toSet()), Instant.now(), isFresh = true)!!
        return StationPrice.of(nearby, tariffs, today)
    }

    @Test fun `ohne Tarif gibt es keinen Preis, auch keinen unbekannten`() {
        assertNull(priceAt("DE*NOR*E1", tariffs = emptyList()))
    }

    @Test fun `gleicher Preis an allen Ladepunkten gilt für die Station`() {
        assertEquals(nord, priceAt("DE*NOR*E1", "DE*NOR*E2")!!.uniform!!.cheapest!!.tariff)
    }

    @Test fun `Ersatzkennung aus dem Register hat keinen bekannten Preis, auch wenn der Betreibername passt`() {
        assertNull(priceAt("BNETZA*1109965*1")!!.uniform!!.cheapest)
    }

    @Test fun `verschiedene Ladepunkte ergeben keinen gemeinsamen Preis`() {
        val price = priceAt("DE*NOR*E1", "BNETZA*1109965*1")!!
        assertNull(price.uniform)
        assertEquals(listOf(52, null), price.points.map { it.cheapest?.price?.perKwh?.highest?.cents })
    }
}
