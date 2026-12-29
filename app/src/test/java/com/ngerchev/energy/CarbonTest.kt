package com.ngerchev.energy

import com.ngerchev.energy.logic.CarbonLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CarbonTest {
    private val json = """{"eua":{"points":[["2026-12-11",81.04,1544500],["2026-12-14",80.86,2845500]],
      "last_auction":{"day":"2026-12-14","name":"Auction 4. Period CAP3 EU"},"source":"EEX","source_url":"u","kind":"measured","unit":"EUR/tCO2"},
      "spreads":{"params":{"eta_gas":0.5,"ef_gas_t_per_mwh_th":0.202,"ef_lignite_t_per_mwh_e":1.1},
      "days":[{"day":"2026-12-15","power":150,"eua":80.86,"gas":40,"css":37.33,"co2_gas":32.67,"co2_lig":88.95,"lig_margin":61.05},
              {"day":"2026-12-16","power":120,"eua":80.86,"gas":null,"css":null,"co2_gas":32.67,"co2_lig":88.95,"lig_margin":31.05}],
      "source":"calc","source_url":"u","kind":"scenario","unit":"EUR/MWh"}}"""

    @Test fun parses() {
        val c = CarbonLogic.parse(json)
        assertEquals(80.86, c.lastEua!!.second, 1e-9)
        assertEquals(2, c.days.size)
        assertNull(c.days[1].css)
        assertEquals(37.33, c.days[0].css!!, 1e-9)
        assertEquals("Auction 4. Period CAP3 EU", c.lastAuction)
        assertEquals(1.1, c.efLig, 1e-9)
    }

    @Test fun changeAndAvg() {
        val c = CarbonLogic.parse(json)
        assertEquals((80.86 - 81.04) / 81.04 * 100, CarbonLogic.change(c.eua, 1)!!, 1e-9)
        assertNull(CarbonLogic.change(c.eua, 5))
        assertEquals(37.33, CarbonLogic.avg(c.days, 7) { it.css }!!, 1e-9)
    }
}
