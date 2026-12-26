package de.ladesau.domain.model

import org.junit.Assert.*
import org.junit.Test
import java.time.Duration
import java.time.LocalDate

class PriceTest {
    private val fee = TimeFee(after = Duration.ofHours(4), perMinute = Money(10), atMost = Money(2_400))

    @Test fun `Zeitgebühr beginnt erst nach der freien Zeit`() {
        assertEquals(Money.ZERO, fee.amountFor(Duration.ZERO))
        assertEquals(Money.ZERO, fee.amountFor(Duration.ofHours(4)))
        assertEquals("Angefangene Minuten zählen voll", Money(10), fee.amountFor(Duration.ofHours(4).plusSeconds(1)))
        assertEquals(Money(10), fee.amountFor(Duration.ofMinutes(241)))
        assertEquals(Money(600), fee.amountFor(Duration.ofHours(5)))
    }

    @Test fun `Zeitgebühr steigt nur bis zum Höchstbetrag`() {
        assertEquals(Money(2_390), fee.amountFor(Duration.ofMinutes(240 + 239)))
        assertEquals(Money(2_400), fee.amountFor(Duration.ofHours(8)))
        assertEquals(Money(2_400), fee.amountFor(Duration.ofDays(3)))
        assertEquals(Money(72 * 60 * 10), fee.copy(atMost = null).amountFor(Duration.ofHours(4 + 72)))
    }

    @Test fun `Preis gilt nach 60 Tagen als evtl veraltet`() {
        val check = PriceCheck(LocalDate.parse("2026-12-26"), "https://example.org")
        assertFalse(check.isOutdated(check.on.plusDays(60)))
        assertTrue(check.isOutdated(check.on.plusDays(61)))
        assertFalse("Uhr des Handys geht nach", check.isOutdated(check.on.minusDays(1)))
    }

    @Test fun `verkehrte Spannen und negative Beträge gibt es nicht`() {
        assertThrows(IllegalArgumentException::class.java) { PriceRange(Money(89), Money(54)) }
        assertThrows(IllegalArgumentException::class.java) { Money(-1) }
    }

    @Test fun `Betreiberkürzel steht in der EVSE-Kennung`() {
        assertEquals(OperatorId("DEEWE"), EvseId.of("DE*EWE*E000210S01*01").operatorId)
        assertEquals("Auch ohne Sternchen und mit Ziffern", OperatorId("DE359"), EvseId.of("de359e002603").operatorId)
    }

    @Test fun `Ersatzkennungen verraten keinen Betreiber`() {
        for (raw in listOf("BNETZA*1109965*1", "ocpdb263023481", "7050235", "E")) assertNull(raw, EvseId.of(raw).operatorId)
    }
}
