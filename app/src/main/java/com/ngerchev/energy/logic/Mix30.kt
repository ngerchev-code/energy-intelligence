package com.ngerchev.energy.logic

import org.json.JSONObject
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.sqrt

/** One day of the 30-day mix file (feed/mix_30.json): generation per source in MWh, price, weather. */
data class MixDay(
    val date: LocalDate, val gen: Map<String, Double>, val price: Double?,
    val temp: Double?, val wind: Double?, val rad: Double?, val cloud: Double?, val precip: Double?,
) {
    val total get() = gen.values.sumOf { it.coerceAtLeast(0.0) }
}

data class Mix30(
    val days: List<MixDay>, val retrievedAt: String, val genSource: String, val genResolution: String?,
    val weatherSource: String, val weatherPoints: List<String>,
)

/** Groups of ENTSO-E production types used on the screen. */
enum class MixGroup(val label: String, val renewable: Boolean, private val match: (String) -> Boolean) {
    NUCLEAR("АЕЦ", false, { "nuclear" in it }),
    COAL("Въглища", false, { "coal" in it || "lignite" in it }),
    GAS("Газ", false, { "gas" in it }),
    HYDRO("ВЕЦ", true, { "hydro" in it && "pumped" !in it }),
    PUMPED("ПАВЕЦ", false, { "pumped" in it }),
    SOLAR("Слънце", true, { "solar" in it }),
    WIND("Вятър", true, { "wind" in it }),
    BIO("Биомаса", true, { "biomass" in it || "waste" in it }),
    STORAGE("Батерии", false, { "storage" in it }),
    OTHER("Други", false, { true });

    companion object {
        fun of(source: String): MixGroup = entries.first { it.match(source.lowercase()) }
    }
}

enum class MixFactor(val label: String, val unit: String) {
    TEMP("Температура", "°C"), WIND("Вятър (100 м)", "km/h"), RAD("Слънчева радиация", "W/m²"),
    CLOUD("Облачност", "%"), PRICE("Цена ден напред", "€/MWh");

    fun of(d: MixDay): Double? = when (this) {
        TEMP -> d.temp; WIND -> d.wind; RAD -> d.rad; CLOUD -> d.cloud; PRICE -> d.price
    }
}

object Mix30Logic {
    fun parse(json: String): Mix30 {
        val o = JSONObject(json)
        val a = o.getJSONArray("days")
        fun JSONObject.d(k: String) = if (isNull(k) || !has(k)) null else optDouble(k).takeIf { !it.isNaN() }
        val days = (0 until a.length()).map { i ->
            val x = a.getJSONObject(i)
            val g = x.getJSONObject("gen")
            MixDay(LocalDate.parse(x.getString("date")), g.keys().asSequence().associateWith { g.getDouble(it) },
                x.d("price"), x.d("temp"), x.d("wind"), x.d("rad"), x.d("cloud"), x.d("precip"))
        }
        val gm = o.optJSONObject("generation") ?: JSONObject()
        val wm = o.optJSONObject("weather") ?: JSONObject()
        val pts = wm.optJSONArray("points")
        return Mix30(days, o.optString("retrieved_at"), gm.optString("source", "ENTSO-E"),
            gm.optString("resolution").ifBlank { null }, wm.optString("source", "Open-Meteo"),
            (0 until (pts?.length() ?: 0)).map { pts!!.getString(it) })
    }

    /** MWh of a group on a day. */
    fun groupMwh(d: MixDay, g: MixGroup) = d.gen.filterKeys { MixGroup.of(it) == g }.values.sumOf { it.coerceAtLeast(0.0) }

    fun renewableShare(d: MixDay): Double =
        if (d.total > 0) d.gen.filterKeys { MixGroup.of(it).renewable }.values.sumOf { it.coerceAtLeast(0.0) } / d.total else 0.0

    /** Groups present in the period, largest first. */
    fun groups(m: Mix30): List<MixGroup> =
        MixGroup.entries.map { g -> g to m.days.sumOf { groupMwh(it, g) } }.filter { it.second > 0.5 }
            .sortedByDescending { it.second }.map { it.first }

    /** Pearson correlation of paired values; null with fewer than 7 pairs or no variation. */
    fun pearson(x: List<Double?>, y: List<Double?>): Double? {
        val p = x.zip(y).mapNotNull { (a, b) -> if (a != null && b != null) a to b else null }
        if (p.size < 7) return null
        val mx = p.map { it.first }.average(); val my = p.map { it.second }.average()
        val sxy = p.sumOf { (it.first - mx) * (it.second - my) }
        val sxx = p.sumOf { (it.first - mx) * (it.first - mx) }
        val syy = p.sumOf { (it.second - my) * (it.second - my) }
        if (sxx <= 0 || syy <= 0) return null
        return sxy / sqrt(sxx * syy)
    }

    fun strength(r: Double): String = when (abs(r)) {
        in 0.7..1.0 -> "силна"
        in 0.4..0.7 -> "умерена"
        in 0.2..0.4 -> "слаба"
        else -> "няма ясна"
    }

    /** Plain-language reading of a correlation; never claims a cause. */
    fun explain(what: String, factor: String, r: Double?): String = when {
        r == null -> "Няма достатъчно дни с данни за сравнение."
        abs(r) < 0.2 -> "Няма ясна връзка между $what и $factor за тези 30 дни (r = ${"%.2f".format(r)})."
        r > 0 -> "${strength(r).replaceFirstChar { it.uppercase() }} положителна връзка (r = ${"%.2f".format(r)}): " +
            "в дните с по-висока стойност на „$factor“ $what обикновено е по-голямо."
        else -> "${strength(r).replaceFirstChar { it.uppercase() }} обратна връзка (r = ${"%.2f".format(r)}): " +
            "в дните с по-висока стойност на „$factor“ $what обикновено е по-малко."
    }

    data class PriceEffect(val highShare: Double, val lowShare: Double, val priceHigh: Double, val priceLow: Double, val n: Int)

    /** Average price on the third of days with the highest vs lowest renewable share. */
    fun priceEffect(m: Mix30): PriceEffect? {
        val d = m.days.filter { it.price != null && it.total > 0 }.sortedBy { renewableShare(it) }
        if (d.size < 9) return null
        val k = d.size / 3
        val low = d.take(k); val high = d.takeLast(k)
        return PriceEffect(high.map(::renewableShare).average(), low.map(::renewableShare).average(),
            high.map { it.price!! }.average(), low.map { it.price!! }.average(), k)
    }

    /** Average daily MWh in the last 7 days vs the first 7 days of the period (relative change). */
    fun weekChange(m: Mix30, g: MixGroup?): Double? {
        if (m.days.size < 14) return null
        fun v(d: MixDay) = if (g == null) d.total else groupMwh(d, g)
        val a = m.days.take(7).map(::v).average(); val b = m.days.takeLast(7).map(::v).average()
        return if (a > 0) b / a - 1 else null
    }
}
