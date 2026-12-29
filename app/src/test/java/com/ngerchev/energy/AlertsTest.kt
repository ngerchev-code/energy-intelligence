package com.ngerchev.energy

import com.ngerchev.energy.logic.AlertRules
import com.ngerchev.energy.logic.AlertSettings
import com.ngerchev.energy.logic.ArbDay
import com.ngerchev.energy.logic.Arbitrage
import com.ngerchev.energy.logic.Carbon
import com.ngerchev.energy.logic.GasDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertsTest {
    private fun arb(t: ArbDay) = Arbitrage("", 1.0, 2.0, 0.88, emptyList(), t, null, null)
    private fun carbon(vararg p: Double) = Carbon(p.mapIndexed { i, v -> "2026-12-1$i" to v }, null, null, emptyList(), null, 0.5, 0.202, 1.1)

    @Test fun tomorrowRules() {
        val t = ArbDay("2026-12-30", 320.0, 400.0, 110.0, -5.0, 310.0, 315.0, 6, "11:00–13:00", "18:00–20:00")
        val a = AlertRules.evaluate(AlertSettings(), arb(t), null, null)
        assertEquals(listOf("neg:2026-12-30", "peak:2026-12-30", "bat:2026-12-30"), a.map { it.key })
        val calm = ArbDay("2026-12-30", 100.0, 120.0, 90.0, 40.0, 150.0, 110.0, 0, null, null)
        assertTrue(AlertRules.evaluate(AlertSettings(), arb(calm), null, null).isEmpty())
        assertTrue(AlertRules.evaluate(AlertSettings(negative = false, peak = false, battery = false), arb(t), null, null).isEmpty())
    }

    @Test fun co2AndGas() {
        assertEquals("co2:2026-12-11", AlertRules.evaluate(AlertSettings(), null, carbon(80.0, 85.0), null).single().key)
        assertTrue(AlertRules.evaluate(AlertSettings(), null, carbon(80.0, 81.0), null).isEmpty())
        val g = listOf(GasDay("2026-12-28", 1.0, 1, 60.0, 60.0, 2.0), GasDay("2026-12-29", 1.0, 1, 66.0, 66.0, 10.0))
        assertEquals("gas:2026-12-29", AlertRules.evaluate(AlertSettings(), null, null, g).single().key)
    }

    @Test fun dedup() {
        val t = ArbDay("2026-12-30", 320.0, 400.0, 110.0, -5.0, 310.0, 315.0, 6, null, null)
        val a = AlertRules.evaluate(AlertSettings(), arb(t), null, null)
        assertEquals(2, AlertRules.fresh(a, setOf("neg:2026-12-30")).size)
    }
}
