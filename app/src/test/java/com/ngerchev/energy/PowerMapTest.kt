package com.ngerchev.energy

import com.ngerchev.energy.data.GenUnit
import com.ngerchev.energy.data.Series
import com.ngerchev.energy.data.SeriesSet
import com.ngerchev.energy.data.TimePoint
import com.ngerchev.energy.logic.PowerMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZonedDateTime

class PowerMapTest {
    private val t0 = ZonedDateTime.parse("2026-12-28T19:30Z")
    private val t1 = ZonedDateTime.parse("2026-12-28T19:45Z")
    private fun u(name: String, vararg v: Pair<ZonedDateTime, Double>) = GenUnit(name, name, "x", null, v.map { TimePoint(it.first, it.second) })

    @Test
    fun groupsUnitsIntoPlants() {
        val units = listOf(u("NPP KZL G9", t0 to 1050.0, t1 to 1053.5), u("NPP KZL G10", t1 to 993.6),
            u("TPP_MI2_G6", t1 to 202.6), u("TPP_MI2_G7", t1 to 0.0), u("UNKNOWN_X", t1 to 50.0))
        val p = PowerMap.at(units, t1)
        assertEquals("kzl", p[0].plant.key)
        assertEquals(2047.1, p[0].mw, 1e-6)
        assertEquals(2, p[0].running)
        val mi2 = p.first { it.plant.key == "mi2" }
        assertEquals(1, mi2.running)
        assertEquals(listOf("UNKNOWN_X"), PowerMap.unplaced(units).map { it.name })
        assertEquals(listOf(t0, t1), PowerMap.timeline(units))
        // at t0 only G9 has a value: G10 has none yet (null, not zero)
        val k0 = PowerMap.at(units, t0).first { it.plant.key == "kzl" }
        assertNull(k0.units.first { it.first == "NPP KZL G10" }.second)
    }

    @Test
    fun flowsAtTimeAndRegionParse() {
        val f = SeriesSet(listOf(ZonedDateTime.parse("2026-12-28T19:00Z"), ZonedDateTime.parse("2026-12-28T20:00Z")),
            listOf(Series("RO", "RO", listOf(600.0, -300.0)), Series("GR", "GR", listOf(null, 100.0))))
        assertEquals(mapOf("RO" to 600.0), PowerMap.flowsAt(f, t1))
        assertTrue(PowerMap.flowsAt(f, ZonedDateTime.parse("2026-12-28T18:00Z")).isEmpty())
        val r = PowerMap.parseRegion("BG 22.0,44.0 23.0,44.1 24.0,43.0\nbad\n")
        assertEquals(1, r.size)
        assertEquals("BG", r[0].first)
        assertEquals(3, r[0].second.size)
    }
}
