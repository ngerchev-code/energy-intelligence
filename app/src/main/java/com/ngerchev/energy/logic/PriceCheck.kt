package com.ngerchev.energy.logic

import com.ngerchev.energy.data.PricePoint
import java.time.Duration
import java.time.ZonedDateTime

/** One line of the price check: what was checked, the result and whether it passed. */
data class Check(val label: String, val result: String, val ok: Boolean?)   // ok = null: information only

data class PriceNow(
    val start: ZonedDateTime, val end: ZonedDateTime, val value: Double,
    val hourAvg: Double?, val checks: List<Check>,
)

/**
 * The price that applies right now = the day-ahead value of the 15-minute interval that contains this moment.
 * Checked against several independent indicators: completeness of the published day, the hour average,
 * the last 30 days' range and the coupled neighbouring zones in the same interval (SDAC gives one price when the
 * interconnector is not congested).
 */
object PriceCheck {
    fun intervalMinutes(points: List<PricePoint>): Long {
        val d = points.zipWithNext { a, b -> Duration.between(a.time, b.time).toMinutes() }.filter { it > 0 }
        return d.minOrNull() ?: 60
    }

    fun now(points: List<PricePoint>, now: ZonedDateTime, neighbours: Map<String, Double?>): PriceNow? {
        if (points.isEmpty()) return null
        val step = intervalMinutes(points)
        val cur = points.lastOrNull { !it.time.isAfter(now) && now.isBefore(it.time.plusMinutes(step)) } ?: return null
        val today = points.filter { it.time.toLocalDate() == now.toLocalDate() }
        val expected = (Duration.between(now.toLocalDate().atStartOfDay(now.zone), now.toLocalDate().plusDays(1).atStartOfDay(now.zone))
            .toMinutes() / step).toInt()                                    // 92 / 96 / 100 on DST days
        val hour = today.filter { it.time.hour == cur.time.hour }.map { it.eurMwh }
        val hourAvg = hour.takeIf { it.isNotEmpty() }?.average()
        val month = points.filter { it.time.isAfter(now.minusDays(30)) }.map { it.eurMwh }
        val checks = mutableListOf<Check>()
        checks += Check("Пълнота на деня", "${today.size} от $expected интервала публикувани", today.size == expected)
        if (hourAvg != null) checks += Check("Средна за часа", "%.1f €/MWh (%d интервала)".format(hourAvg, hour.size), null)
        if (month.size > 10) {
            val lo = month.min(); val hi = month.max()
            checks += Check("В обхвата на 30 дни", "%.0f … %.0f €/MWh".format(lo, hi), cur.eurMwh in lo..hi)
        }
        neighbours.forEach { (name, v) ->
            if (v != null) {
                val diff = cur.eurMwh - v
                checks += Check("Съсед $name, същият интервал", if (kotlin.math.abs(diff) < 0.01) "%.1f €/MWh – еднаква цена (свързан пазар)".format(v)
                    else "%.1f €/MWh – разлика %+.1f (претоварена връзка)".format(v, diff), null)
            }
        }
        return PriceNow(cur.time, cur.time.plusMinutes(step), cur.eurMwh, hourAvg, checks)
    }
}
