package com.ngerchev.energy.logic

import org.json.JSONObject

/** One day of clean spreads (feed/carbon.json). gas/css are null when the gas exchange had no price that day. */
data class SpreadDay(
    val day: String, val power: Double, val eua: Double, val gas: Double?, val css: Double?,
    val co2Gas: Double, val co2Lig: Double, val ligMargin: Double,
)

data class Carbon(
    val eua: List<Pair<String, Double>>, val lastAuction: String?, val euaSrc: Src?,
    val days: List<SpreadDay>, val spreadSrc: Src?,
    val etaGas: Double, val efGas: Double, val efLig: Double,
) {
    val lastEua get() = eua.lastOrNull()
}

object CarbonLogic {
    private fun JSONObject.dn(k: String): Double? = if (isNull(k) || !has(k)) null else optDouble(k).takeIf { !it.isNaN() }

    fun parse(json: String): Carbon {
        val o = JSONObject(json)
        val e = o.optJSONObject("eua")
        val s = o.optJSONObject("spreads")
        val a = s?.optJSONArray("days")
        val days = if (a == null) emptyList() else (0 until a.length()).mapNotNull { i ->
            val d = a.getJSONObject(i)
            val pw = d.dn("power") ?: return@mapNotNull null
            val eu = d.dn("eua") ?: return@mapNotNull null
            SpreadDay(d.getString("day"), pw, eu, d.dn("gas"), d.dn("css"), d.dn("co2_gas") ?: 0.0, d.dn("co2_lig") ?: 0.0,
                d.dn("lig_margin") ?: (pw - (d.dn("co2_lig") ?: 0.0)))
        }
        val p = s?.optJSONObject("params") ?: JSONObject()
        return Carbon(
            CommodityLogic.points(e?.optJSONArray("points")), e?.optJSONObject("last_auction")?.optString("name")?.ifBlank { null },
            CommodityLogic.src(e), days, CommodityLogic.src(s),
            p.optDouble("eta_gas", 0.5), p.optDouble("ef_gas_t_per_mwh_th", 0.202), p.optDouble("ef_lignite_t_per_mwh_e", 1.1),
        )
    }

    /** % change of the last value against the value [back] points earlier, or null. */
    fun change(points: List<Pair<String, Double>>, back: Int): Double? {
        if (points.size <= back || back <= 0) return null
        val a = points[points.size - 1 - back].second; val b = points.last().second
        return if (a != 0.0) (b - a) / a * 100 else null
    }

    /** Average of a nullable value over the last [n] days that have it. */
    fun avg(days: List<SpreadDay>, n: Int, f: (SpreadDay) -> Double?): Double? =
        days.mapNotNull(f).takeLast(n).takeIf { it.isNotEmpty() }?.average()
}
