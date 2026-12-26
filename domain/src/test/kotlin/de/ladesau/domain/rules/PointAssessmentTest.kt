package de.ladesau.domain.rules

import de.ladesau.domain.*
import de.ladesau.domain.model.*
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration

class PointAssessmentTest {
    private val reserved = PointState.Occupied(OccupiedReason.RESERVED)
    private val blocked = PointState.Occupied(OccupiedReason.BLOCKED)

    private fun assess(elapsed: Duration?, kilowatts: Int = 150, state: PointState = CHARGING, isFresh: Boolean = true) =
        point("A", state, elapsed?.let { NOW - it }, kilowatts).assess(NOW, isFresh)

    private fun normal(elapsed: Duration?, reason: OccupiedReason = OccupiedReason.CHARGING) =
        PointAssessment.Occupied.Normal(reason, elapsed)

    /** Knapp davor noch nicht, genau an der Grenze schon. */
    private fun assertOverstayFrom(minutes: Long, kilowatts: Int) {
        val limit = Duration.ofMinutes(minutes)
        val before = limit - Duration.ofSeconds(1)
        assertEquals("$kilowatts kW", normal(before), assess(before, kilowatts))
        assertEquals("$kilowatts kW", PointAssessment.Occupied.Overstay(limit), assess(limit, kilowatts))
    }

    @Test fun `ab 150 kW ist es nach 60 Minuten eine Ladesau`() {
        assertOverstayFrom(60, kilowatts = 150)
        assertOverstayFrom(60, kilowatts = 300)
    }

    @Test fun `von 50 bis 149 kW ist es nach 90 Minuten eine Ladesau`() {
        assertOverstayFrom(90, kilowatts = 50)
        assertOverstayFrom(90, kilowatts = 149)
    }

    @Test fun `unter 50 kW oder bei unbekannter Leistung ist es nie eine Ladesau und nie unklar`() {
        for (elapsed in listOf(Duration.ofHours(9), Duration.ofDays(3))) {
            assertEquals(normal(elapsed), assess(elapsed, kilowatts = 49))
            val withoutPower = ChargePoint(EvseId.of("A"), emptyList(), StatusReport(CHARGING, NOW - elapsed))
            assertEquals(normal(elapsed), withoutPower.assess(NOW, isFresh = true))
        }
    }

    @Test fun `maßgeblich ist der stärkste Stecker des Ladepunkts`() {
        val connectors = listOf(Connector(PlugType.TYPE_2, Power.kilowatts(43)), Connector(PlugType.CCS, Power.kilowatts(150)))
        val point = ChargePoint(EvseId.of("A"), connectors, StatusReport(CHARGING, minutesAgo(60)))
        assertEquals(PointAssessment.Occupied.Overstay(Duration.ofMinutes(60)), point.assess(NOW, isFresh = true))
    }

    @Test fun `bis 24 Stunden Ladesau, danach unklar`() {
        val day = Duration.ofHours(24)
        for (kilowatts in listOf(50, 150)) {
            assertEquals(PointAssessment.Occupied.Overstay(day), assess(day, kilowatts))
            val after = day + Duration.ofSeconds(1)
            assertEquals(PointAssessment.Unclear(after), assess(after, kilowatts))
        }
    }

    @Test fun `ohne gemeldeten Beginn keine Ladesau`() {
        assertEquals(normal(null), assess(elapsed = null))
    }

    @Test fun `blockiert kann eine Ladesau sein, reserviert nicht`() {
        val elapsed = Duration.ofHours(2)
        assertEquals(PointAssessment.Occupied.Overstay(elapsed), assess(elapsed, state = blocked))
        assertEquals(normal(elapsed, OccupiedReason.RESERVED), assess(elapsed, state = reserved))
        assertEquals("Auch eine Reservierung kann hängen", PointAssessment.Unclear(Duration.ofHours(25)), assess(Duration.ofHours(25), state = reserved))
    }

    @Test fun `ohne aktuelle Meldung keine Ladesau`() {
        val elapsed = Duration.ofHours(2)
        assertEquals(normal(elapsed), assess(elapsed, isFresh = false))
        assertEquals(PointAssessment.Unclear(null), assess(elapsed, state = PointState.NotReported))
    }

    @Test fun `andere Zustände werden durch Zeit nie zur Ladesau`() {
        val elapsed = Duration.ofHours(2)
        assertEquals(PointAssessment.Free, assess(elapsed, state = PointState.Free))
        assertEquals(PointAssessment.OutOfService, assess(elapsed, state = PointState.OutOfService))
    }

    @Test fun `vorgehende Uhr der Quelle ergibt null Minuten`() {
        assertEquals(normal(Duration.ZERO), assess(Duration.ofSeconds(-30)))
    }
}
