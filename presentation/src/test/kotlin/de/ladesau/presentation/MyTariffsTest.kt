package de.ladesau.presentation

import de.ladesau.domain.model.*
import de.ladesau.domain.port.*
import de.ladesau.domain.rules.NearbyStation
import de.ladesau.domain.rules.StationPrice
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

/** Auswahl, Speichern und die Preistexte. Anbieter und Preise sind erfunden. */
class MyTariffsTest {
    private val checked = LocalDate.parse("2026-12-26")
    private val fee = TimeFee(Duration.ofHours(4), Money(10), Money(1_200))

    private fun price(lowest: Int, highest: Int = lowest, timeFee: TimeFee? = null) = ChargingPrice(PriceRange(Money(lowest), Money(highest)), timeFee)
    private fun tariff(name: String, operator: String, own: ChargingPrice?, partner: ChargingPrice?, monthlyFee: Int = 0) = Tariff(
        TariffId(name), name, TariffProvider(name, setOf(OperatorId(operator))), Money(monthlyFee), own, partner, PriceCheck(checked, "https://example.org"),
    )
    private val nord = tariff("Nord", "DENOR", price(52), price(62, timeFee = fee))
    private val sued = tariff("Süd", "DESUD", price(44, timeFee = fee), price(54, 89, timeFee = fee), monthlyFee = 599)

    private var saved = emptySet<TariffId>()
    private var isBroken = false
    private val source = object : TariffSource {
        override suspend fun tariffs() = if (isBroken) throw TariffSourceException(IllegalStateException()) else listOf(nord, sued)
    }
    private val store = object : TariffChoiceStore {
        override suspend fun load() = saved
        override fun save(chosen: Set<TariffId>) { saved = chosen }
    }
    private fun start() = MyTariffs(source, store)

    private fun station(vararg evseIds: String): NearbyStation {
        val home = GeoPoint(53.14, 8.21)
        val points = evseIds.map { ChargePoint(EvseId.of(it), listOf(Connector(PlugType.CCS, Power.kilowatts(150))), StatusReport(PointState.Free, null)) }
        val station = Station(StationId("1"), Operator("Nord"), Address("Weg 1", "", ""), home, points)
        return NearbyStation.of(station, home, ChargingNeed.DEFAULT, Instant.now(), isFresh = true)!!
    }
    private fun at(vararg evseIds: String, tariffs: List<Tariff> = listOf(nord, sued), on: LocalDate = checked) =
        StationPrice.of(station(*evseIds), tariffs, on)!!

    @Test fun `vorausgewählt ist nichts, und ohne Auswahl gibt es keinen Preis`() = runTest {
        val tariffs = start().apply { load() }
        assertEquals(emptyList<Tariff>(), tariffs.state.value.mine)
        assertNull(tariffs.state.value.priceAt(station("DE*NOR*E1")))
        assertEquals("Keine gewählt", Wording.chosenTariffs(tariffs.state.value))
        assertEquals("Tarife wählen, um Preise zu sehen", Wording.wayToTariffs(tariffs.state.value))
    }

    @Test fun `mehrere Tarife sind wählbar, gelten sofort und nach einem Neustart weiter`() = runTest {
        start().apply { load(); choose(nord.id, true); choose(sued.id, true) }
        val restarted = start().apply { load() }
        assertEquals(listOf(nord, sued), restarted.state.value.mine)
        assertEquals("Nord, Süd", Wording.chosenTariffs(restarted.state.value))
        assertNull("der Hinweis hat sich erledigt", Wording.wayToTariffs(restarted.state.value))
        restarted.choose(nord.id, false)
        assertEquals(listOf(sued), restarted.state.value.mine)
        assertEquals(setOf(sued.id), saved)
    }

    @Test fun `unbrauchbare Tarifliste wirft nicht und lässt die gespeicherte Auswahl in Ruhe`() = runTest {
        saved = setOf(nord.id)
        isBroken = true
        val tariffs = start().apply { load(); choose(sued.id, true) }
        assertTrue(tariffs.state.value.isListBroken)
        assertNull(tariffs.state.value.priceAt(station("DE*NOR*E1")))
        assertEquals(setOf(nord.id), saved)
        assertEquals("Preise sind gerade nicht verfügbar", Wording.wayToTariffs(tariffs.state.value))
    }

