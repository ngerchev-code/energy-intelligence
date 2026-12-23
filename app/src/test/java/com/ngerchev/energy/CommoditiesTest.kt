package com.ngerchev.energy

import com.ngerchev.energy.logic.CommodityLogic
import com.ngerchev.energy.logic.ShipLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class CommoditiesTest {

    private val json = """
    {"generated_at":"2026-12-23T12:54:00Z","errors":{},"sections":{
      "eia":{"refreshed_at":"2026-12-23T12:54:00Z","series":{"brent":{"name":"Петрол Brent (Европа)","group":"oil","unit":"USD/bbl",
        "source":"EIA","source_url":"https://www.eia.gov","kind":"history","resolution":"P1D","retrieved_at":"2026-12-23T12:54:00Z",
        "points":[["2026-12-08",90.0],["2026-12-09",88.0],["2026-12-10",90.83],["2026-12-11",84.37],["2026-12-14",84.28],["2026-12-15",83.33]]}}},
      "worldbank":{"refreshed_at":"x","updated":"December 02, 2026","source":"World Bank","source_url":"u","kind":"history","unit":"",
        "series":{"coal_au":{"name":"Въглища","group":"coal","unit":"USD/t","points":[["2026-10",152.3],["2026-11",146.4]]}}},
      "oil_bulletin":{"source":"EC","source_url":"u","kind":"measured","unit":"EUR/l","as_of":"2026-12-14",
        "countries":{"BG":"България","EU":"ЕС"},"products":{"diesel":"Дизел"},
        "data":{"BG":{"diesel":{"with_tax":[["2026-12-07",1.7576],["2026-12-14",1.7255]],"wo_tax":[["2026-12-14",1.1076]]}}}},
      "bgh":{"source":"Balkan Gas Hub EAD","source_url":"u","kind":"measured","unit":"EUR/MWh","segments":{"DA":{"label":"Ден напред","days":[
        {"day":"2026-12-22","volume_mwh":61662,"trades":290,"vwap":66.25,"index":65.96201,"change_pct":-5.09},
        {"day":"2026-12-23","volume_mwh":58012,"trades":191,"vwap":62.91,"index":62.9009,"change_pct":-5.04},
        {"day":"2026-12-26","volume_mwh":42419,"trades":151,"vwap":60.03,"index":null,"change_pct":0.0}]}}},
      "gas_flows":{"source":"ENTSOG","source_url":"u","kind":"measured","unit":"GWh/ден","points":[
        {"name":"Странджа 2","direction":"entry","points":[["2026-12-21",510.0],["2026-12-22",517.46]]}]}
    }}"""

    @Test
    fun parsesEverySectionWithSource() {
        val c = CommodityLogic.parse(json)
        val brent = c.series("brent")!!
        assertEquals("2026-12-15" to 83.33, brent.last)
        assertEquals("EIA", c.eiaSrc["brent"]!!.source)
        assertEquals(146.4, c.series("coal_au")!!.last!!.second, 1e-9)
        assertEquals("December 02, 2026", c.wbUpdated)
        assertEquals(1.7255, c.fuels["BG"]!!["diesel"]!!.withTax.last().second, 1e-9)
        assertEquals(3, c.bgh["DA"]!!.size)
        assertNull(c.bgh["DA"]!!.last().index) // reference price not set yet: stays null
        assertEquals("2026-12-22", CommodityLogic.lastDay(c.flows))
    }

    @Test
    fun changesAndIndex() {
        val c = CommodityLogic.parse(json)
        val ch = CommodityLogic.change(c.series("brent")!!.points, 5)!!
        assertEquals((83.33 - 90.0) / 90.0 * 100, ch, 1e-9)
        assertNull(CommodityLogic.change(c.series("brent")!!.points, 6))
        val (last, prev) = CommodityLogic.lastIndex(c.bgh["DA"]!!)!!
        assertEquals("2026-12-23", last.day) // the newest day WITH a reference price
        assertEquals("2026-12-22", prev!!.day)
        val tax = CommodityLogic.taxShare(c.fuels["BG"]!!["diesel"]!!)!!
        assertEquals((1.7255 - 1.1076) / 1.7255 * 100, tax.second, 1e-9)
        assertEquals(34.12, CommodityLogic.mmbtuToMwh(10.0), 0.01)
        assertEquals(8L, CommodityLogic.ageDays("2026-12-15", LocalDate.of(2026, 12, 23)))
    }

    @Test
    fun shipsNoKeyAndTracks() {
        val none = ShipLogic.parse("""{"status":"no_key","message":"Очаква ключ","generated_at":"x","ships":[],"source":"aisstream.io","source_url":"https://aisstream.io","kind":"measured","unit":"позиция"}""")
        assertEquals("no_key", none.status)
        assertTrue(none.ships.isEmpty())
        val s = ShipLogic.parse("""{"status":"ok","generated_at":"x","registry":[{},{}],"ships":[
          {"mmsi":"241","name":"MARAN GAS","kind":"lng","destination":"REVITHOUSSA","imo":9001,"draught_m":11.2,"length_m":290,
           "track":[["2026-12-23T10:00:00Z",40.8,25.9,12.1,30],["2026-12-23T10:10:00Z",40.82,25.93,null,null]]}]}""")
        assertEquals(1, s.ships.size)
        assertEquals(2, s.registry)
        assertEquals("LNG газовоз", s.ships[0].kindLabel)
        assertNull(s.ships[0].last.sog)
        assertEquals(2.0, ShipLogic.ageHours("2026-12-23T10:00:00Z", Instant.parse("2026-12-23T12:00:00Z"))!!, 1e-9)
    }

    @Test
    fun projectionKeepsNorthUpAndInsideBox() {
        val p = ShipLogic.Projection(30.0, 47.5, 18.5, 42.5, 1000f, 800f)
        assertTrue(p.y(47.0) < p.y(31.0))
        assertTrue(p.x(19.0) < p.x(42.0))
        for (lat in listOf(30.0, 47.5)) for (lon in listOf(18.5, 42.5)) {
            assertTrue(p.x(lon) in -0.5f..1000.5f); assertTrue(p.y(lat) in -0.5f..800.5f)
        }
        val coast = ShipLogic.parseCoast("27.0,42.0 28.0,42.5 27.5,43.0\nbad\n")
        assertEquals(1, coast.size)
        assertEquals(27.0 to 42.0, coast[0][0])
    }
}
