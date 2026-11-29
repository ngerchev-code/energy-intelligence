package com.ngerchev.energy.logic

import java.time.ZonedDateTime
import java.util.Locale
import kotlin.math.roundToLong

/** The PV+BESS result as a shareable report (PDF/CSV): inputs, results, uncertainty, checks and cash flows. */
object PvBessReport {
    private fun e(v: Double) = String.format(Locale("bg"), "%,d €", v.roundToLong()).replace(',', ' ')
    private fun p1(v: Double) = String.format(Locale("bg"), "%.1f %%", v * 100)
    private fun n0(v: Double) = String.format(Locale("bg"), "%,d", v.roundToLong()).replace(',', ' ')

    fun build(
        inp: PvBessInput, siteName: String, siteYear: Int, kwhPerKwp: Double, priceSource: String,
        priceFrom: String, priceTo: String, dataAsOf: ZonedDateTime,
        sim: YearSim, inv: Investment, base: YearSim, baseInv: Investment,
        scenarios: List<Scenario>, sens: List<Sensitivity>, years: List<Triple<Int, YearSim, Investment>>,
        risk: Risk?, be: BreakEven?, ex: Explanation,
    ): Report {
        val lines = listOf(
            "Обект" to "PV ${inp.pvMwp} MWp + BESS ${inp.bessMw} MW / ${inp.bessMwh} MWh, присъединяване ${inp.gridMw} MW",
            "Място и слънце" to "$siteName, PVGIS-SARAH3 $siteYear, ${n0(kwhPerKwp)} kWh/kWp",
            "Цени" to "$priceSource, $priceFrom – $priceTo (исторически, не прогноза)",
            "NPV (базов)" to e(inv.npv),
            "IRR проект / собствен капитал" to "${inv.irr?.let(::p1) ?: "—"} / ${inv.equityIrr?.let(::p1) ?: "—"}",
            "Откупуване / дисконтирано" to "${inv.simplePayback?.let { String.format(Locale("bg"), "%.1f", it) } ?: "няма"} / " +
                "${inv.discountedPayback?.let { String.format(Locale("bg"), "%.1f", it) } ?: "няма"} год.",
            "CAPEX / дълг" to "${e(inv.capex)} / ${e(inv.debt)}",
            "Приход година 1" to e(sim.revenue),
        ) + (risk?.let {
            listOf("NPV P90 / P50 / P10" to "${e(it.p90)} / ${e(it.p50)} / ${e(it.p10)}",
                "Вероятност NPV < 0" to p1(it.probNegative))
        } ?: emptyList())

        val sections = mutableListOf<Pair<String, List<String>>>()
        sections += "Допускания (редактируеми)" to listOf(
            "SoC ${p1(inp.socMin)}–${p1(inp.socMax)}, η заряд ${p1(inp.etaCharge)}, η разряд ${p1(inp.etaDischarge)}, " +
                "до ${inp.cyclesPerDay} цикъла/ден, мин. печалба ${inp.minSpread} €/MWh",
            "Зареждане от мрежата: ${if (inp.gridCharging) "да" else "не"}; спиране на PV при цена < 0: ${if (inp.curtailNegative) "да" else "не"}",
            "Деградация PV ${p1(inp.pvDegradation)}/год., BESS ${p1(inp.bessDegradation)}/год.",
            "CAPEX PV ${inp.capexPvPerKwp} €/kWp, BESS ${inp.capexBessPerKwh} €/kWh, присъединяване ${e(inp.capexGrid)}",
            "OPEX PV ${inp.opexPvPerKwpYear} €/kWp/год., BESS ${inp.opexBessPerKwYear} €/kW/год.",
            "Срок ${inp.lifeYears} год., дисконт ${p1(inp.discountRate)}, дълг ${p1(inp.debtShare)} при ${p1(inp.interestRate)} за ${inp.loanYears} год.; без данъци",
        )
        sections += "Година 1 · енергия и приходи" to listOf(
            "PV ${n0(sim.pvMwh)} MWh: директно ${n0(sim.pvSoldMwh)}, към BESS ${n0(sim.pvToBessMwh)}, ограничено ${n0(sim.curtailedMwh)}",
            "Зареждане от мрежата ${n0(sim.gridChargeMwh)} MWh, разреждане ${n0(sim.dischargeMwh)} MWh, ${n0(sim.cycles)} екв. цикъла",
            "Приходи: PV директно ${e(sim.revPvDirect)}, PV изместено ${e(sim.revPvShifted)}, арбитраж нето ${e(sim.revArbitrage)}",
            "Уловена цена на PV: ${p1(sim.pvCaptureRate)} от средната; часове с отрицателна цена: ${sim.negativeHours}",
        )
        if (risk != null) sections += "Несигурност (P90/P50/P10)" to listOf(
            "${risk.samples} извадки, ${risk.meteoYears} реални метеогодини, ${risk.days} реални ценови дни, сезонен бутстрап по месеци, seed 42.",
            "Приход година 1: P90 ${e(risk.revP90)}, P50 ${e(risk.revP50)}, P10 ${e(risk.revP10)}.",
            "Обхваща вариацията между дните и годините на времето; НЕ обхваща промяна на нивото на цените, CAPEX или регулацията – виж сценариите и чувствителността.",
            "Същият метод и генератор в tools/uncertainty.py дават същите числа.",
        )
        if (be != null) sections += "Точка на нулев NPV" to listOf(
            "Цени: " + (be.priceFactor?.let { "NPV = 0 при множител ${String.format(Locale("bg"), "%.3f", it)} – средна цена " +
                "${String.format(Locale("bg"), "%.1f", be.avgPrice ?: 0.0)} €/MWh (сега ${String.format(Locale("bg"), "%.1f", be.avgPriceNow)})" } ?: "извън диапазона 0,2–2,0"),
            "CAPEX: " + (be.capexFactor?.let { "NPV = 0 при множител ${String.format(Locale("bg"), "%.3f", it)} – ${e(be.capex ?: 0.0)}" } ?: "извън диапазона 0,2–3,0"),
        )
        if (years.size > 1) sections += "По метеогодини (същите цени)" to years.map { (y, ys, yi) ->
            "$y: PV ${n0(ys.pvMwh)} MWh, NPV ${e(yi.npv)}, IRR ${yi.irr?.let(::p1) ?: "—"}"
        }
        sections += "Сценарии" to scenarios.map { "${it.name}: NPV ${e(it.inv.npv)}, IRR ${it.inv.irr?.let(::p1) ?: "—"}" } +
            "Песимистичен: цени −15 %, PV −5 %, CAPEX и OPEX +10 %; оптимистичен – обратно."
        sections += "Чувствителност на NPV (±20 %)" to sens.map { "${it.parameter}: ${e(minOf(it.low, it.high))} … ${e(maxOf(it.low, it.high))}" }
        sections += "Сравнение със статичен модел" to listOf(
            "Приход година 1: статичен ${e(base.revenue)}, симулация ${e(sim.revenue)}",
            "NPV: статичен ${e(baseInv.npv)}, симулация ${e(inv.npv)}",
        )
        sections += "Анализ (детерминистичен, без AI)" to ex.facts + ex.inference.map { "Тълкуване: $it" } + ex.risks.map { "Риск: $it" }

        val table = listOf(listOf("Год.", "Приход", "OPEX", "Обсл. дълг", "CF проект", "CF капитал")) +
            inv.rows.map { listOf("${it.year}", n0(it.revenue), n0(it.opex), n0(it.debtService), n0(it.cfProject), n0(it.cfEquity)) }

        return Report(
            ReportKind.ANNUAL, "PV + BESS инвестиционен анализ · $siteName", lines, sections, table,
            listOf(priceSource, "PVGIS-SARAH3 (EU JRC)", "Модел: Енерго BG, детерминистичен, docs/SCIENTIFIC_METHODOLOGY.md"),
            ZonedDateTime.now(com.ngerchev.energy.data.EnergyParser.SOFIA), dataAsOf,
        )
    }
}
