package de.ladesau.domain.rules

import de.ladesau.domain.model.*
import de.ladesau.domain.point
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/** Erfundene Anbieter und Preise, damit die Tests nicht an echten Preisänderungen hängen. */
class PriceComparisonTest {
    private val today = LocalDate.parse("2026-12-26")
    private val north = TariffProvider("Nord", setOf(OperatorId("DENOR")))
    private val south = TariffProvider("Süd", setOf(OperatorId("DESUD")))

    private fun price(lowest: Int, highest: Int = lowest) = ChargingPrice(PriceRange(Money(lowest), Money(highest)), timeFee = null)

    private fun tariff(id: String, provider: TariffProvider, own: ChargingPrice?, partner: ChargingPrice?, monthlyFee: Int = 0) =
        Tariff(TariffId(id), id, provider, Money(monthlyFee), own, partner, PriceCheck(today, "https://example.org"))

    private val nord = tariff("nord", north, own = price(52), partner = price(62))
    private val sued = tariff("sued", south, own = price(44), partner = price(54, 89), monthlyFee = 599)

    private val northPoint = point("DE*NOR*E1")
    private val southPoint = point("DE*SUD*E1")
    private val otherPoint = point("DE*XYZ*E1")

    private fun compare(point: ChargePoint, vararg tariffs: Tariff, on: LocalDate = today) =
        PriceComparison.of(point, tariffs.toList(), on)

    @Test fun `eigene Säule hat den festen Preis ohne Vorbehalt`() {
        assertEquals(TariffPrice(nord, price(52), onlyIfPartner = false, maybeOutdated = false), compare(northPoint, nord).cheapest)
    }

    @Test fun `fremde Säule hat den Partnerpreis nur unter Vorbehalt`() {
        assertEquals(TariffPrice(nord, price(62), onlyIfPartner = true, maybeOutdated = false), compare(otherPoint, nord).cheapest)
    }

    @Test fun `von mehreren Tarifen gewinnt der günstigste, die Grundgebühr zählt nicht mit`() {
        assertEquals(nord, compare(northPoint, sued, nord).cheapest?.tariff)
        assertEquals(sued, compare(southPoint, sued, nord).cheapest?.tariff)
        assertEquals(emptyList<TariffPrice>(), compare(southPoint, sued, nord).maybeCheaper)
    }

    @Test fun `bei einer Spanne zählt die Obergrenze, der mögliche günstigere Preis bleibt sichtbar`() {
        val comparison = compare(otherPoint, sued, nord)
        assertEquals(nord, comparison.cheapest?.tariff)
        assertEquals(listOf(sued), comparison.maybeCheaper.map { it.tariff })
    }

    @Test fun `sicherer Preis geht vor günstigerem Partnerpreis`() {
        val cheapPartner = tariff("billig", south, own = null, partner = price(40))
        val comparison = compare(northPoint, cheapPartner, nord)
        assertEquals(nord, comparison.cheapest?.tariff)
        assertEquals(listOf(cheapPartner), comparison.maybeCheaper.map { it.tariff })
    }

    @Test fun `ohne Tarif, ohne Preis oder ohne erkennbaren Betreiber ist der Preis unbekannt`() {
        assertNull(compare(northPoint).cheapest)
        assertNull(compare(otherPoint, nord.copy(partnerPrice = null)).cheapest)
        assertNull(compare(northPoint, nord.copy(ownPrice = null)).cheapest)
        assertEquals(PriceComparison(null, emptyList()), compare(point("BNETZA*1109965*1"), nord, sued))
    }

    @Test fun `alter Preis bleibt stehen, gilt aber als evtl veraltet`() {
        val later = compare(northPoint, nord, on = today.plusDays(61)).cheapest!!
        assertTrue(later.maybeOutdated)
        assertEquals(price(52), later.price)
    }
}
