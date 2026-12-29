package com.ngerchev.energy.logic

import org.json.JSONObject

data class TechMonth(val mwh: Double, val capture: Double, val ratio: Double?, val negShare: Double, val mwByHour: List<Double> = emptyList())
data class CaptureMonth(val month: String, val base: Double, val negHours: Double, val solar: TechMonth?, val wind: TechMonth?,
                        val priceByHour: List<Double?> = emptyList(), val evening: Double? = null)
data class CaptureData(val months: List<CaptureMonth>, val src: Src?) {
    /** Energy-weighted capture over all months of a technology. */
    fun yearly(f: (CaptureMonth) -> TechMonth?): Pair<Double, Double>? {
        val l = months.mapNotNull { m -> f(m)?.let { m to it } }
        val e = l.sumOf { it.second.mwh }
        if (e <= 0) return null
        val cap = l.sumOf { it.second.capture * it.second.mwh } / e
        val base = l.sumOf { it.first.base * it.second.mwh } / e  // baseload weighted the same way, for a fair gap
        return cap to base
    }
}

object CaptureLogic {
    private fun tech(o: JSONObject?): TechMonth? = o?.let {
        val h = it.optJSONArray("mw_by_hour")
        TechMonth(it.optDouble("mwh", 0.0), it.optDouble("capture", 0.0),
            if (it.isNull("ratio") || !it.has("ratio")) null else it.optDouble("ratio"), it.optDouble("neg_share", 0.0),
            if (h == null) emptyList() else (0 until h.length()).map { i -> h.optDouble(i, 0.0) })
    }

    fun parse(json: String): CaptureData {
        val o = JSONObject(json)
        val a = o.optJSONArray("months")
        val list = if (a == null) emptyList() else (0 until a.length()).map { i ->
            val m = a.getJSONObject(i)
            CaptureMonth(m.getString("month"), m.optDouble("base", 0.0), m.optDouble("neg_hours", 0.0),
                tech(m.optJSONObject("solar")), tech(m.optJSONObject("wind")),
                m.optJSONArray("price_by_hour")?.let { a -> (0 until a.length()).map { j -> if (a.isNull(j)) null else a.optDouble(j) } } ?: emptyList(),
                if (m.isNull("evening") || !m.has("evening")) null else m.optDouble("evening"))
        }
        return CaptureData(list, CommodityLogic.src(o))
    }
}
