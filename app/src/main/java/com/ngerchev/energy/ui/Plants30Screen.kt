package com.ngerchev.energy.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.ngerchev.energy.logic.Plant30
import com.ngerchev.energy.logic.PowerStats
import com.ngerchev.energy.logic.Units30
import com.ngerchev.energy.logic.Units30Logic

private val TNP = TextStyle(fontFeatureSettings = "tnum")
private fun p5(d: String) = if (d.length >= 10) "${d.substring(8, 10)}.${d.substring(5, 7)}" else d
private fun gwh(v: Double) = if (v >= 10_000) fmt0(v / 1000) else fmt1(v / 1000)
private fun meur(v: Double) = if (v >= 1_000_000) fmt1(v / 1_000_000) + " млн." else fmt0(v / 1000) + " хил."

/** „Централи · 30 дни“: every large plant over the last days, from ENTSO-E per-unit data. */
@Composable
fun Plants30Screen(u: Units30?, padding: PaddingValues, arb: com.ngerchev.energy.logic.Arbitrage? = null) {
    var win by rememberSaveable { mutableIntStateOf(30) }
    LazyColumn(contentPadding = screenPadding(padding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (u == null || u.days.isEmpty()) {
            item { Notice("Очаква данни", "Сървърът сваля по няколко дни наведнъж от ENTSO-E – историята се натрупва до 30 дни в рамките на деня.") }
            return@LazyColumn
        }
        val plants = Units30Logic.plants(u, win)
        val total = plants.sumOf { it.mwh }
        item {
            Tile {
                SectionTitle("Централи · история", "${p5(u.days.first())} – ${p5(u.days.last())} · ${u.days.size} дни")
                TabsBar(listOf("7 дни", "14 дни", "30 дни"), listOf(7, 14, 30).indexOf(win).coerceAtLeast(0)) { win = listOf(7, 14, 30)[it] }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat("Произведено", gwh(total), "GWh")
                    Stat("Блока", u.units.size.toString(), "≥ 100 MW")
                    plants.mapNotNull { it.rev }.takeIf { it.isNotEmpty() }?.let { Stat("Пазарна стойност", meur(it.sum()), "€") }
                }
                if (u.days.size < 30) Text("Историята се натрупва: ${u.days.size} от 30 дни.", color = EColors.Muted, fontSize = 11.sp,
                    fontFamily = Body, modifier = Modifier.padding(top = 6.dp))
            }
        }
        val window = u.days.takeLast(win).toSet()
        val base = arb?.history?.filter { it.day in window }?.map { it.avg }?.takeIf { it.isNotEmpty() }?.average()
        item { CaptureCompare(plants, base, win) }
        items(plants, key = { it.key }) { p -> Plant30Card(p, share = if (total > 0) p.mwh / total * 100 else 0.0) }
        item {
            Tile(padding = 12.dp) {
                Text("Коефициент на използване = произведено ÷ (мощност × часове); мощността е обявената за централата (картата на централата посочва източника). „Спрян блок-ден“ = блок под 1 MWh за денонощието. " +
                    "Пазарна стойност = произведеното × цената ден напред – не е действителният приход на централата.",
                    color = EColors.Muted, fontSize = 11.sp, fontFamily = Body)
                SourceLine(u.src, u.days.lastOrNull())
            }
        }
    }
}

