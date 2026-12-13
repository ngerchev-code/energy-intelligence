package com.ngerchev.energy

import com.ngerchev.energy.data.GenPlant
import com.ngerchev.energy.data.GenUnit
import com.ngerchev.energy.data.Series
import com.ngerchev.energy.data.SeriesSet
import com.ngerchev.energy.data.TimePoint
import com.ngerchev.energy.logic.Balances
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class BalanceTest {
    private val z = ZoneId.of("Europe/Sofia")
    private val t1 = ZonedDateTime.of(2026, 12, 13, 3, 0, 0, 0, z)
    private val t2 = t1.plusHours(1)
    private val t3 = t1.plusHours(2)

    @Test
    fun usesTheSameHourForAllThree() {
        // Generation reaches t2, load reaches t2, flows reach t3: the balance is taken at t2.
        val gen = SeriesSet(listOf(t1, t2), listOf(Series("n", "Nuclear", listOf(2000.0, 2000.0)),
            Series("l", "Lignite", listOf(2500.0, 2600.0))))
        val load = listOf(TimePoint(t1, 4000.0), TimePoint(t2, 4100.0))
        val flows = SeriesSet(listOf(t1, t2, t3), listOf(Series("ro", "RO", listOf(-100.0, -300.0, 50.0)),
            Series("gr", "GR", listOf(-200.0, -250.0, 0.0)), Series("tr", "TR", listOf(10.0, 100.0, 0.0))))
        val b = Balances.latest(gen, load, flows)!!
        assertEquals(t2, b.time)
        assertEquals(4600.0, b.production, 1e-9)
        assertEquals(500.0, b.surplus, 1e-9)
        assertEquals(550.0, b.export, 1e-9)
        assertEquals(100.0, b.import, 1e-9)
        assertEquals(4100.0, b.domestic, 1e-9)
        assertEquals(50.0, b.residual, 1e-9)
    }

    @Test
    fun noLoadNoBalance() {
        val gen = SeriesSet(listOf(t1), listOf(Series("n", "Nuclear", listOf(2000.0))))
        assertNull(Balances.latest(gen, emptyList(), null))
    }

    @Test
    fun unitFreeCapacityOnlyWhenInstalledIsKnown() {
        val u = GenUnit("a", "A", "Nuclear", 1040.0, listOf(TimePoint(t1, 1000.0), TimePoint(t2, 990.0)))
        val v = GenUnit("b", "B", "Fossil Brown coal/Lignite", null, listOf(TimePoint(t1, 150.0)))
        val now = Balances.unitsAt(listOf(v, u), t2)
        assertEquals("A", now[0].unit.name)
        assertEquals(50.0, now[0].free!!, 1e-9)
        assertNull(now[1].free)
        assertEquals(150.0, now[1].mw, 1e-9)
    }

    @Test
    fun plantFreeCapacityFromInstalled() {
        val a = GenUnit("a", "NPP G9", "Nuclear", null, listOf(TimePoint(t1, 1000.0)))
        val b = GenUnit("b", "NPP G10", "Nuclear", null, listOf(TimePoint(t1, 990.0)))
        val p = GenPlant("p", "АЕЦ", "Nuclear", 2080.0, listOf("a", "b"), listOf(TimePoint(t1, 1990.0)))
        val now = Balances.plantsAt(listOf(p), listOf(a, b), t1)
        assertEquals(90.0, now[0].free!!, 1e-9)
        assertEquals(listOf("NPP G9", "NPP G10"), now[0].units.map { it.unit.name })
    }
}
