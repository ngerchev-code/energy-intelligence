package com.ngerchev.energy.logic

import com.ngerchev.energy.data.GenUnit
import com.ngerchev.energy.data.SeriesSet
import java.time.ZonedDateTime

/**
 * A power plant on the map. Coordinates: Global Energy Monitor (gem.wiki) and Wikipedia, plant-level WGS 84.
 * Units of ENTSO-E 16.1.D are matched to their plant by the unit name prefix.
 */
data class Plant(val key: String, val name: String, val kind: String, val lat: Double, val lon: Double, val prefixes: List<String>)

data class PlantNow(val plant: Plant, val mw: Double, val units: List<Pair<String, Double?>>, val running: Int)

object PowerMap {
    val PLANTS = listOf(
        Plant("kzl", "АЕЦ Козлодуй", "nuclear", 43.7461, 23.7706, listOf("NPP KZL", "NPP_KZL")),
        Plant("mi2", "ТЕЦ Марица изток 2", "lignite", 42.2541, 26.1340, listOf("TPP_MI2")),
        Plant("mi3", "ТЕЦ Марица изток 3 (КонтурГлобал)", "lignite", 42.1450, 26.0030, listOf("TPP_MI3")),
        Plant("mi1", "ТЕЦ Марица изток 1 (AES Гълъбово)", "lignite", 42.1573, 25.9084, listOf("TPP_GALABOVO")),
        Plant("m3", "ТЕЦ Марица 3 (Димитровград)", "lignite", 42.0519, 25.6233, listOf("TPP_MARITSA_3")),
        Plant("bd", "ТЕЦ Бобов дол", "lignite", 42.2858, 23.0328, listOf("TPP_BOBOV_DOL")),
        Plant("ruse", "ТЕЦ Русе Изток", "coal", 43.8667, 26.0100, listOf("TPP_RUSE")),
        Plant("varna", "ТЕЦ Варна", "gas", 43.1948, 27.7655, listOf("TPP VARNA", "TPP_VARNA")),
        Plant("chaira", "ПАВЕЦ Чаира", "pumped", 42.1622, 23.8714, listOf("PSHPP_CHAIRA")),
        Plant("sestrimo", "ВЕЦ Сестримо", "hydro", 42.2084, 23.9158, listOf("HPP_SESTRIMO")),
    )

    /** Where the cross-border arrow of a neighbour is drawn (a point inside that country, near the border). */
    val NEIGHBOUR_ANCHORS = mapOf(
        "RO" to (44.25 to 26.2), "RS" to (43.45 to 22.15), "MK" to (41.95 to 22.2), "GR" to (41.1 to 24.6), "TR" to (41.55 to 27.25),
    )
    val NEIGHBOUR_NAMES = mapOf("RO" to "Румъния", "RS" to "Сърбия", "MK" to "С. Македония", "GR" to "Гърция", "TR" to "Турция")

    fun plantOf(unitName: String): Plant? = PLANTS.firstOrNull { p -> p.prefixes.any { unitName.startsWith(it, ignoreCase = true) } }

    /** All distinct times of the unit series, oldest first. */
    fun timeline(units: List<GenUnit>): List<ZonedDateTime> =
        units.flatMap { u -> u.points.map { it.time } }.distinct().sorted()

    /** Value of a series at time t: the last point not after t (no extrapolation beyond the last point). */
    fun valueAt(points: List<com.ngerchev.energy.data.TimePoint>, t: ZonedDateTime): Double? =
        points.lastOrNull { !it.time.isAfter(t) }?.value

    /** Plants with their output at time t (sum of their units); units without a plant are left out. */
    fun at(units: List<GenUnit>, t: ZonedDateTime): List<PlantNow> =
        units.mapNotNull { u -> plantOf(u.name)?.let { it to u } }.groupBy({ it.first }, { it.second }).map { (p, us) ->
            val vals = us.sortedBy { it.name }.map { it.name to valueAt(it.points, t) }
            PlantNow(p, vals.sumOf { it.second ?: 0.0 }, vals, vals.count { (it.second ?: 0.0) > 1.0 })
        }.sortedByDescending { it.mw }