/** A plant's history card; tap to see the units. Also used inside the plant sheet. */
@Composable
fun Plant30Card(p: Plant30, share: Double? = null, startOpen: Boolean = false) {
    var open by remember { mutableStateOf(startOpen) }
    val color = plantKindColor(p.kind)
    Tile(padding = 12.dp) {
        Column(Modifier.animateContentSize().clickable(role = Role.Button) { open = !open }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(color)); Spacer(Modifier.width(8.dp))
                Text(p.name, color = EColors.Text, fontSize = 14.sp, fontFamily = Body, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
                Num(gwh(p.mwh), 17.sp, EColors.Text, FontWeight.SemiBold)
                Text(" GWh", color = EColors.Muted, fontSize = 11.sp, fontFamily = Body)
            }
            Row(Modifier.padding(top = 4.dp)) {
                listOfNotNull(
                    p.capacityFactor?.let { "използване ${fmt0(it)} %" },
                    share?.let { "дял ${fmt1(it)} %" },
                    "спрени ${p.stoppedUnitDays}/${p.unitDays} блок-дни",
                    "пускания ${p.starts}",
                ).joinToString(" · ").let { Text(it, color = EColors.Muted, fontSize = 11.sp, fontFamily = Body) }
            }
            if (p.rev != null) Text("Пазарна стойност ${meur(p.rev)} € · ${p.capture?.let { fmt0(it) } ?: "—"} €/MWh средно",
                color = EColors.Text, fontSize = 12.sp, fontFamily = Body, modifier = Modifier.padding(top = 2.dp))
            Spacer(Modifier.height(8.dp))
            BarChart(p.daily.map { it.second / 1000 }, p.daily.map { p5(it.first) }, height = if (open) 140.dp else 56.dp,
                labelEvery = if (open) 7 else 100, unit = "GWh", colorFor = { color })
            if (open) {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    listOf("БЛОК" to 1.4f, "MW" to 0.8f, "GWh" to 0.9f, "ИЗП. %" to 0.9f, "СПРЯН" to 0.8f, "ПУСК." to 0.7f).forEachIndexed { i, (h, w) ->
                        Text(h, color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, fontWeight = FontWeight.Bold,
                            textAlign = if (i == 0) TextAlign.Start else TextAlign.End, modifier = Modifier.weight(w))
                    }
                }
                p.units.sortedBy { it.name }.forEach { un ->
                    val mwh = un.days.sumOf { it.mwh }
                    val cf = un.installed?.takeIf { it > 0 && un.days.isNotEmpty() }?.let { mwh / (it * 24 * un.days.size) * 100 }
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(PowerStats.unitLabel(un.name), color = EColors.Text, fontSize = 12.sp, fontFamily = Body, modifier = Modifier.weight(1.4f), maxLines = 1)
                        listOf((un.installed?.let { fmt0(it) } ?: "—") to 0.8f, gwh(mwh) to 0.9f, (cf?.let { fmt0(it) } ?: "—") to 0.9f,
                            un.days.count { it.mwh < 1 }.toString() to 0.8f, un.days.sumOf { it.starts }.toString() to 0.7f).forEach { (v, w) ->
                            Text(v, color = EColors.Text, fontSize = 12.sp, fontFamily = Body, style = TNP, textAlign = TextAlign.End, modifier = Modifier.weight(w))
                        }
                    }
                }
                Text("Стойностите в таблицата са за целия наличен период (до 30 дни).", color = EColors.Muted, fontSize = 10.sp, fontFamily = Body)
            } else Text("Докосни за блоковете", color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** Which plants sold their MWh dearest: day-ahead value per MWh against the plain daily average price. */
@Composable
private fun CaptureCompare(plants: List<Plant30>, base: Double?, win: Int) {
    val list = plants.filter { it.capture != null && it.mwh > 100 }.sortedByDescending { it.capture }
    if (list.isEmpty()) return
    val hi = (list.maxOf { it.capture!! }).coerceAtLeast(base ?: 0.0) * 1.05
    Tile(padding = 12.dp) {
        SectionTitle("Стойност на MWh", "$win дни · €/MWh по цените ден напред")
        Text("Колко е струвал средно един произведен MWh – по-високо = централата работи в скъпите часове.",
            color = EColors.Muted, fontSize = 11.sp, fontFamily = Body)
        Spacer(Modifier.height(8.dp))
        list.forEach { p ->
            val v = p.capture!!
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(p.name.removePrefix("ТЕЦ ").removePrefix("АЕЦ ").removePrefix("ПАВЕЦ ").removePrefix("ВЕЦ "), color = EColors.Text,
                    fontSize = 12.sp, fontFamily = Body, maxLines = 1, modifier = Modifier.width(112.dp))
                Box(Modifier.weight(1f).height(16.dp)) {
                    Box(Modifier.fillMaxWidth().height(16.dp).clip(RoundedCornerShape(3.dp)).background(EColors.Track))
                    Box(Modifier.fillMaxWidth((v / hi).toFloat().coerceIn(0.02f, 1f)).height(16.dp).clip(RoundedCornerShape(3.dp))
                        .background(plantKindColor(p.kind)))
                    if (base != null) Box(Modifier.fillMaxWidth((base / hi).toFloat().coerceIn(0f, 1f)).height(16.dp)) {
                        Box(Modifier.align(Alignment.CenterEnd).width(2.dp).height(16.dp).background(EColors.Text))
                    }
                }
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(70.dp)) {
                    Text(fmt0(v), color = EColors.Text, fontSize = 12.sp, fontFamily = Body, fontWeight = FontWeight.Bold, style = TNP)
                    if (base != null && base > 0) Text("${fmt0(v / base * 100)} %", color = if (v >= base) EColors.Mint else EColors.Coral,
                        fontSize = 10.sp, fontFamily = Body, style = TNP)
                }
            }
        }
        if (base != null) Text("Бялата черта: средна дневна цена ден напред ${fmt0(base)} €/MWh. % = стойност ÷ средна цена (capture ratio).",
            color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, modifier = Modifier.padding(top = 6.dp))
    }
}
