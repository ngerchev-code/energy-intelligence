package com.ngerchev.energy.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ngerchev.energy.logic.Arbitrage
import com.ngerchev.energy.logic.ArbDay
import com.ngerchev.energy.logic.ArbLogic

private val TNA = TextStyle(fontFeatureSettings = "tnum")
private val ARB_MONTHS = listOf("яну", "фев", "мар", "апр", "май", "юни", "юли", "авг", "сеп", "окт", "ное", "дек")
private fun ad5(day: String) = "${day.substring(8, 10)}.${day.substring(5, 7)}"
private fun amon(m: String) = "${ARB_MONTHS[(m.substring(5, 7).toIntOrNull() ?: 1) - 1]} ${m.take(4)}"

/** „Батерия · арбитраж“: what a 1 MW / 2 MWh battery would earn each day on the BG day-ahead market (scenario). */
@Composable
fun ArbScreen(b: Arbitrage?, padding: PaddingValues) {
    var cycles by rememberSaveable { mutableIntStateOf(0) }
    LazyColumn(contentPadding = screenPadding(padding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (b == null || b.history.isEmpty()) {
            item { Notice("Очаква данни", "Сървърът изчислява сценария от цените ден напред. Обновете след малко.") }
            return@LazyColumn
        }
        val two = cycles == 1
        fun rev(d: ArbDay) = if (two) d.rev2 else d.rev1
        val hist = b.history
        val last = hist.last()
        item {
            Tile {
                SectionTitle("Батерия · арбитраж", "${fmt0(b.powerMw)} MW / ${fmt0(b.energyMwh)} MWh · ден напред · България")
                TabsBar(listOf("1 цикъл/ден", "2 цикъла/ден"), cycles) { cycles = it }
                Spacer(Modifier.height(10.dp))
                Text("ПОСЛЕДЕН ПЪЛЕН ДЕН · ${ad5(last.day)}", color = EColors.Muted, fontSize = 10.sp, fontFamily = Body,
                    fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                Row(verticalAlignment = Alignment.Bottom) {
                    Num(fmt0(rev(last)), 40.sp, EColors.Lime)
                    Text("  €", color = EColors.Muted, fontSize = 16.sp, fontFamily = Body, modifier = Modifier.padding(bottom = 8.dp))
                    Spacer(Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(bottom = 6.dp)) {
                        Text("${fmt0(ArbLogic.perMwhDay(rev(last), b.energyMwh))} €/MWh·ден", color = EColors.Text, fontSize = 12.sp,
                            fontFamily = Body, fontWeight = FontWeight.Bold, style = TNA)
                        Text("спред ${fmt0(last.spread)} €/MWh", color = EColors.Muted, fontSize = 11.sp, fontFamily = Body, style = TNA)
                    }
                }
                ArbWindow("ЗАРЕЖДАНЕ", last.charge, EColors.Mint)
                ArbWindow("РАЗРЕЖДАНЕ", last.discharge, EColors.Coral)
                if (last.negQuarters > 0) Text("Отрицателни цени: ${last.negQuarters} × 15 мин. – батерията получава пари да зарежда.",
                    color = EColors.Mint, fontSize = 11.sp, fontFamily = Body)
            }
        }
        b.tomorrow?.let { t ->
            item {
                Tile(color = EColors.Track, padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("УТРЕ · ${ad5(t.day)}", color = EColors.Lime, fontSize = 11.sp, fontFamily = Body, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                            Text("цените ден напред вече са публикувани", color = EColors.Muted, fontSize = 11.sp, fontFamily = Body)
                        }
                        Num(fmt0(rev(t)), 26.sp, EColors.Lime)
                        Text(" €", color = EColors.Muted, fontSize = 13.sp, fontFamily = Body)
                    }
                    ArbWindow("ЗАРЕЖДАНЕ", t.charge, EColors.Mint)
                    ArbWindow("РАЗРЕЖДАНЕ", t.discharge, EColors.Coral)
                }
            }
        }
        b.summary?.let { s ->
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat("Този месец", fmt0(s.month), "€ · ${s.monthDays} дни")
                    Stat("30 дни", fmt0(if (two) s.last30Two else s.last30), "€")
                    val yearly = (if (two) s.last365Two else s.last365) / s.last365Days.coerceAtLeast(1) * 365
                    Stat("Годишно", fmt0(yearly / 1000), "хил. €/MW", EColors.OnLime, EColors.Lime)
                }
                if (s.last365Days < 365) Text("„Годишно“ е пресметнато от ${s.last365Days} дни история – натрупва се до 365.",
                    color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, modifier = Modifier.padding(top = 4.dp))
            }
        }
        item { ArbBars(hist.takeLast(60), two) }
        item {
            Tile(padding = 12.dp) {
                SectionTitle("По месеци", if (two) "2 цикъла/ден" else "1 цикъл/ден")
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    listOf("МЕСЕЦ" to 1.3f, "ДНИ" to 0.6f, "ПРИХОД €" to 1f, "€/ДЕН" to 1f).forEachIndexed { i, (h, w) ->
                        Text(h, color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, fontWeight = FontWeight.Bold,
                            textAlign = if (i == 0) TextAlign.Start else TextAlign.End, modifier = Modifier.weight(w))
                    }
                }
                ArbLogic.months(hist).take(13).forEach { (m, r, n) ->
                    val v = if (two) r.second else r.first
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                        Text(amon(m), color = EColors.Text, fontSize = 13.sp, fontFamily = Body, modifier = Modifier.weight(1.3f))
                        Text("$n", color = EColors.Muted, fontSize = 13.sp, fontFamily = Body, style = TNA, textAlign = TextAlign.End, modifier = Modifier.weight(0.6f))
                        Text(fmt0(v), color = EColors.Lime, fontSize = 13.sp, fontFamily = Body, fontWeight = FontWeight.Bold, style = TNA,
                            textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                        Text(fmt0(v / n), color = EColors.Text, fontSize = 13.sp, fontFamily = Body, style = TNA, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        item {
            Tile(padding = 12.dp) {
                SectionTitle("Как се смята", "сценарий, не реален приход")
                BodyText("Всеки ден приложението намира най-добрия график за зареждане и разреждане по реалните 15-минутни цени " +
                    "ден напред за България (те са известни предния ден). Батерия ${fmt0(b.powerMw)} MW / ${fmt0(b.energyMwh)} MWh, " +
                    "КПД ${fmt0(b.rte * 100)} % за пълен цикъл, започва и завършва деня празна.", EColors.Text, 12)
                BodyText("Не са включени: мрежови такси, балансиране, вътрешнодневен пазар и резерви (допълнителен приход), " +
                    "деградация и данъци. Затова числото е горна граница за арбитража на пазара ден напред.", EColors.Muted, 11)
                SourceLine(b.src, ad5(last.day))
            }
        }
    }
}

@Composable
private fun ArbWindow(label: String, text: String?, color: androidx.compose.ui.graphics.Color) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(3.dp).height(14.dp).background(color))
        Spacer(Modifier.width(8.dp))
        Text(label, color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp,
            modifier = Modifier.width(96.dp))
        Text(text ?: "без цикъл (няма изгодна разлика)", color = EColors.Text, fontSize = 13.sp, fontFamily = Body, style = TNA)
    }
}

