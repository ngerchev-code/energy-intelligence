package com.ngerchev.energy.logic

import kotlin.math.abs

/** What the owner wants to be told about. Thresholds are his, set in Settings. */
data class AlertSettings(
    val negative: Boolean = true,
    val battery: Boolean = true, val batteryEur: Double = 250.0,
    val peak: Boolean = true, val peakEur: Double = 300.0,
    val co2: Boolean = true, val co2Pct: Double = 5.0,
    val gas: Boolean = true, val gasPct: Double = 8.0,
    val weekly: Boolean = true,
    val stops: Boolean = true,
)

/** One notification. [key] is unique per event, so the same event is never sent twice. */
data class Alert(val key: String, val title: String, val text: String, val screen: String)

/** Pure rules: real feed data in, alerts out. Nothing is sent from here. */
object AlertRules {
    private fun d5(day: String) = if (day.length >= 10) "${day.substring(8, 10)}.${day.substring(5, 7)}" else day
    private fun f0(v: Double) = String.format(java.util.Locale.ROOT, "%.0f", v)
    private fun f1(v: Double) = String.format(java.util.Locale.ROOT, "%.1f", v).replace('.', ',')

    fun evaluate(s: AlertSettings, arb: Arbitrage?, carbon: Carbon?, gasDays: List<GasDay>?, weekly: Weekly? = null,
                 units: List<com.ngerchev.energy.data.GenUnit>? = null): List<Alert> {
        val out = mutableListOf<Alert>()
        if (s.stops) units?.let { out += stops(it) }
        weekly?.bulletins?.firstOrNull()?.let { b ->
            if (s.weekly) out += Alert("week:${b.week}", "Седмичен бюлетин ${d5(b.start)} – ${d5(b.end)}",
                b.headlines.take(2).joinToString(" ").ifBlank { "Цени, производство, батерия, CO₂ и газ за миналата седмица." }, "WEEKLY")
        }
        arb?.tomorrow?.let { t ->
            if (s.negative && t.negQuarters > 0)
                out += Alert("neg:${t.day}", "Отрицателна цена на тока утре (${d5(t.day)})",
                    "${t.negQuarters} × 15 мин. под нулата, минимум ${f1(t.min)} €/MWh. Ден напред, ENTSO-E.", "MARKET")
            if (s.peak && t.max >= s.peakEur)
                out += Alert("peak:${t.day}", "Пик ${f0(t.max)} €/MWh утре (${d5(t.day)})",
                    "Средна цена ${f0(t.avg)} €/MWh, спред ${f0(t.spread)} €/MWh. Ден напред, ENTSO-E.", "MARKET")
            if (s.battery && t.rev1 >= s.batteryEur)
                out += Alert("bat:${t.day}", "Батерията утре: ${f0(t.rev1)} € (${d5(t.day)})",
                    "1 MW / 2 MWh, 1 цикъл (с 2 цикъла ${f0(t.rev2)} €). Зареждане ${t.charge ?: "—"}, разреждане ${t.discharge ?: "—"}. Сценарий.", "ARB")
        }
        carbon?.eua?.let { e ->
            if (s.co2 && e.size >= 2) {
                val (day, px) = e.last(); val prev = e[e.size - 2].second
                val pct = if (prev != 0.0) (px - prev) / prev * 100 else 0.0
                if (abs(pct) >= s.co2Pct)
                    out += Alert("co2:$day", "CO₂ ${if (pct > 0) "скочи" else "падна"} с ${f1(abs(pct))} %",
                        "Търг EEX ${d5(day)}: ${f1(px)} €/t (предишен ${f1(prev)} €/t).", "CARBON")
            }
        }
        gasDays?.lastOrNull { it.vwap != null }?.let { g ->
            val pct = g.changePct
            if (s.gas && pct != null && abs(pct) >= s.gasPct)
                out += Alert("gas:${g.day}", "Газът ${if (pct > 0) "поскъпна" else "поевтиня"} с ${f1(abs(pct))} %",
                    "Balkan Gas Hub, ден напред ${d5(g.day)}: ${f1(g.vwap!!)} €/MWh.", "BUSINESS")
        }
        return out
    }

    private val THERMAL = listOf("nuclear", "lignite", "brown", "hard coal", "fossil gas", "coal")

    /**
     * A large thermal or nuclear unit (≥ 100 MW, ENTSO-E A73) that ran above half its nominal power in the last 24 h
     * and is now below 5 %. Pumped storage and hydro start and stop every day and are left out.
     */
    fun stops(units: List<com.ngerchev.energy.data.GenUnit>): List<Alert> = units.mapNotNull { u ->
        val cap = u.installed ?: return@mapNotNull null
        if (cap < 100 || THERMAL.none { u.type.lowercase().contains(it) }) return@mapNotNull null
        val pts = u.points.sortedBy { it.time }
        val last = pts.lastOrNull() ?: return@mapNotNull null
        if (last.value >= cap * 0.05) return@mapNotNull null
        val hiIdx = pts.indexOfLast { it.value > cap * 0.5 }
        if (hiIdx < 0 || hiIdx == pts.lastIndex) return@mapNotNull null
        val stopAt = pts[hiIdx + 1].time.withZoneSameInstant(java.time.ZoneId.of("Europe/Sofia"))
        val plant = PowerMap.plantOf(u.name)?.name ?: u.name
        val hhmm = String.format(java.util.Locale.ROOT, "%02d:%02d", stopAt.hour, stopAt.minute)
        Alert("stop:${u.id}:${stopAt.toLocalDate()}T${stopAt.hour}", "${plant}: ${PowerStats.unitLabel(u.name)} спря",
            "Под 5 % от ${f0(cap)} MW от ~$hhmm на ${d5(stopAt.toLocalDate().toString())}; преди това ${f0(pts[hiIdx].value)} MW. ENTSO-E, по блокове.", "PLANTS30")
    }

    /** Alerts not sent before, in order; keys kept for 60 days are enough to avoid repeats. */
    fun fresh(alerts: List<Alert>, sent: Set<String>) = alerts.filter { it.key !in sent }
}
