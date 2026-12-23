package com.ngerchev.energy.logic

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.PI

/** Where a set of numbers came from (feed/commodities.json and feed/ships.json carry it for every section). */
data class Src(
    val source: String, val url: String, val kind: String, val unit: String, val resolution: String?,
    val retrievedAt: String, val license: String?, val note: String?,
)

/** One time series: dates as "YYYY-MM-DD" (daily/weekly) or "YYYY-MM" (monthly). */
data class Series(val id: String, val name: String, val group: String, val unit: String, val points: List<Pair<String, Double>>) {
    val last get() = points.lastOrNull()
    val values get() = points.map { it.second }
}

data class GasDay(val day: String, val volumeMwh: Double?, val trades: Int, val vwap: Double?, val index: Double?, val changePct: Double?)

data class GasFlow(val name: String, val direction: String, val points: List<Pair<String, Double>>)

data class FuelPrices(val withTax: List<Pair<String, Double>>, val woTax: List<Pair<String, Double>>)

data class Commodities(
    val generatedAt: String,
    val eia: List<Series>, val eiaSrc: Map<String, Src>,
    val wb: List<Series>, val wbSrc: Src?, val wbUpdated: String?,
    /** country -> product -> prices (EUR/l). */
    val fuels: Map<String, Map<String, FuelPrices>>, val fuelsSrc: Src?, val fuelsAsOf: String?,
    val countries: Map<String, String>, val products: Map<String, String>,
    /** "DA" (ден напред) and "WD" (в рамките на деня) of Balkan Gas Hub. */
    val bgh: Map<String, List<GasDay>>, val bghLabels: Map<String, String>, val bghSrc: Src?,
    val flows: List<GasFlow>, val flowsSrc: Src?,
    val errors: Map<String, String>,
) {
    fun series(id: String): Series? = eia.firstOrNull { it.id == id } ?: wb.firstOrNull { it.id == id }
    fun wbGroup(g: String) = wb.filter { it.group == g }
}

object CommodityLogic {
    private fun JSONObject.str(k: String): String? = if (!has(k) || isNull(k)) null else optString(k)
    private fun JSONObject.dbl(k: String): Double? = if (!has(k) || isNull(k)) null else optDouble(k).takeIf { !it.isNaN() }

    fun src(o: JSONObject?): Src? = o?.let {
        Src(it.str("source") ?: return null, it.str("source_url") ?: "", it.str("kind") ?: "", it.str("unit") ?: "",
            it.str("resolution"), it.str("refreshed_at") ?: it.str("retrieved_at") ?: "", it.str("license"), it.str("note"))
    }

    fun points(a: JSONArray?): List<Pair<String, Double>> = if (a == null) emptyList() else (0 until a.length()).mapNotNull { i ->
        val p = a.optJSONArray(i) ?: return@mapNotNull null
        val v = p.optDouble(1)
        if (v.isNaN()) null else p.getString(0) to v
    }

    private fun map(o: JSONObject?): Map<String, String> =
        o?.keys()?.asSequence()?.associateWith { o.getString(it) } ?: emptyMap()

