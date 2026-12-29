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

class PowerStatsTest {
    private val t0 = ZonedDateTime.parse("2026-12-28T19:00Z")
    private val t1 = ZonedDateTime.parse("2026-12-28T19:15Z")
    private val t2 = ZonedDateTime.parse("2026-12-28T19:30Z")
    private fun u(name: String, inst: Double?, vararg v: Double) =
        GenUnit(name, name, "x", inst, v.mapIndexed { i, x -> TimePoint(listOf(t0, t1, t2)[i], x) })

    @Test
    fun eventsEnergyReferenceLabels() {
        val a = u("TPP_MI2_G7", null, 0.0, 150.0, 160.0)
        val b = u("TPP_MI2_G8", 210.0, 200.0, 0.0, 0.0)
        val ev = com.ngerchev.energy.logic.PowerStats.events(listOf(a, b))
        assertEquals(2, ev.size)
        assertTrue(ev.any { it.unit == "TPP_MI2_G7" && it.start && it.time == t1 })
        assertTrue(ev.any { it.unit == "TPP_MI2_G8" && !it.start && it.mw == 200.0 })
        assertEquals((0.0 + 150.0) * 0.25, com.ngerchev.energy.logic.PowerStats.energyMwh(a), 1e-9)
        assertEquals(160.0 to false, com.ngerchev.energy.logic.PowerStats.reference(a))
        assertEquals(210.0 to true, com.ngerchev.energy.logic.PowerStats.reference(b))
        assertEquals("Бл. 6", com.ngerchev.energy.logic.PowerStats.unitLabel("TPP_MI2_G6"))
        assertEquals("Бл. 10", com.ngerchev.energy.logic.PowerStats.unitLabel("NPP KZL G10"))
        assertEquals("ХА 2", com.ngerchev.energy.logic.PowerStats.unitLabel("PSHPP_CHAIRA_GP2"))
        val st = com.ngerchev.energy.logic.PowerStats.stack(listOf(a, b), listOf(t0, t1, t2))
        assertEquals(listOf(200.0, 150.0, 160.0), st.single().second)
    }
}

class PlantFactsTest {
    @Test
    fun marketValueAndFacts() {
        val t0 = ZonedDateTime.parse("2026-12-28T10:00Z")
        val prod = listOf(t0 to 100.0, t0.plusMinutes(15) to 200.0, t0.plusMinutes(30) to 0.0)
        val prices = listOf(t0 to 50.0, t0.plusMinutes(15) to 100.0)
        val (eur, mwh) = com.ngerchev.energy.logic.PlantFacts.marketValue(prod, prices)!!
        assertEquals(100 * 0.25 * 50 + 200 * 0.25 * 100, eur, 1e-9)
        assertEquals(75.0, mwh, 1e-9)
        assertTrue(com.ngerchev.energy.logic.PowerMap.PLANTS.all { com.ngerchev.energy.logic.PlantFacts.INFO.containsKey(it.key) })
    }
}
