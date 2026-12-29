package com.ngerchev.energy

import com.ngerchev.energy.data.GenUnit
import com.ngerchev.energy.data.TimePoint
import com.ngerchev.energy.logic.AlertRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class StopsTest {
    private val t0 = ZonedDateTime.of(2026, 12, 29, 10, 0, 0, 0, ZoneId.of("UTC"))
    private fun unit(type: String, name: String, vararg mw: Double) =
        GenUnit("id-$name", name, type, 190.0, mw.mapIndexed { i, v -> TimePoint(t0.plusMinutes(15L * i), v) })

    @Test fun detectsStop() {
        val a = AlertRules.stops(listOf(unit("Fossil Brown coal/Lignite", "TPP_BOBOV_DOL_G3", 180.0, 170.0, 40.0, 0.0, 0.0)))
        assertEquals(1, a.size)
        assertEquals("stop:id-TPP_BOBOV_DOL_G3:2026-12-29T12", a[0].key)  // stop at 10:30 UTC = 12:30 Sofia
        assertTrue(a[0].title.contains("Бл. 3"))
    }

    @Test fun ignoresRunningHydroAndNeverHigh() {
        assertTrue(AlertRules.stops(listOf(unit("Fossil Brown coal/Lignite", "TPP_MI2_G1", 0.0, 150.0, 160.0))).isEmpty())
        assertTrue(AlertRules.stops(listOf(unit("Hydro Pumped Storage", "PSHPP_CHAIRA_GP1", 200.0, 0.0))).isEmpty())
        assertTrue(AlertRules.stops(listOf(unit("Fossil Gas", "TPP VARNA G4", 20.0, 0.0))).isEmpty())
    }
}
