package com.ngerchev.energy

import com.ngerchev.energy.logic.PowerStats
import org.junit.Assert.assertEquals
import org.junit.Test

class MapTextTest {
    @Test
    fun unitLabelsForZoomedMap() {
        assertEquals("Бл. 5", PowerStats.unitLabel("NPP KZL G9")); assertEquals("ХА 1", PowerStats.unitLabel("HPP_SESTRIMO_G1"))
        assertEquals("TPP VARNA", PowerStats.unitLabel("TPP VARNA"))
    }
}
