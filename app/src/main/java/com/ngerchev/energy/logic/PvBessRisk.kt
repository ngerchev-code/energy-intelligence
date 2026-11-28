package com.ngerchev.energy.logic

import java.time.LocalDate

/** NPV percentiles. P90 = NPV that is reached or exceeded in 90 % of the samples (the 10th percentile). */
data class Risk(
    val samples: Int, val meteoYears: Int, val days: Int,
    val p90: Double, val p50: Double, val p10: Double, val probNegative: Double,
    val revP90: Double, val revP50: Double, val revP10: Double,
)

/**
 * Seasonal day bootstrap (same method and random generator as tools/uncertainty.py, so the numbers match):
 * one sample = one random real meteorological year + 365 days, each drawn with replacement from the real price
 * days of the same calendar month. Days are independent in the model (SoC resets daily), so each day's revenue is
 * computed once and the samples only add them up. Covers day-to-day price/weather variation and the
 * year-to-year weather; NOT a change in the overall price level, CAPEX or policy (see scenarios/sensitivity).
 */
object PvBessRisk {

    /** 64-bit LCG (Knuth MMIX constants), identical to the Python reference. */
    class Lcg(seed: Long) {
        private var s = seed
        fun next(bound: Int): Int {
            s = s * 6364136223846793005L + 1442695040888963407L
            return ((s ushr 33) % bound).toInt()
        }
    }

    /** Revenue of every day: dayKey -> (PV sold directly, battery: shifted PV + net arbitrage). */
    fun dayRevenues(hours: List<HourIn>, inp: PvBessInput): Map<Long, Pair<Double, Double>> {
        val out = HashMap<Long, Pair<Double, Double>>()
        var start = 0
        while (start < hours.size) {
            var end = start
            while (end < hours.size && hours[end].dayKey == hours[start].dayKey) end++
            val a = PvBess.simulateDay(hours.subList(start, end), inp)
            out[hours[start].dayKey] = a.revPv to (a.revShift + a.revArb)
            start = end
        }
        return out
    }

    /** [hoursPerYear]: the same price days joined with each real meteorological year; dayKey = epoch day. */
    fun run(hoursPerYear: List<List<HourIn>>, inp: PvBessInput, template: YearSim,
            samples: Int = 1000, seed: Long = 42L): Risk? {
        if (hoursPerYear.isEmpty()) return null
        val perYear = hoursPerYear.map { dayRevenues(it, inp) }
        val days = perYear[0].keys.sorted()
        if (days.isEmpty() || perYear.any { !it.keys.containsAll(days) }) return null
        val byMonth = days.groupBy { LocalDate.ofEpochDay(it).monthValue }
        val pools = days.map { byMonth.getValue(LocalDate.ofEpochDay(it).monthValue) }
        val rng = Lcg(seed)
        val npvs = DoubleArray(samples); val revs = DoubleArray(samples)
        for (k in 0 until samples) {
            val m = perYear[rng.next(perYear.size)]
            var pv = 0.0; var bess = 0.0
            for (pool in pools) {
                val x = m.getValue(pool[rng.next(pool.size)])
                pv += x.first; bess += x.second
            }
            npvs[k] = PvBess.invest(template.copy(revPvDirect = pv, revPvShifted = bess, revArbitrage = 0.0), inp).npv
            revs[k] = pv + bess
        }
        npvs.sort(); revs.sort()
        fun q(v: DoubleArray, p: Double) = v[minOf(v.size - 1, (p * v.size).toInt())]
        return Risk(samples, perYear.size, days.size, q(npvs, 0.10), q(npvs, 0.50), q(npvs, 0.90),
            npvs.count { it < 0 }.toDouble() / samples, q(revs, 0.10), q(revs, 0.50), q(revs, 0.90))
    }
}
