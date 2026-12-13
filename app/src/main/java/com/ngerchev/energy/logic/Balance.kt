package com.ngerchev.energy.logic

import com.ngerchev.energy.data.GenPlant
import com.ngerchev.energy.data.GenUnit
import com.ngerchev.energy.data.SeriesSet
import com.ngerchev.energy.data.TimePoint
import java.time.ZonedDateTime

/**
 * Where the electricity of one hour goes: production, domestic consumption and cross-border flows,
 * all for the SAME timestamp (ENTSO-E publishes them with different delays).
 * Flows: + import / − export, per neighbour (physical, ENTSO-E A11).
 */
data class Balance(
    val time: ZonedDateTime,
    val production: Double,
    val consumption: Double,
    /** Per neighbour, + import / − export; empty when flows are not published for this hour. */
    val flows: List<Pair<String, Double>>,
) {
    /** Production − consumption: > 0 is a surplus that leaves the country, < 0 a deficit covered by imports. */
    val surplus get() = production - consumption
    val export get() = flows.sumOf { (-it.second).coerceAtLeast(0.0) }
    val import get() = flows.sumOf { it.second.coerceAtLeast(0.0) }
    val net get() = import - export
    /** Part of the production used at home (capped at the production). */
    val domestic get() = minOf(production, consumption)
    /** Gap that ENTSO-E's own numbers leave (losses, pumping, rounding, unpublished small units). */
    val residual get() = production + net - consumption
}

object Balances {
    /** The latest hour at which production and consumption both exist; flows are joined when published for it. */
    fun latest(gen: SeriesSet?, load: List<TimePoint>, flows: SeriesSet?): Balance? {
        if (gen == null || load.isEmpty()) return null
        val loadAt = load.associate { it.time.toInstant() to it.value }
        for (i in gen.times.indices.reversed()) {
            val t = gen.times[i]
            val c = loadAt[t.toInstant()] ?: continue
            val vals = gen.series.mapNotNull { it.values.getOrNull(i) }
            if (vals.isEmpty()) continue
            val p = vals.sumOf { it.coerceAtLeast(0.0) }
            val fi = flows?.times?.indexOfFirst { it.toInstant() == t.toInstant() } ?: -1
            val fl = if (flows != null && fi >= 0)
                flows.series.mapNotNull { s -> s.values.getOrNull(fi)?.let { s.name to it } } else emptyList()
            return Balance(t, p, c, fl)
        }
        return null
    }

    /** A unit's output at [t] (or its latest value when [t] is null), with its free capacity if installed is known. */
    data class UnitNow(val unit: GenUnit, val time: ZonedDateTime, val mw: Double) {
        val free get() = unit.installed?.let { (it - mw).coerceAtLeast(0.0) }
        val load get() = unit.installed?.takeIf { it > 0 }?.let { (mw / it).coerceIn(0.0, 1.0) }
    }

    /** A plant's output at [t] with its units' output, and the free part of its installed capacity. */
    data class PlantNow(val plant: GenPlant, val time: ZonedDateTime, val mw: Double, val units: List<UnitNow>) {
        val free get() = plant.installed?.let { (it - mw).coerceAtLeast(0.0) }
        val load get() = plant.installed?.takeIf { it > 0 }?.let { (mw / it).coerceIn(0.0, 1.0) }
    }

    fun plantsAt(plants: List<GenPlant>, units: List<GenUnit>, t: ZonedDateTime?): List<PlantNow> {
        val u = unitsAt(units, t).associateBy { it.unit.id }
        return plants.mapNotNull { p ->
            val pt = if (t != null) p.points.lastOrNull { !it.time.isAfter(t) } else p.points.lastOrNull()
            pt?.let { PlantNow(p, it.time, it.value.coerceAtLeast(0.0), p.unitIds.mapNotNull { id -> u[id] }.sortedByDescending { x -> x.mw }) }
        }.sortedByDescending { it.mw }
    }

    fun unitsAt(units: List<GenUnit>, t: ZonedDateTime?): List<UnitNow> = units.mapNotNull { u ->
        val p = if (t != null) u.points.lastOrNull { !it.time.isAfter(t) } else u.points.lastOrNull()
        p?.let { UnitNow(u, it.time, it.value.coerceAtLeast(0.0)) }
    }.sortedByDescending { it.mw }
}
