package com.ngerchev.energy.logic

import org.json.JSONObject

data class UnitDay(val day: String, val mwh: Double, val maxMw: Double, val onH: Double, val starts: Int, val rev: Double?)
data class Unit30(val id: String, val name: String, val type: String, val installed: Double?, val days: List<UnitDay>)
data class Units30(val days: List<String>, val units: List<Unit30>, val src: Src?)

/** One plant over the window: real ENTSO-E unit data summed up. [rev] is the day-ahead market value, not revenue. */
data class Plant30(
    val key: String, val name: String, val kind: String, val units: List<Unit30>, val installed: Double?,
    val mwh: Double, val capacityFactor: Double?, val stoppedUnitDays: Int, val unitDays: Int, val starts: Int,
    val rev: Double?, val capture: Double?, val daily: List<Pair<String, Double>>,
)

object Units30Logic {
    fun parse(json: String): Units30 {
        val o = JSONObject(json)
        val d = o.optJSONArray("days")
        val days = if (d == null) emptyList() else (0 until d.length()).map { d.getString(it) }
        val a = o.optJSONArray("units")
        val units = if (a == null) emptyList() else (0 until a.length()).map { i ->
            val u = a.getJSONObject(i)
            val r = u.optJSONArray("days")
            Unit30(u.optString("id"), u.optString("name"), u.optString("type"),
                if (u.isNull("installed") || !u.has("installed")) null else u.optDouble("installed").takeIf { !it.isNaN() },
                if (r == null) emptyList() else (0 until r.length()).map { j ->
                    val x = r.getJSONArray(j)
                    UnitDay(x.getString(0), x.optDouble(1, 0.0), x.optDouble(2, 0.0), x.optDouble(3, 0.0), x.optInt(4),
                        if (x.isNull(5)) null else x.optDouble(5).takeIf { !it.isNaN() })
                })
        }
        return Units30(days, units, CommodityLogic.src(o))
    }

    /** Units grouped into their plants (by ENTSO-E name prefix); units of unknown plants are grouped by their own name. */
    fun plants(u: Units30, lastDays: Int = 30): List<Plant30> {
        val window = u.days.takeLast(lastDays).toSet()
        val groups = u.units.groupBy { PowerMap.plantOf(it.name)?.key ?: "u:${it.name}" }
        return groups.map { (key, list) ->
            val plant = PowerMap.PLANTS.firstOrNull { it.key == key }
            val ds = list.flatMap { un -> un.days.filter { it.day in window } }
            val mwh = ds.sumOf { it.mwh }
            // ENTSO-E unit capacity (A71) when every unit has it, else the plant's published capacity (PlantFacts, with source)
            val inst = list.mapNotNull { it.installed }.takeIf { it.size == list.size }?.sum() ?: PlantFacts.INFO[key]?.capacityMw
            val nDays = ds.map { it.day }.distinct().size
            val cf = if (inst != null && inst > 0 && nDays > 0) mwh / (inst * 24 * nDays) * 100 else null
            val rev = if (ds.isNotEmpty() && ds.all { it.rev != null }) ds.sumOf { it.rev!! } else null
            Plant30(key, plant?.name ?: list.first().name, plant?.kind ?: list.first().type.lowercase(), list, inst, mwh, cf,
                ds.count { it.mwh < 1.0 }, ds.size, ds.sumOf { it.starts }, rev,
                if (rev != null && mwh > 0) rev / mwh else null,
                ds.groupBy { it.day }.map { (d, l) -> d to l.sumOf { it.mwh } }.sortedBy { it.first })
        }.sortedByDescending { it.mwh }
    }
}