    fun parse(json: String): Commodities {
        val root = JSONObject(json)
        val s = root.optJSONObject("sections") ?: JSONObject()

        val eiaO = s.optJSONObject("eia")?.optJSONObject("series") ?: JSONObject()
        val eiaSrc = mutableMapOf<String, Src>()
        val eia = eiaO.keys().asSequence().map { id ->
            val x = eiaO.getJSONObject(id)
            src(x)?.let { eiaSrc[id] = it.copy(retrievedAt = s.optJSONObject("eia")?.optString("refreshed_at") ?: it.retrievedAt) }
            Series(id, x.optString("name"), x.optString("group"), x.optString("unit"), points(x.optJSONArray("points")))
        }.toList()

        val wbO = s.optJSONObject("worldbank")
        val wbS = wbO?.optJSONObject("series") ?: JSONObject()
        val wb = wbS.keys().asSequence().map { id ->
            val x = wbS.getJSONObject(id)
            Series(id, x.optString("name"), x.optString("group"), x.optString("unit"), points(x.optJSONArray("points")))
        }.toList()

        val ob = s.optJSONObject("oil_bulletin")
        val fuels = mutableMapOf<String, Map<String, FuelPrices>>()
        ob?.optJSONObject("data")?.let { d ->
            d.keys().forEach { cc ->
                val c = d.getJSONObject(cc)
                fuels[cc] = c.keys().asSequence().associateWith { p ->
                    val x = c.getJSONObject(p)
                    FuelPrices(points(x.optJSONArray("with_tax")), points(x.optJSONArray("wo_tax")))
                }
            }
        }

        val bghO = s.optJSONObject("bgh")
        val segs = bghO?.optJSONObject("segments") ?: JSONObject()
        val bgh = mutableMapOf<String, List<GasDay>>()
        val labels = mutableMapOf<String, String>()
        segs.keys().forEach { k ->
            val seg = segs.getJSONObject(k)
            labels[k] = seg.optString("label", k)
            val a = seg.optJSONArray("days") ?: JSONArray()
            bgh[k] = (0 until a.length()).map { i ->
                val x = a.getJSONObject(i)
                GasDay(x.getString("day"), x.dbl("volume_mwh"), x.optInt("trades"), x.dbl("vwap"), x.dbl("index"), x.dbl("change_pct"))
            }
        }

        val fl = s.optJSONObject("gas_flows")
        val fa = fl?.optJSONArray("points") ?: JSONArray()
        val flows = (0 until fa.length()).map { i ->
            val x = fa.getJSONObject(i)
            GasFlow(x.optString("name"), x.optString("direction"), points(x.optJSONArray("points")))
        }

        return Commodities(
            generatedAt = root.optString("generated_at"),
            eia = eia, eiaSrc = eiaSrc,
            wb = wb, wbSrc = src(wbO), wbUpdated = wbO?.str("updated"),
            fuels = fuels, fuelsSrc = src(ob), fuelsAsOf = ob?.str("as_of"),
            countries = map(ob?.optJSONObject("countries")), products = map(ob?.optJSONObject("products")),
            bgh = bgh, bghLabels = labels, bghSrc = src(bghO),
            flows = flows, flowsSrc = src(fl),
            errors = map(root.optJSONObject("errors")),
        )
    }

    /** Percentage change from the value [back] points earlier to the last; null if not enough data or base is 0. */
    fun change(points: List<Pair<String, Double>>, back: Int): Double? {
        if (points.size <= back || back <= 0) return null
        val a = points[points.size - 1 - back].second
        val b = points.last().second
        return if (abs(a) < 1e-12) null else (b - a) / a * 100
    }

    /** Share of taxes (VAT, excise, other) in the consumer price on the same date. */
    fun taxShare(f: FuelPrices): Pair<String, Double>? {
        val w = f.withTax.lastOrNull() ?: return null
        val n = f.woTax.firstOrNull { it.first == w.first } ?: return null
        return if (w.second <= 0) null else w.first to (w.second - n.second) / w.second * 100
    }

    /** Last trading day of a segment that has a reference price (BGHSPOT), and the one before it. */
    fun lastIndex(days: List<GasDay>): Pair<GasDay, GasDay?>? {
        val withIdx = days.filter { it.index != null }
        val last = withIdx.lastOrNull() ?: return null
        return last to withIdx.getOrNull(withIdx.size - 2)
    }

    /** Latest gas day present in the flows. */
    fun lastDay(flows: List<GasFlow>): String? = flows.mapNotNull { it.points.lastOrNull()?.first }.maxOrNull()

    /** 1 MMBtu = 0.293071 MWh: USD/MMBtu -> USD/MWh, for comparison with the BGH price. */
    fun mmbtuToMwh(usdPerMmbtu: Double) = usdPerMmbtu / 0.293071

    /** Days between a "YYYY-MM-DD" date and today (for an honest "data is X days old"). */
    fun ageDays(date: String, today: java.time.LocalDate): Long? =
        runCatching { java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.parse(date.take(10)), today) }.getOrNull()
}

