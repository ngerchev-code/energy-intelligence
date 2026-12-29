package com.ngerchev.energy.logic

import org.json.JSONObject

/** One day of the BESS day-ahead arbitrage scenario (feed/bess.json). */
data class ArbDay(
    val day: String, val rev1: Double, val rev2: Double, val avg: Double, val min: Double, val max: Double,
    val spread: Double, val negQuarters: Int, val charge: String?, val discharge: String?,
)

data class ArbSummary(
    val month: Double, val monthDays: Int, val year: Double, val yearDays: Int, val last30: Double, val last30Two: Double,
    val last365: Double, val last365Two: Double, val last365Days: Int, val perMwYear: Double?, val best: String?, val worst: String?,
)

data class Arbitrage(
    val generatedAt: String, val powerMw: Double, val energyMwh: Double, val rte: Double,
    val days: List<ArbDay>, val tomorrow: ArbDay?, val summary: ArbSummary?, val src: Src?,
) {
    val history get() = days.filter { tomorrow == null || it.day != tomorrow.day }
}

object ArbLogic {
    private fun day(o: JSONObject) = ArbDay(
        o.getString("day"), o.optDouble("rev1", 0.0), o.optDouble("rev2", 0.0), o.optDouble("avg"), o.optDouble("min"),
        o.optDouble("max"), o.optDouble("spread"), o.optInt("neg"),
        if (o.isNull("charge")) null else o.optString("charge").ifBlank { null },
        if (o.isNull("discharge")) null else o.optString("discharge").ifBlank { null },
    )

    fun parse(json: String): Arbitrage {
        val o = JSONObject(json)
        val p = o.optJSONObject("params") ?: JSONObject()
        val a = o.optJSONArray("days")
        val days = if (a == null) emptyList() else (0 until a.length()).map { day(a.getJSONObject(it)) }
        val s = o.optJSONObject("summary")
        val sum = s?.let {
            fun d(k: String) = it.optDouble(k, 0.0)
            ArbSummary(d("month"), it.optInt("month_days"), d("year"), it.optInt("year_days"), d("last30"), d("last30_2c"),
                d("last365"), d("last365_2c"), it.optInt("last365_days"),
                if (it.isNull("per_mw_year")) null else d("per_mw_year"),
                it.optString("best").ifBlank { null }, it.optString("worst").ifBlank { null })
        }
        return Arbitrage(o.optString("generated_at"), p.optDouble("power_mw", 1.0), p.optDouble("energy_mwh", 2.0),
            p.optDouble("round_trip_eff", 0.88), days, o.optJSONObject("tomorrow")?.let(::day), sum, CommodityLogic.src(o))
    }

    /** Monthly totals (YYYY-MM -> revenue with 1 cycle, with 2 cycles, days). Newest first. */
    fun months(days: List<ArbDay>): List<Triple<String, Pair<Double, Double>, Int>> =
        days.groupBy { it.day.take(7) }.map { (m, l) -> Triple(m, l.sumOf { it.rev1 } to l.sumOf { it.rev2 }, l.size) }
            .sortedByDescending { it.first }

    /** Revenue per MWh of capacity per day – the usual BESS benchmark (EUR/MWh/day). */
    fun perMwhDay(rev: Double, energyMwh: Double) = if (energyMwh > 0) rev / energyMwh else 0.0
}