/** Daily revenue bars; tap a bar for that day. */
@Composable
private fun ArbBars(days: List<ArbDay>, two: Boolean) {
    if (days.isEmpty()) return
    var sel by remember(days) { mutableIntStateOf(days.lastIndex) }
    val vals = days.map { if (two) it.rev2 else it.rev1 }
    val max = (vals.maxOrNull() ?: 1.0).coerceAtLeast(1.0)
    val avg = vals.average()
    val lime = EColors.Lime; val dim = EColors.Lime.copy(alpha = 0.35f); val line = EColors.Text.copy(alpha = 0.4f)
    Tile(padding = 12.dp) {
        SectionTitle("Приход по дни", "последните ${days.size} дни · средно ${fmt0(avg)} €/ден")
        val d = days[sel.coerceIn(0, days.lastIndex)]
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Text(ad5(d.day), color = EColors.Muted, fontSize = 12.sp, fontFamily = Body, style = TNA, modifier = Modifier.weight(1f))
            Text("${fmt0(if (two) d.rev2 else d.rev1)} € · спред ${fmt0(d.spread)} · ср. ${fmt0(d.avg)} €/MWh", color = EColors.Text,
                fontSize = 12.sp, fontFamily = Body, fontWeight = FontWeight.Bold, style = TNA)
        }
        Canvas(Modifier.fillMaxWidth().height(150.dp).padding(vertical = 8.dp).pointerInput(days) {
            detectTapGestures { o -> sel = (o.x / size.width * days.size).toInt().coerceIn(0, days.lastIndex) }
        }) {
            val w = size.width / days.size
            vals.forEachIndexed { i, v ->
                val h = (v / max * size.height).toFloat()
                drawRect(if (i == sel) lime else dim, Offset(i * w + w * 0.15f, size.height - h), Size(w * 0.7f, h))
            }
            val ya = (size.height - avg / max * size.height).toFloat()
            drawLine(line, Offset(0f, ya), Offset(size.width, ya), 1.5f,
                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
        }
        Row(Modifier.fillMaxWidth()) {
            Text(ad5(days.first().day), color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, modifier = Modifier.weight(1f))
            Text("- - средно", color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
            Text(ad5(days.last().day), color = EColors.Muted, fontSize = 10.sp, fontFamily = Body)
        }
        ArbWindow("ЗАРЕЖДАНЕ", d.charge, EColors.Mint)
        ArbWindow("РАЗРЕЖДАНЕ", d.discharge, EColors.Coral)
    }
}