    /** Units whose plant is not on the map (shown in the list, never placed at a guessed position). */
    fun unplaced(units: List<GenUnit>) = units.filter { plantOf(it.name) == null }

    /** Cross-border physical flow per neighbour at time t: + import into BG, − export (MW). */
    fun flowsAt(flows: SeriesSet?, t: ZonedDateTime): Map<String, Double> {
        if (flows == null) return emptyMap()
        val i = flows.times.indexOfLast { !it.isAfter(t) }
        if (i < 0) return emptyMap()
        return flows.series.mapNotNull { s -> s.values.getOrNull(i)?.let { s.id to it } }.toMap()
    }

    /** Region outlines asset: "ISO lon,lat lon,lat ..." per line. */
    fun parseRegion(text: String): List<Pair<String, List<Pair<Double, Double>>>> = text.lineSequence().filter { it.isNotBlank() }.mapNotNull { line ->
        val parts = line.trim().split(' ')
        if (parts.size < 4) return@mapNotNull null
        parts[0] to parts.drop(1).mapNotNull { p -> p.split(',').takeIf { it.size == 2 }?.let { (a, b) -> (a.toDoubleOrNull() ?: return@let null) to (b.toDoubleOrNull() ?: return@let null) } }
    }.toList()
}

/** A start or stop of a unit within the period (crossing 1 MW between two consecutive points). */
data class UnitEvent(val time: ZonedDateTime, val unit: String, val plant: Plant?, val start: Boolean, val mw: Double)

object PowerStats {
    /** Reference for the bar: installed capacity when published, otherwise the unit's maximum in the period. */
    fun reference(u: GenUnit): Pair<Double, Boolean> =
        u.installed?.takeIf { it > 0 }?.let { it to true } ?: ((u.points.maxOfOrNull { it.value } ?: 0.0) to false)

    /** Output of every plant at every time of the timeline (for a stacked chart). */
    fun stack(units: List<GenUnit>, times: List<ZonedDateTime>): List<Pair<Plant, List<Double>>> {
        val byPlant = units.mapNotNull { u -> PowerMap.plantOf(u.name)?.let { it to u } }.groupBy({ it.first }, { it.second })
        return byPlant.map { (p, us) -> p to times.map { t -> us.sumOf { PowerMap.valueAt(it.points, t) ?: 0.0 } } }
            .sortedByDescending { it.second.average() }
    }

    /** Energy over the period in MWh (trapezoid-free: each point holds until the next one). */
    fun energyMwh(u: GenUnit): Double {
        val p = u.points.sortedBy { it.time }
        return p.zipWithNext { a, b -> a.value * java.time.Duration.between(a.time, b.time).toMinutes() / 60.0 }.sum()
    }

    /** Starts and stops in the period, newest first. */
    fun events(units: List<GenUnit>): List<UnitEvent> = units.flatMap { u ->
        val p = u.points.sortedBy { it.time }
        p.zipWithNext().mapNotNull { (a, b) ->
            when {
                a.value <= 1.0 && b.value > 1.0 -> UnitEvent(b.time, u.name, PowerMap.plantOf(u.name), true, b.value)
                a.value > 1.0 && b.value <= 1.0 -> UnitEvent(b.time, u.name, PowerMap.plantOf(u.name), false, a.value)
                else -> null
            }
        }
    }.sortedByDescending { it.time }

    /** Readable unit name: "TPP_MI2_G6" -> "Бл. 6", "NPP KZL G10" -> "Бл. 10", "PSHPP_CHAIRA_GP2" -> "ХА 2". */
    fun unitLabel(name: String): String {
        val m = Regex("""(GP|G)\s*_?(\d+)$""", RegexOption.IGNORE_CASE).find(name.trim()) ?: return name
        return (if (m.groupValues[1].equals("GP", true)) "ХА " else "Бл. ") + m.groupValues[2]
    }
}
