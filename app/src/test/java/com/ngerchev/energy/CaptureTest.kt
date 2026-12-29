package com.ngerchev.energy

import com.ngerchev.energy.logic.CaptureLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CaptureTest {
    private val json = """{"source":"ENTSO-E","source_url":"u","kind":"history","unit":"€/MWh","months":[
      {"month":"2026-06","base":80,"neg_hours":20,"solar":{"mwh":1000,"capture":40,"ratio":50,"neg_share":12},"wind":{"mwh":100,"capture":76,"ratio":95,"neg_share":1}},
      {"month":"2026-12","base":160,"neg_hours":0,"evening":220,"price_by_hour":[100,null],"solar":{"mwh":250,"capture":150,"ratio":93.8,"neg_share":0,"mw_by_hour":[0,5]}}]}"""

    @Test fun parsesAndWeights() {
        val c = CaptureLogic.parse(json)
        assertEquals(2, c.months.size)
        assertNull(c.months[1].wind)
        assertEquals(220.0, c.months[1].evening!!, 1e-9)
        assertNull(c.months[1].priceByHour[1])
        assertEquals(5.0, c.months[1].solar!!.mwByHour[1], 1e-9)
        val (cap, base) = c.yearly { it.solar }!!
        assertEquals((40.0 * 1000 + 150 * 250) / 1250, cap, 1e-9)
        assertEquals((80.0 * 1000 + 160 * 250) / 1250, base, 1e-9)
    }
}
