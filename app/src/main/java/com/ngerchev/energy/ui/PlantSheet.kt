package com.ngerchev.energy.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ngerchev.energy.data.GenUnit
import com.ngerchev.energy.data.MarketData
import com.ngerchev.energy.logic.Plant
import com.ngerchev.energy.logic.PlantFacts
import com.ngerchev.energy.logic.PowerMap
import com.ngerchev.energy.logic.PowerStats
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private val PS_T = DateTimeFormatter.ofPattern("dd.MM HH:mm").withZone(ZoneId.of("Europe/Sofia"))
private val PS_TN = TextStyle(fontFeatureSettings = "tnum")

/** Full-screen card of a power plant: live output, limits, units, 24 h, market value, technical facts and sources. */
@Composable
fun PlantSheet(plant: Plant, data: MarketData, times: List<ZonedDateTime>, idx: Int, onClose: () -> Unit) {
    val units = data.feed?.units.orEmpty().filter { PowerMap.plantOf(it.name) == plant }
    val info = PlantFacts.INFO[plant.key]
    val t = times[idx.coerceIn(0, times.lastIndex)]
    val now = units.sumOf { PowerMap.valueAt(it.points, t) ?: 0.0 }
    val color = plantKindColor(plant.kind)
    val series = times.map { tt -> tt to units.sumOf { PowerMap.valueAt(it.points, tt) ?: 0.0 } }
    val installedUnits = units.mapNotNull { it.installed }.takeIf { it.size == units.size && it.isNotEmpty() }?.sum()
    val cap = installedUnits ?: info?.capacityMw
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(EColors.Bg).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().background(EColors.Tile).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(color)); Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(plant.name.uppercase(), color = EColors.Text, fontSize = 14.sp, fontFamily = Body, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                    Text(info?.type ?: "Електроцентрала", color = EColors.Muted, fontSize = 11.sp, fontFamily = Body)
                }
                Text("✕", color = EColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(EColors.Track).clickable(role = Role.Button, onClick = onClose)
                        .padding(horizontal = 14.dp, vertical = 6.dp))
            }
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                data.units30?.let { u3 -> com.ngerchev.energy.logic.Units30Logic.plants(u3).firstOrNull { it.key == plant.key } }?.let { h ->
                    item { Column { SectionTitle("Последните ${h.daily.size} дни", "ENTSO-E · по блокове"); Plant30Card(h, startOpen = true) } }
                }
                // live
                item {
                    Tile {
                        Text("ПРОИЗВОДСТВО · ${PS_T.format(t)}", color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                        Row(verticalAlignment = Alignment.Bottom) {
                            Num(fmt0(now), 44.sp, EColors.Lime)
                            Text("  MW", color = EColors.Muted, fontSize = 16.sp, fontFamily = Body, modifier = Modifier.padding(bottom = 9.dp))
                            Spacer(Modifier.weight(1f))
                            Text("${units.count { (PowerMap.valueAt(it.points, t) ?: 0.0) > 1 }} от ${units.size} блока", color = EColors.Text,
                                fontSize = 13.sp, fontFamily = Body, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 10.dp))
                        }
                        if (cap != null && cap > 0) {
                            val f = (now / cap).toFloat().coerceIn(0f, 1f)
                            Row(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(4.dp)).background(EColors.Track)) {
                                Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(color))
                            }
                            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                                Text("натоварване ${fmt0(f * 100.0)} %", color = EColors.Text, fontSize = 12.sp, fontFamily = Body, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                Text("лимит ${fmt0(cap)} MW ${if (installedUnits != null) "(ENTSO-E)" else "(инсталирана)"}", color = EColors.Muted, fontSize = 11.sp, fontFamily = Body)
                            }
                            if (now > cap) Text("Производството е над обявената нетна мощност: ENTSO-E отчита реалното производство на генераторите " +
                                "(след повишаване на мощността или брутно).", color = EColors.Muted, fontSize = 10.sp, fontFamily = Body)
                        }
                    }
                }
                // 24 h
                item {
                    Tile(padding = 12.dp) {
                        SectionTitle("Последни 24 часа", "ENTSO-E · реално производство")
                        TrendChart(series.map { PS_T.format(it.first) to it.second }, color, "MW", 160)
                        val vals = series.map { it.second }
                        val energy = units.sumOf { PowerStats.energyMwh(it) }
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Stat("Произведено", fmt0(energy), "MWh")
                            Stat("Средно", fmt0(vals.average()), "MW")
                            Stat("Макс.", fmt0(vals.maxOrNull() ?: 0.0), "MW")
                        }
                    }
                }
                // market value
                item {
                    val mv = PlantFacts.marketValue(series, data.prices30d.map { it.time to it.eurMwh })
                    Tile(padding = 12.dp) {
                        SectionTitle("Пазарна стойност", "по цените ден напред за България · сценарий")
                        if (mv == null) BodyText("Няма цени за периода.", EColors.Muted, 12) else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Stat("Стойност", fmt0(mv.first / 1000), "хил. €", EColors.OnLime, EColors.Lime)
                                Stat("Средна цена", fmt1(mv.first / mv.second), "€/MWh")
                                Stat("Енергия", fmt0(mv.second), "MWh")
                            }
                            BodyText("Произведената енергия × цената ден напред за същия интервал. Не е реалният приход на централата: " +
                                "тя продава и по двустранни договори, а горивото, CO₂ и разходите не са извадени.", EColors.Muted, 11)
                        }
                    }
                }
                // units
                item {
                    Tile(padding = 12.dp) {
                        SectionTitle("Блокове", "${units.size} блока ≥ 100 MW")
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            listOf("БЛОК" to 1f, "СЕГА" to 0.9f, "МИН" to 0.8f, "МАКС" to 0.8f, "MWh" to 1f).forEachIndexed { i, (h, w) ->
                                Text(h, color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, fontWeight = FontWeight.Bold,
                                    textAlign = if (i == 0) TextAlign.Start else TextAlign.End, modifier = Modifier.weight(w))
                            }
                        }
                        units.sortedBy { PowerStats.unitLabel(it.name).filter { c -> c.isDigit() }.toIntOrNull() ?: 0 }.forEach { u ->
                            val v = PowerMap.valueAt(u.points, t) ?: 0.0
                            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                                Text(PowerStats.unitLabel(u.name), color = EColors.Text, fontSize = 13.sp, fontFamily = Body, modifier = Modifier.weight(1f))
                                Text(if (v > 1) fmt0(v) else "спрян", color = if (v > 1) EColors.Lime else EColors.Muted, fontSize = 13.sp, fontFamily = Body,
                                    fontWeight = FontWeight.Bold, style = PS_TN, textAlign = TextAlign.End, modifier = Modifier.weight(0.9f))
                                Text(fmt0(u.points.minOf { it.value }), color = EColors.Text, fontSize = 12.sp, fontFamily = Body, style = PS_TN, textAlign = TextAlign.End, modifier = Modifier.weight(0.8f))
                                Text(fmt0(u.points.maxOf { it.value }), color = EColors.Text, fontSize = 12.sp, fontFamily = Body, style = PS_TN, textAlign = TextAlign.End, modifier = Modifier.weight(0.8f))
                                Text(fmt0(PowerStats.energyMwh(u)), color = EColors.Text, fontSize = 12.sp, fontFamily = Body, style = PS_TN, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                            }
                        }
                        val ev = PowerStats.events(units)
                        if (ev.isNotEmpty()) {
                            Text("ПУСКАНИЯ И СПИРАНИЯ", color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp, modifier = Modifier.padding(top = 10.dp))
                            ev.take(10).forEach { e ->
                                Text("${PS_T.format(e.time)}  ${if (e.start) "▲ пуск" else "▼ стоп"}  ${PowerStats.unitLabel(e.unit)} · ${fmt0(e.mw)} MW",
                                    color = if (e.start) EColors.Lime else EColors.Coral, fontSize = 12.sp, fontFamily = Body, style = PS_TN)
                            }
                        }
                    }
                }
                // technical facts
                item {
                    Tile(padding = 12.dp) {
                        SectionTitle("Техническа информация", "публикувани данни")
                        KeyValue("Вид", info?.type ?: "не е обявено")
                        KeyValue("Гориво / ресурс", info?.fuel ?: "не е обявено")
                        KeyValue("Собственик / оператор", info?.owner ?: "не е обявено")
                        KeyValue("Инсталирана мощност", info?.capacityMw?.let { "${fmt0(it)} MW" } ?: "не е обявено")
                        KeyValue("Блокове", info?.unitsText ?: "${units.size} блока в ENTSO-E")
                        KeyValue("Въведена в експлоатация", info?.commissioned ?: "не е обявено")
                        KeyValue("Статус", info?.status ?: "не е обявено")
                        KeyValue("Координати", "${fmt2(plant.lat)}° с.ш., ${fmt2(plant.lon)}° и.д.")
                        units.forEach { u -> KeyValue("Код ENTSO-E · ${PowerStats.unitLabel(u.name)}", u.id) }
                    }
                }
                item {
                    Tile(padding = 12.dp) {
                        SectionTitle("Източници")
                        info?.sources?.forEach { (n, url) -> LinkText("$n ↗", url) }
                        LinkText("ENTSO-E Transparency · производство по блокове ↗", data.feed?.unitsMeta?.sourceUrl ?: "https://transparency.entsoe.eu")
                        LinkText("Карта в Google Maps ↗", "https://www.google.com/maps?q=${plant.lat},${plant.lon}")
                        BodyText("История: последните 24 ч., които ENTSO-E е публикувала (с няколко часа закъснение).", EColors.Muted, 11)
                    }
                }
            }
        }
    }
}
