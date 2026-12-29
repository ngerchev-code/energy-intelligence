package com.ngerchev.energy.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ngerchev.energy.logic.Carbon
import com.ngerchev.energy.logic.CarbonLogic
import com.ngerchev.energy.logic.SpreadDay
import kotlin.math.abs

private val CO2 = Color(0xFFFFC247)
private val TN = TextStyle(fontFeatureSettings = "tnum")
private fun d5(day: String) = "${day.substring(8, 10)}.${day.substring(5, 7)}"
private fun sgn(v: Double) = (if (v >= 0) "+" else "−") + fmt1(abs(v))

/** „CO₂ и спредове“: official EUA auction price and what is left for a gas and a lignite plant each day. */
@Composable
fun CarbonScreen(c: Carbon?, padding: PaddingValues) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    LazyColumn(contentPadding = screenPadding(padding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (c == null || c.eua.isEmpty()) {
            item { Notice("Очаква данни", "Сървърът сваля цените от търговете за квоти на EEX. Обновете след малко.") }
            return@LazyColumn
        }
        val (lastDay, lastPx) = c.lastEua!!
        item {
            Tile {
                SectionTitle("Цена на CO₂ · EU ETS", "официален търг EEX · €/t")
                Row(verticalAlignment = Alignment.Bottom) {
                    Num(fmt2(lastPx), 40.sp, CO2.onTheme())
                    Text("  €/tCO₂", color = EColors.Muted, fontSize = 14.sp, fontFamily = Body, modifier = Modifier.padding(bottom = 8.dp))
                    Spacer(Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(bottom = 6.dp)) {
                        Text("търг ${d5(lastDay)}", color = EColors.Text, fontSize = 12.sp, fontFamily = Body, fontWeight = FontWeight.Bold)
                        CarbonLogic.change(c.eua, 20)?.let {
                            Text("${if (it >= 0) "▲" else "▼"} ${fmt1(abs(it))}% за ~1 мес.", color = if (it >= 0) EColors.Coral else EColors.Mint,
                                fontSize = 11.sp, fontFamily = Body)
                        }
                    }
                }
                c.lastAuction?.let { Text(it, color = EColors.Muted, fontSize = 11.sp, fontFamily = Body) }
                Spacer(Modifier.height(10.dp))
                TrendChart(c.eua.takeLast(250), CO2.onTheme(), "€/t")
                val yr = c.eua.takeLast(250).map { it.second }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat("Мин. 12 м.", fmt1(yr.min()), "€")
                    Stat("Средно", fmt1(yr.average()), "€")
                    Stat("Макс. 12 м.", fmt1(yr.max()), "€")
                }
                SourceLine(c.euaSrc, lastDay)
            }
        }
        val days = c.days
        if (days.isEmpty()) {
            item { Notice("Спредовете очакват данни", "Нужни са цена на тока, газа и CO₂ за един и същи ден.") }
            return@LazyColumn
        }
        val last = days.last()
        item {
            Tile {
                SectionTitle("Колко остава на централите", "ден напред · ${d5(last.day)}")
                Text("Цена на тока минус горивото и квотите за CO₂, за 1 MWh произведен ток.", color = EColors.Muted,
                    fontSize = 12.sp, fontFamily = Body)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat("Ток BG", fmt1(last.power), "€/MWh")
                    Stat("Газ BGH", last.gas?.let { fmt1(it) } ?: "—", "€/MWh")
                    Stat("CO₂", fmt1(last.eua), "€/t")
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val css = last.css
                    Stat("Газова ТЕЦ", css?.let { sgn(it) } ?: "—", "€/MWh",
                        if (css == null) EColors.Text else EColors.OnLime, if (css == null) EColors.Tile else if (css >= 0) EColors.Mint else EColors.Coral)
                    Stat("Лигнит преди гориво", sgn(last.ligMargin), "€/MWh", EColors.OnLime, if (last.ligMargin >= 0) EColors.Lime else EColors.Coral)
                }
                Text("Лигнитна MWh плаща ${fmt1(last.co2Lig)} € за CO₂ – ${fmt0(last.co2Lig / last.power * 100)} % от цената на тока.",
                    color = EColors.Text, fontSize = 12.sp, fontFamily = Body, modifier = Modifier.padding(top = 8.dp))
                if (last.css == null) Text("Газовата борса няма цена за този ден.", color = EColors.Muted, fontSize = 11.sp, fontFamily = Body)
            }
        }
        item {
            Tile(padding = 12.dp) {
                SectionTitle("История по дни", "€/MWh")
                TabsBar(listOf("Газ (clean spark)", "Лигнит преди гориво", "CO₂ разход"), tab) { tab = it }
                Spacer(Modifier.height(10.dp))
                val win = days.takeLast(60)
                val sel: (SpreadDay) -> Double? = when (tab) { 0 -> { d -> d.css }; 1 -> { d -> d.ligMargin }; else -> { d -> d.co2Lig } }
                val pts = win.mapNotNull { d -> sel(d)?.let { d to it } }
                if (pts.size < 2) Text("Няма достатъчно дни с цена на газа.", color = EColors.Muted, fontSize = 12.sp, fontFamily = Body)
                else BarChart(pts.map { it.second }, pts.map { d5(it.first.day) }, height = 160.dp, labelEvery = 7, unit = "€/MWh",
                    average = pts.map { it.second }.average(),
                    colorFor = { v -> if (tab == 2) CO2.onTheme() else if (v >= 0) EColors.Mint else EColors.Coral })
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat("7 дни", CarbonLogic.avg(days, 7, sel)?.let { fmt1(it) } ?: "—", "€")
                    Stat("30 дни", CarbonLogic.avg(days, 30, sel)?.let { fmt1(it) } ?: "—", "€")
                    Stat("Дни < 0", pts.count { it.second < 0 }.toString(), "от ${pts.size}")
                }
            }
        }
        item {
            Tile(padding = 12.dp) {
                SectionTitle("Последни 14 дни")
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    listOf("ДЕН", "ТОК", "ГАЗ", "CO₂", "SPARK", "ЛИГНИТ").forEachIndexed { i, h ->
                        Text(h, color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, fontWeight = FontWeight.Bold,
                            textAlign = if (i == 0) TextAlign.Start else TextAlign.End, modifier = Modifier.weight(1f))
                    }
                }
                days.takeLast(14).reversed().forEach { d ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        @Composable fun cell(t: String, col: Color = EColors.Text, start: Boolean = false) =
                            Text(t, color = col, fontSize = 12.sp, fontFamily = Body, style = TN,
                                textAlign = if (start) TextAlign.Start else TextAlign.End, modifier = Modifier.weight(1f))
                        cell(d5(d.day), start = true)
                        cell(fmt0(d.power)); cell(d.gas?.let { fmt0(it) } ?: "—"); cell(fmt0(d.eua))
                        cell(d.css?.let { sgn(it) } ?: "—", d.css?.let { if (it >= 0) EColors.Mint else EColors.Coral } ?: EColors.Muted)
                        cell(sgn(d.ligMargin), if (d.ligMargin >= 0) EColors.Mint else EColors.Coral)
                    }
                }
            }
        }
        item {
            Tile(padding = 12.dp) {
                SectionTitle("Как е сметнато", "сценарий")
                listOf(
                    "Газ (clean spark) = ток − газ ÷ ${fmt0(c.etaGas * 100)} % КПД − CO₂ × ${fmt2(c.efGas)} t ÷ ${fmt0(c.etaGas * 100)} %.",
                    "Лигнит преди гориво = ток − CO₂ × ${fmt2(c.efLig)} t/MWh. Цената на лигнита от мините не е публична, затова горивото не е извадено.",
                    "Ток: средна цена ден напред за България (ENTSO-E). Газ: средно претеглена цена ден напред на Balkan Gas Hub. CO₂: последният търг на EEX до 7 дни назад.",
                    "Не са включени мрежови такси, акцизи, ремонти и балансиране. КПД и емисионните фактори са допускания, не измерени стойности.",
                ).forEach { Text("• $it", color = EColors.Text, fontSize = 12.sp, fontFamily = Body, modifier = Modifier.padding(vertical = 3.dp)) }
                SourceLine(c.spreadSrc, last.day)
            }
        }
    }
}