// ------------------------------------------------------------------ ships (feed/ships.json)

data class ShipPos(val time: String, val lat: Double, val lon: Double, val sog: Double?, val cog: Double?)

data class Ship(
    val mmsi: String, val name: String, val imo: Long?, val kind: String, val destination: String?,
    val draught: Double?, val length: Double?, val track: List<ShipPos>,
) {
    val last get() = track.last()
    val kindLabel get() = when (kind) { "lng" -> "LNG газовоз"; "lpg" -> "LPG газовоз"; "oil" -> "Танкер"; else -> "Друг" }
}

data class Ships(val status: String, val message: String?, val generatedAt: String, val ships: List<Ship>, val registry: Int, val src: Src?)

object ShipLogic {
    fun parse(json: String): Ships {
        val o = JSONObject(json)
        val a = o.optJSONArray("ships") ?: JSONArray()
        val ships = (0 until a.length()).mapNotNull { i ->
            val x = a.getJSONObject(i)
            val t = x.optJSONArray("track") ?: return@mapNotNull null
            val track = (0 until t.length()).mapNotNull { j ->
                val p = t.optJSONArray(j) ?: return@mapNotNull null
                fun d(k: Int) = if (p.isNull(k)) null else p.optDouble(k).takeIf { !it.isNaN() }
                ShipPos(p.getString(0), p.getDouble(1), p.getDouble(2), d(3), d(4))
            }
            if (track.isEmpty()) null else Ship(
                x.optString("mmsi"), x.optString("name").ifBlank { "MMSI " + x.optString("mmsi") },
                if (x.isNull("imo")) null else x.optLong("imo").takeIf { it > 0 }, x.optString("kind", "oil"),
                if (x.isNull("destination")) null else x.optString("destination").takeIf { it.isNotBlank() },
                if (x.isNull("draught_m")) null else x.optDouble("draught_m").takeIf { !it.isNaN() },
                if (x.isNull("length_m")) null else x.optDouble("length_m").takeIf { !it.isNaN() },
                track,
            )
        }
        return Ships(o.optString("status"), if (o.isNull("message")) null else o.optString("message"),
            o.optString("generated_at"), ships, o.optJSONArray("registry")?.length() ?: 0, CommodityLogic.src(o))
    }

    /** Equirectangular projection of the map box onto [w]x[h]; x grows east, y grows south. */
    class Projection(val lat0: Double, val lat1: Double, val lon0: Double, val lon1: Double, val w: Float, val h: Float) {
        private val k = cos((lat0 + lat1) / 2 * PI / 180)
        private val sx: Double
        private val sy: Double
        private val ox: Double
        private val oy: Double

        init {
            val geoW = (lon1 - lon0) * k
            val geoH = lat1 - lat0
            val s = minOf(w / geoW, h / geoH)
            sx = s * k; sy = s
            ox = (w - geoW * s) / 2; oy = (h - geoH * s) / 2
        }

        fun x(lon: Double) = (ox + (lon - lon0) * sx).toFloat()
        fun y(lat: Double) = (oy + (lat1 - lat) * sy).toFloat()
    }

    /** Coastline asset: one ring per line, "lon,lat lon,lat ...". */
    fun parseCoast(text: String): List<List<Pair<Double, Double>>> = text.lineSequence().filter { it.isNotBlank() }.map { line ->
        line.trim().split(' ').mapNotNull { p ->
            val c = p.split(',')
            if (c.size != 2) null else (c[0].toDoubleOrNull() ?: return@mapNotNull null) to (c[1].toDoubleOrNull() ?: return@mapNotNull null)
        }
    }.filter { it.size >= 3 }.toList()

    /** Hours since the last AIS position (for "последен сигнал преди X ч."). */
    fun ageHours(iso: String, now: java.time.Instant): Double? =
        runCatching { (now.epochSecond - java.time.Instant.parse(iso).epochSecond) / 3600.0 }.getOrNull()
}
