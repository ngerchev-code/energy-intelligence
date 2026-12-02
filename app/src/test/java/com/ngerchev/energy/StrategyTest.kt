package com.ngerchev.energy

import com.ngerchev.energy.logic.ForumLogic
import com.ngerchev.energy.logic.ForumPhase
import com.ngerchev.energy.logic.LabLogic
import com.ngerchev.energy.logic.Plan90
import com.ngerchev.energy.logic.Profile
import com.ngerchev.energy.logic.StrategyParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Fixtures are produced by pipeline/strategy.py (lab: real ENTSO-E prices 02.12.2025–02.12.2026). */
class StrategyTest {
    private fun res(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()

    @Test fun radarParses() {
        val r = StrategyParser.parseRadar(res("strategy_radar.json"))
        assertEquals(3, r.items.size)
        assertEquals(2, r.itemsBg)
        val chaira = r.items.first { it.title.contains("Chaira") }
        assertEquals(350.0, chaira.moneyM!!, 1e-9)
        assertEquals("EUR", chaira.currency)
        assertNull(chaira.mw)
        val tongwei = r.items.first { it.title.contains("Tongwei") }
        assertEquals(1360.0, tongwei.mw!!, 1e-9)   // GWp converted; yearly GWh not taken as storage
        assertNull(tongwei.mwh)
        assertEquals(1000.0, r.bgByTech["PV"]!!.mw, 1e-9)
    }

    @Test fun forumsParseAndCountDown() {
        val f = StrategyParser.parseForums(res("strategy_forums.json"))
        assertTrue(f.events.size >= 5)
        val ess = f.events.first { it.id == "ess-london-2027" }
        assertEquals(LocalDate.of(2027, 2, 22), ess.start)
        val today = LocalDate.of(2026, 12, 2)
        assertEquals(82L, ForumLogic.daysLeft(ess, today))
        assertEquals(ForumPhase.UPCOMING, ForumLogic.phase(ess, today))
        assertEquals(ForumPhase.NOW, ForumLogic.phase(ess, LocalDate.of(2027, 2, 24)))
        assertEquals(ForumPhase.PAST, ForumLogic.phase(ess, LocalDate.of(2027, 2, 25)))
        val tba = f.events.first { it.status == "unannounced" }
        assertNull(tba.start)
        assertEquals(ForumPhase.TBA, ForumLogic.phase(tba, today))
        assertEquals("ess-london-2027", ForumLogic.next(f.events, today)!!.id)
        // Sorted: upcoming with dates first, then without a date.
        val sorted = ForumLogic.sorted(f.events, today)
        assertTrue(sorted.indexOfFirst { it.start == null } > sorted.indexOfFirst { it.id == "ess-london-2027" })
    }

    @Test fun labParsesRealYear() {
        val l = StrategyParser.parseLab(res("strategy_lab.json"))
        assertEquals(366, l.days)
        assertEquals(13, l.monthly.size)
        assertEquals(81783.0, l.cycle["2h"]!!.eurPerMwYear!!, 1e-6)
        assertEquals(144.87, l.spread["2h"]!!.p50!!, 1e-9)
        assertEquals(162, l.negativeHoursTotal)
        assertEquals("ENTSO-E", l.source)
    }

    @Test fun screeningArithmetic() {
        val l = StrategyParser.parseLab(res("strategy_lab.json"))
        // 10 MW / 2 h at 250 €/kWh: CAPEX 5.0 M€, revenue 10 x 81 783 = 817 830 €, O&M 2% = 100 000 €.
        val s = LabLogic.screen(l, 10.0, 2, 250.0)!!
        assertEquals(5_000_000.0, s.capex, 1e-6)
        assertEquals(817_830.0, s.revenueYear, 1e-6)
        assertEquals(5_000_000.0 / 717_830.0, s.simplePaybackYears!!, 1e-9)
        assertNull(LabLogic.screen(l, 10.0, 3, 250.0))   // no 3 h indicator -> no invented number
        assertNull(LabLogic.screen(l, 0.0, 2, 250.0))
    }

    @Test fun planWeeksAndProgress() {
        assertEquals(0, Plan90.week(LocalDate.of(2026, 12, 2)))
        assertEquals(1, Plan90.week(LocalDate.of(2026, 12, 3)))
        assertEquals(1, Plan90.week(LocalDate.of(2026, 12, 9)))
        assertEquals(2, Plan90.week(LocalDate.of(2026, 12, 10)))
        assertEquals(13, Plan90.week(Plan90.END))
        assertEquals(14, Plan90.week(Plan90.END.plusDays(1)))
        assertEquals(LocalDate.of(2027, 3, 3), Plan90.END)
        assertEquals(0.0, Plan90.progress(emptySet()), 1e-9)
        assertEquals(1.0, Plan90.progress(Plan90.tasks.map { it.id }.toSet()), 1e-9)
        // Every week has at least one task; ids are unique.
        assertEquals(Plan90.tasks.size, Plan90.tasks.map { it.id }.toSet().size)
        (1..Plan90.WEEKS).forEach { w -> assertTrue("week $w", Plan90.tasks.any { it.week == w }) }
        val overdue = Plan90.overdue(setOf("w1a"), LocalDate.of(2026, 12, 12))
        assertTrue(overdue.all { it.week == 1 } && overdue.none { it.id == "w1a" })
    }

    @Test fun milestonesAreOrdered() {
        val next = Plan90.nextMilestones(LocalDate.of(2026, 12, 8))
        assertEquals(LocalDate.of(2026, 12, 16), next.first().date)
    }

    @Test fun profileOnlyFromFilledFields() {
        assertTrue(Profile.completeness(Profile.defaults) < 1.0)
        assertFalse(Profile.missing(Profile.defaults).isEmpty())
        assertEquals("", Profile.aboutDraft(emptyMap()))
        val about = Profile.aboutDraft(mapOf("headline" to "H", "target" to "T"))
        assertTrue(about.startsWith("H") && about.endsWith("Търся: T."))
        val text = Profile.asText(mapOf("skills" to "a\n\nb"))
        assertEquals("КОМПЕТЕНЦИИ\n• a\n• b", text)
        assertNotNull(Profile.fields.firstOrNull { it.key == "education" })
        assertTrue((Profile.defaults["education"] ?: "").isEmpty())   // nothing invented
    }
}
