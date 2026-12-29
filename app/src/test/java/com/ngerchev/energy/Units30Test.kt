package com.ngerchev.energy

import com.ngerchev.energy.logic.Units30Logic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Units30Test {
    private val json = """{"days":["2026-12-27","2026-12-28"],"source":"ENTSO-E","source_url":"u","kind":"actual","unit":"MWh",
      "units":[
       {"id":"a","name":"NPP KZL G9","type":"Nuclear","installed":1000,"days":[["2026-12-27",24000,1000,24,0,2400000],["2026-12-28",0,0,0,0,0]]},
       {"id":"b","name":"NPP KZL G10","type":"Nuclear","installed":1000,"days":[["2026-12-27",24000,1000,24,0,2400000],["2026-12-28",24000,1000,24,1,2000000]]},
       {"id":"c","name":"XYZ G1","type":"Fossil Gas","installed":null,"days":[["2026-12-28",100,50,2,1,null]]}]}"""

    @Test fun groupsIntoPlants() {
        val p = Units30Logic.plants(Units30Logic.parse(json))
        val kzl = p.first()
        assertEquals("kzl", kzl.key)
        assertEquals(72000.0, kzl.mwh, 1e-9)
        assertEquals(75.0, kzl.capacityFactor!!, 1e-9)
        assertEquals(1, kzl.stoppedUnitDays)
        assertEquals(1, kzl.starts)
        assertEquals(6_800_000.0, kzl.rev!!, 1e-6)
        assertEquals(6_800_000.0 / 72000, kzl.capture!!, 1e-9)
        assertEquals(listOf("2026-12-27" to 48000.0, "2026-12-28" to 24000.0), kzl.daily)
        val other = p.last()
        assertNull(other.capacityFactor)
        assertNull(other.rev)
    }
}
