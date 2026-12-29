package com.ngerchev.energy

import com.ngerchev.energy.logic.ArbLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArbitrageTest {
    private val json = """{"generated_at":"2026-12-29T08:00Z","kind":"scenario","source":"ENTSO-E","source_url":"u",
      "params":{"power_mw":1.0,"energy_mwh":2.0,"round_trip_eff":0.88},
      "tomorrow":{"day":"2026-12-30","rev1":150.0,"rev2":210.0,"avg":120,"min":60,"max":220,"spread":160,"neg":0,"charge":"02:00–04:00","discharge":"18:00–20:00"},
      "summary":{"month":500.0,"month_days":2,"year":500.0,"year_days":2,"last30":500.0,"last30_2c":700.0,"last365":500.0,"last365_2c":700.0,"last365_days":2,"per_mw_year":91250.0,"best":"2026-12-28","worst":"2026-11-30"},
      "days":[{"day":"2026-11-30","rev1":100.0,"rev2":150.0,"avg":90,"min":40,"max":200,"spread":160,"neg":4,"charge":null,"discharge":null},
              {"day":"2026-12-28","rev1":400.0,"rev2":550.0,"avg":140,"min":30,"max":280,"spread":250,"neg":0,"charge":"02:00–04:00","discharge":"18:00–20:00"},
              {"day":"2026-12-30","rev1":150.0,"rev2":210.0,"avg":120,"min":60,"max":220,"spread":160,"neg":0,"charge":"x","discharge":"y"}]}"""

    @Test
    fun parsesAndSeparatesTomorrow() {
        val a = ArbLogic.parse(json)
        assertEquals(2.0, a.energyMwh, 1e-9)
        assertEquals(listOf("2026-11-30", "2026-12-28"), a.history.map { it.day })
        assertEquals(150.0, a.tomorrow!!.rev1, 1e-9)
        assertNull(a.days.first().charge)
        assertEquals(4, a.days.first().negQuarters)
        assertEquals(91250.0, a.summary!!.perMwYear!!, 1e-9)
    }

    @Test
    fun monthsAndBenchmark() {
        val a = ArbLogic.parse(json)
        val m = ArbLogic.months(a.history)
        assertEquals("2026-12", m.first().first)
        assertEquals(400.0, m.first().second.first, 1e-9)
        assertEquals(550.0, m.first().second.second, 1e-9)
        assertEquals(1, m.first().third)
        assertEquals(200.0, ArbLogic.perMwhDay(400.0, 2.0), 1e-9)
    }
}