    @Test fun `ein Tarif, den es nicht mehr gibt, zählt nicht als Auswahl`() = runTest {
        saved = setOf(TariffId("eingestellt"))
        assertNull(start().apply { load() }.state.value.priceAt(station("DE*NOR*E1")))
    }

    @Test fun `eigene Säule zeigt den festen Preis, fremde den Vorbehalt`() {
        assertEquals("0,52 €/kWh · Nord", Wording.price(at("DE*NOR*E1")))
        assertEquals("0,62 €/kWh, falls Partner · Nord", Wording.price(at("DE*XYZ*E1")))
        assertEquals("0,52 € Nord", Wording.priceShort(at("DE*NOR*E1")))
        assertEquals("evtl. 0,62 € Nord, falls Partner", Wording.priceShort(at("DE*XYZ*E1")))
    }

    @Test fun `eine Spanne bleibt überall als solche erkennbar`() {
        val range = at("DE*XYZ*E1", tariffs = listOf(sued))
        assertEquals("0,54 bis 0,89 €/kWh, falls Partner · Süd", Wording.price(range))
        assertEquals("evtl. bis 0,89 € Süd, falls Partner", Wording.priceShort(range))
    }

    @Test fun `unbekannt und uneinheitlich werden benannt, nicht geraten`() {
        listOf(Wording::priceShort, { it: StationPrice -> Wording.price(it) }).forEach { text ->
            assertEquals("Preis unbekannt", text(at("BNETZA*1109965*1")))
            assertEquals("Preis je nach Ladepunkt", text(at("DE*NOR*E1", "BNETZA*1109965*1")))
        }
    }

    @Test fun `nach 60 Tagen gilt der Preis als evtl veraltet`() {
        assertEquals("0,52 €/kWh · Nord", Wording.price(at("DE*NOR*E1", on = checked.plusDays(60))))
        val old = at("DE*NOR*E1", on = checked.plusDays(61))
        assertEquals("0,52 €/kWh · Nord · Preis evtl. veraltet", Wording.price(old))
        assertEquals("evtl. 0,52 € Nord, Preis evtl. veraltet", Wording.priceShort(old))
        assertEquals("Preise geprüft am 26.12.2026, evtl. veraltet", Wording.checkedOn(nord, checked.plusDays(61)))
    }

    @Test fun `Details nennen Zeitgebühr und was günstiger sein könnte`() {
        assertEquals(emptyList<String>(), Wording.priceNotes(at("DE*NOR*E1", tariffs = listOf(nord)).uniform!!))
        assertEquals(
            listOf("Zeitgebühr ab 4 Std.: 0,10 €/min, höchstens 12,00 €", "Evtl. günstiger: Süd 0,54 bis 0,89 €/kWh, falls Partner"),
            Wording.priceNotes(at("DE*XYZ*E1").uniform!!),
        )
        assertEquals("Zeitgebühr ab 30 min: 0,10 €/min", Wording.timeFee(TimeFee(Duration.ofMinutes(30), Money(10), null)))
    }

    @Test fun `die Auswahl zeigt Grundgebühr, Preise und Prüfdatum`() {
        assertEquals("Keine Grundgebühr", Wording.monthlyFee(nord))
        assertEquals("Grundgebühr 5,99 € im Monat", Wording.monthlyFee(sued))
        assertEquals(listOf("Säulen von Süd: 0,44 €/kWh", "Fremde Säulen: 0,54 bis 0,89 €/kWh, falls Partner"), Wording.tariffPrices(sued))
        assertEquals(listOf("Säulen von Nord: Preis unbekannt", "Fremde Säulen: Preis unbekannt"), Wording.tariffPrices(nord.copy(ownPrice = null, partnerPrice = null)))
        assertEquals("Preise geprüft am 26.12.2026", Wording.checkedOn(nord, checked))
    }
}
