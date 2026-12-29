package com.ngerchev.energy

import com.ngerchev.energy.logic.InfraLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InfraTest {
    private val json = """{"retrieved_at":"2026-12-29T10:00:00Z","source":"OpenStreetMap (Overpass API)","source_url":"https://www.openstreetmap.org","kind":"registry",
      "plants":[{"id":"w1","k":"solar","t":0,"n":"ФЕЦ Х","op":null,"mw":60.4,"heat":null,"start":"2021","meth":"photovoltaic","man":null,"model":null,"wd":null,"eic":null,"la":42.1,"lo":25.1},
                {"id":"n2","k":"wind","t":1,"n":null,"op":null,"mw":3.0,"heat":null,"start":null,"meth":null,"man":"Vestas","model":"V90","wd":null,"eic":null,"la":43.5,"lo":28.5},
                {"id":"n3","k":"wind","t":1,"n":null,"op":null,"mw":null,"la":43.51,"lo":28.51}],
      "pipelines":[{"s":"gas","n":null,"op":"Булгартрансгаз ЕАД","d":null,"c":[[25.0,42.0],[25.2,42.1]]}],
      "facilities":[{"k":"storage","n":"ПГХ „Чирен“ (с. Чирен)","op":"Булгартрансгаз ЕАД","la":43.33,"lo":23.58,"key":"chiren"}]}"""

    @Test
    fun parseAndSummary() {
        val i = InfraLogic.parse(json)
        assertEquals(3, i.plants.size)
        assertEquals("https://www.openstreetmap.org/way/1", i.plants[0].osmUrl)
        assertNull(i.plants[2].mw)
        assertEquals(2, i.pipelines[0].coords.size)
        assertEquals("chiren", i.facilities[0].key)
        val s = InfraLogic.summary(i.plants)
        assertEquals(Triple(0, 2, 3.0), s["wind"])
        assertEquals(Triple(1, 0, 60.4), s["solar"])
        assertTrue(InfraLogic.FACTS.keys.containsAll(listOf("chiren", "neftochim", "balkan_stream", "igb", "alexandroupolis")))
    }
}
