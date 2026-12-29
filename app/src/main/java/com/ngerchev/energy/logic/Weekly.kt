package com.ngerchev.energy.logic

import org.json.JSONObject

data class WeekPrice(val avg: Double?, val max: Double?, val maxDay: String?, val min: Double?, val minDay: String?,
                     val spread: Double?, val neg: Int, val days: Int, val daily: List<Pair<String, Double>>)
data class WeekBattery(val rev1: Double, val rev2: Double, val bestDay: String?, val best: Double?, val days: Int)
data class MixShare(val key: String, val label: String, val mwh: Double, val share: Double)
data class WeekGen(val totalMwh: Double, val days: Int, val resShare: Double, val mix: List<MixShare>)
data class WeekCo2(val last: Double, val lastDay: String, val avg: Double?, val auctions: Int)
data class WeekStats(val price: WeekPrice?, val battery: WeekBattery?, val gen: WeekGen?, val co2: WeekCo2?,
                     val gasAvg: Double?, val gasDays: Int, val css: Double?, val lig: Double?)
data class Bulletin(val week: String, val start: String, val end: String, val cur: WeekStats, val prev: WeekStats, val headlines: List<String>)
data class Weekly(val bulletins: List<Bulletin>, val src: Src?)

object WeeklyLogic {
    private fun JSONObject.dn(k: String): Double? = if (!has(k) || isNull(k)) null else optDouble(k).takeIf { !it.isNaN() }
    private fun JSONObject.sn(k: String): String? = if (!has(k) || isNull(k)) null else optString(k).ifBlank { null }

    private fun stats(o: JSONObject?): WeekStats {
        if (o == null) return WeekStats(null, null, null, null, null, 0, null, null)
        val p = o.optJSONObject("price")?.let { p ->
            val d = p.optJSONArray("daily")
            WeekPrice(p.dn("avg"), p.dn("max"), p.sn("max_day"), p.dn("min"), p.sn("min_day"), p.dn("spread"), p.optInt("neg"), p.optInt("days"),
                if (d == null) emptyList() else (0 until d.length()).mapNotNull { i ->
                    val a = d.optJSONArray(i) ?: return@mapNotNull null
                    val v = a.optDouble(1); if (v.isNaN()) null else a.getString(0) to v
                })
        }
        val b = o.optJSONObject("battery")?.let { WeekBattery(it.optDouble("rev1", 0.0), it.optDouble("rev2", 0.0), it.sn("best_day"), it.dn("best"), it.optInt("days")) }
        val g = o.optJSONObject("generation")?.let { g ->
            val m = g.optJSONArray("mix")
            WeekGen(g.optDouble("total_mwh", 0.0), g.optInt("days"), g.optDouble("res_share", 0.0),
                if (m == null) emptyList() else (0 until m.length()).map { i ->
                    val x = m.getJSONObject(i); MixShare(x.optString("key"), x.optString("label"), x.optDouble("mwh", 0.0), x.optDouble("share", 0.0))
                })
        }
        val c = o.optJSONObject("co2")?.let { c -> c.dn("last")?.let { WeekCo2(it, c.optString("last_day"), c.dn("avg"), c.optInt("auctions")) } }
        val gas = o.optJSONObject("gas"); val sp = o.optJSONObject("spreads")
        return WeekStats(p, b, g, c, gas?.dn("avg"), gas?.optInt("days") ?: 0, sp?.dn("css"), sp?.dn("lig"))
    }

    fun parse(json: String): Weekly {
        val o = JSONObject(json)
        val a = o.optJSONArray("bulletins")
        val list = if (a == null) emptyList() else (0 until a.length()).map { i ->
            val b = a.getJSONObject(i)
            val h = b.optJSONArray("headlines")
            Bulletin(b.optString("week"), b.optString("start"), b.optString("end"), stats(b.optJSONObject("current")),
                stats(b.optJSONObject("previous")), if (h == null) emptyList() else (0 until h.length()).map { h.getString(it) })
        }
        return Weekly(list, CommodityLogic.src(o))
    }

    fun pct(a: Double?, b: Double?): Double? = if (a == null || b == null || b == 0.0) null else (a - b) / b * 100
}
