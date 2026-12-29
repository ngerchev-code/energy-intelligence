package com.ngerchev.energy.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ngerchev.energy.logic.Bulletin
import com.ngerchev.energy.logic.Weekly
import com.ngerchev.energy.logic.WeeklyLogic
import kotlin.math.abs

private val TNW = TextStyle(fontFeatureSettings = "tnum")
private val WK_DAYS = listOf("пн", "вт", "ср", "чт", "пт", "сб", "нд")
private fun w5(d: String) = if (d.length >= 10) "${d.substring(8, 10)}.${d.substring(5, 7)}" else d
private fun range(b: Bulletin) = "${w5(b.start)} – ${w5(b.end)}.${b.end.take(4)}"
private fun mixColor(key: String) = sourceColor(when (key) { "pumped" -> "hydro"; "storage" -> "battery"; "other" -> "biomass"; else -> key })

/** „Седмичен бюлетин“: last complete week against the week before, from real feed data. */
@Composable
fun WeeklyScreen(w: Weekly?, padding: PaddingValues) {
    var sel by rememberSaveable { mutableIntStateOf(0) }
    LazyColumn(contentPadding = screenPadding(padding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (w == null || w.bulletins.isEmpty()) {
            item { Notice("Очаква данни", "Бюлетинът се сглобява на сървъра от цените, производството, CO₂ и газа. Обновете след малко.") }
            return@LazyColumn
        }
        val list = w.bulletins
        val b = list[sel.coerceIn(0, list.lastIndex)]
        val c = b.cur; val p = b.prev
        item {
            Tile {
                Text("СЕДМИЧЕН БЮЛЕТИН · ${b.week.replace("-W", " · седмица ")}", color = EColors.Lime, fontSize = 11.sp, fontFamily = Body,
                    fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Text(range(b), color = EColors.Text, fontSize = 26.sp, fontFamily = Display, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
                if (list.size > 1) {
                    val labels = list.take(8).map { "${it.week.takeLast(3)} · ${w5(it.start)}" }
                    ChipRow(labels, labels.getOrNull(sel), { l -> if (l != null) sel = labels.indexOf(l) }, allLabel = null)
                    Spacer(Modifier.height(10.dp))
                }
                b.headlines.forEach {
                    Row(Modifier.padding(vertical = 3.dp)) {
                        Box(Modifier.padding(top = 7.dp).width(6.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(EColors.Lime))
                        Spacer(Modifier.width(10.dp))
                        Text(it, color = EColors.Text, fontSize = 14.sp, fontFamily = Body)
                    }
                }
                Text("Заглавията са съставени автоматично от числата.", color = EColors.Muted, fontSize = 10.sp, fontFamily = Body,
                    modifier = Modifier.padding(top = 6.dp))
            }
        }
        item {
            Tile(padding = 12.dp) {
                SectionTitle("Седмицата накратко", "спрямо предходната")
                Compare("Цена ден напред", c.price?.avg, p.price?.avg, "€/MWh", upGood = null)
                Compare("Батерия 1 MW / 2 MWh", c.battery?.rev1, p.battery?.rev1, "€", upGood = true, digits = 0)
                Compare("Дял на ВЕИ", c.gen?.resShare, p.gen?.resShare, "%", upGood = true, points = true)
                Compare("Производство", c.gen?.totalMwh?.div(1000), p.gen?.totalMwh?.div(1000), "GWh", upGood = null)
                Compare("CO₂ (последен търг)", c.co2?.last, p.co2?.last, "€/t", upGood = false, digits = 2)
                Compare("Газ BGH", c.gasAvg, p.gasAvg, "€/MWh", upGood = false)
                Compare("Газова ТЕЦ (spark)", c.css, p.css, "€/MWh", upGood = true)
                Compare("Лигнит преди гориво", c.lig, p.lig, "€/MWh", upGood = true)
            }
        }
        c.price?.takeIf { it.daily.size >= 2 }?.let { pr ->
            item {
                Tile(padding = 12.dp) {
                    SectionTitle("Цена по дни", "средна ден напред · €/MWh")
                    BarChart(pr.daily.map { it.second }, pr.daily.mapIndexed { i, d -> "${WK_DAYS.getOrElse(i) { "" }} ${w5(d.first)}" },
                        height = 150.dp, labelEvery = 1, unit = "€/MWh", average = pr.avg,
                        colorFor = { v -> if (pr.avg != null && v >= pr.avg) EColors.Coral else EColors.Mint })
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Stat("Връх", pr.max?.let { fmt0(it) } ?: "—", pr.maxDay?.let { w5(it) } ?: "")
                        Stat("Дъно", pr.min?.let { fmt0(it) } ?: "—", pr.minDay?.let { w5(it) } ?: "")
                        Stat("Под нулата", pr.neg.toString(), "× 15 мин.")
                    }
                }
            }
        }
        c.gen?.let { g ->
            item {
                Tile(padding = 12.dp) {
                    SectionTitle("Производство по източници", "${fmt0(g.totalMwh / 1000)} GWh · ${g.days} дни")
                    g.mix.sortedByDescending { it.share }.forEach { m ->
                        val prevShare = p.gen?.mix?.firstOrNull { it.key == m.key }?.share
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(m.label, color = EColors.Text, fontSize = 12.sp, fontFamily = Body, modifier = Modifier.width(96.dp))
                            Box(Modifier.weight(1f).height(14.dp).clip(RoundedCornerShape(3.dp)).background(EColors.Track)) {
                                Box(Modifier.fillMaxHeight().fillMaxWidth((m.share / 100).toFloat().coerceIn(0.01f, 1f))
                                    .clip(RoundedCornerShape(3.dp)).background(mixColor(m.key)))
                            }
                            Text("${fmt1(m.share)} %", color = EColors.Text, fontSize = 12.sp, fontFamily = Body, style = TNW,
                                textAlign = TextAlign.End, modifier = Modifier.width(56.dp))
                            Text(prevShare?.let { val d = m.share - it; (if (d >= 0) "+" else "−") + fmt1(abs(d)) } ?: "",
                                color = EColors.Muted, fontSize = 11.sp, fontFamily = Body, style = TNW, textAlign = TextAlign.End,
                                modifier = Modifier.width(44.dp))
                        }
                    }
                    Text("Последната колона: промяна в процентни пунктове спрямо предходната седмица.", color = EColors.Muted,
                        fontSize = 10.sp, fontFamily = Body, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        c.battery?.let { bt ->
            item {
                Tile(padding = 12.dp) {
                    SectionTitle("Батерия · сценарий", "1 MW / 2 MWh, ден напред")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Stat("1 цикъл/ден", fmt0(bt.rev1), "€", EColors.OnLime, EColors.Lime)
                        Stat("2 цикъла/ден", fmt0(bt.rev2), "€")
                        Stat("Най-добър ден", bt.best?.let { fmt0(it) } ?: "—", bt.bestDay?.let { w5(it) } ?: "")
                    }
                    Text("≈ ${fmt0(bt.rev1 / bt.days.coerceAtLeast(1) * 365 / 1000)} хил. €/MW годишно при такова темпо.",
                        color = EColors.Muted, fontSize = 11.sp, fontFamily = Body, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        item { Tile(padding = 12.dp) { SourceLine(w.src, b.end) } }
    }
}

@Composable
private fun Compare(name: String, cur: Double?, prev: Double?, unit: String, upGood: Boolean?, digits: Int = 1, points: Boolean = false) {
    if (cur == null) return
    val diff = if (prev == null) null else if (points) cur - prev else WeeklyLogic.pct(cur, prev)
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, color = EColors.Text, fontSize = 13.sp, fontFamily = Body, fontWeight = FontWeight.SemiBold)
            prev?.let { Text("предх. ${if (digits == 0) fmt0(it) else if (digits == 2) fmt2(it) else fmt1(it)} $unit", color = EColors.Muted, fontSize = 11.sp, fontFamily = Body) }
        }
        Num(if (digits == 0) fmt0(cur) else if (digits == 2) fmt2(cur) else fmt1(cur), 17.sp, EColors.Text, FontWeight.SemiBold)
        Text(" $unit", color = EColors.Muted, fontSize = 11.sp, fontFamily = Body)
        Spacer(Modifier.width(10.dp))
        val col: Color = when {
            diff == null || abs(diff) < 0.05 -> EColors.Muted
            upGood == null -> EColors.Sky
            (diff > 0) == upGood -> EColors.Mint
            else -> EColors.Coral
        }
        Text(diff?.let { (if (it >= 0) "▲ " else "▼ ") + fmt1(abs(it)) + if (points) " п.п." else " %" } ?: "—",
            color = col, fontSize = 12.sp, fontFamily = Body, fontWeight = FontWeight.Bold, style = TNW,
            textAlign = TextAlign.End, modifier = Modifier.width(74.dp))
    }
}
