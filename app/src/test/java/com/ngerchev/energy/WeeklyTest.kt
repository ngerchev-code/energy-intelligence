package com.ngerchev.energy

import com.ngerchev.energy.logic.WeeklyLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeeklyTest {
    private val json = """{"source":"ENTSO-E","source_url":"u","kind":"history","unit":"€/MWh","bulletins":[{"week":"2026-W52","start":"2026-12-21","end":"2026-12-27",
      "current":{"price":{"avg":150,"max":250,"max_day":"2026-12-22","min":50,"min_day":"2026-12-25","spread":100,"neg":1,"days":7,"daily":[["2026-12-21",150]]},
        "battery":{"rev1":700,"rev2":1050,"best_day":"2026-12-22","best":120,"days":7},
        "generation":{"total_mwh":700,"days":7,"res_share":50,"mix":[{"key":"nuclear","label":"АЕЦ","mwh":350,"share":50}]},
        "co2":{"last":88,"last_day":"2026-12-22","avg":88,"auctions":1},"gas":{"avg":70,"days":1},"spreads":null},
      "previous":{"price":{"avg":100,"days":7,"neg":0}},"headlines":["a","b"]}]}"""

    @Test fun parses() {
        val w = WeeklyLogic.parse(json)
        val b = w.bulletins.single()
        assertEquals("2026-W52", b.week)
        assertEquals(150.0, b.cur.price!!.avg!!, 1e-9)
        assertEquals(700.0, b.cur.battery!!.rev1, 1e-9)
        assertEquals(50.0, b.cur.gen!!.resShare, 1e-9)
        assertEquals(88.0, b.cur.co2!!.last, 1e-9)
        assertNull(b.cur.css)
        assertNull(b.prev.gen)
        assertEquals(50.0, WeeklyLogic.pct(b.cur.price!!.avg, b.prev.price!!.avg)!!, 1e-9)
        assertEquals(2, b.headlines.size)
    }
}
