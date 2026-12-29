package com.ngerchev.energy.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ngerchev.energy.data.GenUnit
import com.ngerchev.energy.logic.PowerMap
import com.ngerchev.energy.logic.PowerStats
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private val TNU = TextStyle(fontFeatureSettings = "tnum")
private val HM = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.of("Europe/Sofia"))
private val DHM = DateTimeFormatter.ofPattern("dd.MM HH:mm").withZone(ZoneId.of("Europe/Sofia"))

fun plantKindColor(kind: String): Color = when (kind) {
    "nuclear" -> Color(0xFFB79CFF); "lignite" -> Color(0xFFB08968); "coal" -> Color(0xFF8D8D8D)
    "gas" -> Color(0xFFFFB454); "pumped" -> Color(0xFF4FC3F7); "hydro" -> Color(0xFF2F9BFF); else -> Color(0xFF9FB3A8)
}

/** Shade of the plant colour per plant (several lignite plants must still be told apart in a stack). */
private fun plantShade(key: String, kind: String): Color {
    val base = plantKindColor(kind)
    val k = when (key) { "mi3" -> 0.78f; "mi1" -> 0.62f; "m3" -> 0.5f; "bd" -> 0.88f; "sestrimo" -> 0.8f; else -> 1f }
    return Color(base.red * k, base.green * k, base.blue * k, 1f)
}

/** Interactive analysis of the units: four views on the same 24 h and the same selected moment. */
@Composable
fun UnitsAnalysis(units: List<GenUnit>, times: List<ZonedDateTime>, idx: Int, onSeek: (Int) -> Unit) {
    var view by rememberSaveable { mutableStateOf(0) }
    Tile(padding = 12.dp) {
        SectionTitle("Анализ по блокове", "${units.size} блока ≥ 100 MW · ${DHM.format(times.first())} – ${DHM.format(times.last())}")
        TabsBar(listOf("Блокове", "Натрупано", "Топлинна карта", "Пускания"), view) { view = it }
        Spacer(Modifier.height(10.dp))
        when (view) {
            0 -> UnitBars(units, times, idx)
            1 -> StackChart(units, times, idx, onSeek)
            2 -> Heatmap(units, times, idx, onSeek)
            else -> Events(units)
        }
    }
}

/** Every unit: output now vs. its reference (installed or 24 h max), sparkline and energy of the period; grouped by plant. */
@Composable
private fun UnitBars(units: List<GenUnit>, times: List<ZonedDateTime>, idx: Int) {
    val t = times[idx.coerceIn(0, times.lastIndex)]
    var sortByMw by rememberSaveable { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("По централи", !sortByMw) { sortByMw = false }
        Chip("По мощност", sortByMw) { sortByMw = true }
    }
    Spacer(Modifier.height(6.dp))
    val rows = units.map { u -> u to (PowerMap.valueAt(u.points, t) ?: 0.0) }
    val groups: List<Pair<String?, List<Pair<GenUnit, Double>>>> = if (sortByMw) listOf(null to rows.sortedByDescending { it.second })
        else rows.groupBy { PowerMap.plantOf(it.first.name)?.name ?: "Други" }.toList()
            .sortedByDescending { g -> g.second.sumOf { it.second } }.map { (k, v) -> k to v.sortedBy { it.first.name } }
    groups.forEach { (plantName, list) ->
        if (plantName != null) {
            val p = PowerMap.plantOf(list.first().first.name)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(plantKindColor(p?.kind ?: "")))
                Spacer(Modifier.width(6.dp))
                Text(plantName.uppercase(), color = EColors.Text, fontSize = 11.sp, fontFamily = Body, fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${fmt0(list.sumOf { it.second })} MW", color = EColors.Lime, fontSize = 12.sp, fontFamily = Body, fontWeight = FontWeight.Bold, style = TNU)
            }
        }
        list.forEach { (u, mw) ->
            val p = PowerMap.plantOf(u.name)
            val (ref, installed) = PowerStats.reference(u)
            val frac by animateFloatAsState(if (ref > 0) (mw / ref).toFloat().coerceIn(0f, 1f) else 0f, tween(350), label = "u")
            val c = plantKindColor(p?.kind ?: "")
            Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { open = if (open == u.id) null else u.id }.padding(vertical = 5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (sortByMw) "${p?.name?.substringAfter(' ') ?: u.name} · ${PowerStats.unitLabel(u.name)}" else PowerStats.unitLabel(u.name),
                        color = EColors.Text, fontSize = 12.sp, fontFamily = Body, modifier = Modifier.width(if (sortByMw) 150.dp else 56.dp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Box(Modifier.weight(1f).height(12.dp).clip(RoundedCornerShape(3.dp)).background(EColors.Track)) {
                        Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(if (mw > 1) c else EColors.Track))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(if (mw > 1) fmt0(mw) else "спрян", color = if (mw > 1) EColors.Text else EColors.Muted, fontSize = 12.sp, fontFamily = Body,
                        fontWeight = FontWeight.Bold, style = TNU, textAlign = TextAlign.End, modifier = Modifier.width(48.dp))
                    Spark24(u, times, idx, c)
                }
                if (open == u.id) {
                    Column(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(6.dp)).background(EColors.Track.copy(alpha = 0.5f)).padding(8.dp)) {
                        KeyValue("Сега", "${fmt0(mw)} MW (${fmt0(frac * 100.0)} % от ${if (installed) "инсталираната" else "макс. за 24 ч."} ${fmt0(ref)} MW)")
                        KeyValue("Произведено за периода", "${fmt0(PowerStats.energyMwh(u))} MWh")
                        KeyValue("Мин / макс", "${fmt0(u.points.minOf { it.value })} / ${fmt0(u.points.maxOf { it.value })} MW")
                        KeyValue("Код ENTSO-E", u.id)
                        TrendChart(u.points.map { DHM.format(it.time) to it.value }, c, "MW", 100)
                    }
                }
            }
        }
    }
    Text("Лентата: текуща мощност спрямо инсталираната (ако е публикувана) или спрямо максимума за 24 ч. Докосни блок за подробности.",
        color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun Spark24(u: GenUnit, times: List<ZonedDateTime>, idx: Int, color: Color) {
    val vals = times.map { PowerMap.valueAt(u.points, it) ?: 0.0 }
    val max = (vals.maxOrNull() ?: 1.0).coerceAtLeast(1.0)
    Canvas(Modifier.padding(start = 8.dp).size(56.dp, 20.dp)) {
        val path = Path()
        vals.forEachIndexed { i, v ->
            val x = i * size.width / (vals.size - 1).coerceAtLeast(1); val y = (size.height - v / max * size.height).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(2f))
        val sx = idx * size.width / (vals.size - 1).coerceAtLeast(1)
        drawCircle(color, 3f, Offset(sx, (size.height - vals.getOrElse(idx) { 0.0 } / max * size.height).toFloat()))
    }
}

/** Stacked area of all plants over 24 h; drag across to move the moment for the whole screen. */
@Composable
private fun StackChart(units: List<GenUnit>, times: List<ZonedDateTime>, idx: Int, onSeek: (Int) -> Unit) {
    val stack = remember(units, times) { PowerStats.stack(units, times) }
    if (stack.isEmpty() || times.size < 2) return
    val totals = times.indices.map { i -> stack.sumOf { it.second[i] } }
    val max = (totals.maxOrNull() ?: 1.0).coerceAtLeast(1.0)
    val i = idx.coerceIn(0, times.lastIndex)
    Row(Modifier.fillMaxWidth()) {
        Text(DHM.format(times[i]), color = EColors.Muted, fontSize = 12.sp, fontFamily = Body, style = TNU, modifier = Modifier.weight(1f))
        Text("${fmt0(totals[i])} MW общо", color = EColors.Lime, fontSize = 13.sp, fontFamily = Body, fontWeight = FontWeight.Bold, style = TNU)
    }
    val line = EColors.Text
    Canvas(Modifier.fillMaxWidth().height(200.dp).padding(vertical = 8.dp)
        .pointerInput(times.size) { detectTapGestures { o -> onSeek((o.x / size.width * times.lastIndex).toInt().coerceIn(0, times.lastIndex)) } }
        .pointerInput(times.size) { detectDragGestures { ch, _ -> onSeek((ch.position.x / size.width * times.lastIndex).toInt().coerceIn(0, times.lastIndex)) } }) {
        val n = times.size
        fun x(k: Int) = k * size.width / (n - 1)
        fun y(v: Double) = (size.height - v / max * size.height).toFloat()
        val base = DoubleArray(n)
        stack.forEach { (p, vals) ->
            val path = Path()
            for (k in 0 until n) { val top = base[k] + vals[k]; if (k == 0) path.moveTo(x(k), y(top)) else path.lineTo(x(k), y(top)) }
            for (k in n - 1 downTo 0) path.lineTo(x(k), y(base[k]))
            path.close()
            drawPath(path, plantShade(p.key, p.kind).copy(alpha = 0.92f))
            for (k in 0 until n) base[k] += vals[k]
        }
        drawLine(line.copy(alpha = 0.7f), Offset(x(i), 0f), Offset(x(i), size.height), 2f)
    }
    Row(Modifier.fillMaxWidth()) {
        Text(HM.format(times.first()), color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, modifier = Modifier.weight(1f))
        Text("плъзни по графиката", color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
        Text(HM.format(times.last()), color = EColors.Muted, fontSize = 10.sp, fontFamily = Body)
    }
    Spacer(Modifier.height(6.dp))
    stack.forEach { (p, vals) ->
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(plantShade(p.key, p.kind)))
            Spacer(Modifier.width(8.dp))
            Text(p.name, color = EColors.Text, fontSize = 12.sp, fontFamily = Body, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${fmt0(vals[i])} MW", color = EColors.Text, fontSize = 12.sp, fontFamily = Body, fontWeight = FontWeight.Bold, style = TNU,
                modifier = Modifier.width(72.dp), textAlign = TextAlign.End)
            Text(if (totals[i] > 0) "${fmt0(vals[i] / totals[i] * 100)}%" else "—", color = EColors.Muted, fontSize = 11.sp, fontFamily = Body,
                style = TNU, modifier = Modifier.width(44.dp), textAlign = TextAlign.End)
        }
    }
}

/** Units × time: colour intensity = share of the unit's reference. Tap a cell to jump to that moment. */
@Composable
private fun Heatmap(units: List<GenUnit>, times: List<ZonedDateTime>, idx: Int, onSeek: (Int) -> Unit) {
    val ordered = remember(units) { units.sortedWith(compareBy({ PowerMap.plantOf(it.name)?.name ?: "Я" }, { it.name })) }
    val i = idx.coerceIn(0, times.lastIndex)
    val bg = EColors.Track; val sel = EColors.Text
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.width(92.dp)) {
            ordered.forEach { u ->
                Text("${PowerMap.plantOf(u.name)?.name?.substringAfter(' ')?.take(10) ?: u.name.take(10)} ${PowerStats.unitLabel(u.name)}",
                    color = EColors.Muted, fontSize = 8.sp, fontFamily = Body, maxLines = 1, modifier = Modifier.height(14.dp))
            }
        }
        Canvas(Modifier.weight(1f).height((ordered.size * 14).dp)
            .pointerInput(times.size) { detectTapGestures { o -> onSeek((o.x / size.width * times.lastIndex).toInt().coerceIn(0, times.lastIndex)) } }) {
            val cw = size.width / times.size; val rh = size.height / ordered.size.coerceAtLeast(1)
            ordered.forEachIndexed { r, u ->
                val (ref, _) = PowerStats.reference(u)
                val c = plantKindColor(PowerMap.plantOf(u.name)?.kind ?: "")
                times.forEachIndexed { k, t ->
                    val v = PowerMap.valueAt(u.points, t) ?: 0.0
                    val a = if (ref > 0) (v / ref).toFloat().coerceIn(0f, 1f) else 0f
                    drawRect(if (a < 0.02f) bg else c.copy(alpha = 0.15f + 0.85f * a), Offset(k * cw, r * rh), Size(cw + 0.5f, rh - 1.5f))
                }
            }
            drawLine(sel, Offset(i * cw + cw / 2, 0f), Offset(i * cw + cw / 2, size.height), 2f)
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Spacer(Modifier.width(92.dp))
        Text(HM.format(times.first()), color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, modifier = Modifier.weight(1f))
        Text(HM.format(times[i]), color = EColors.Text, fontSize = 11.sp, fontFamily = Body, fontWeight = FontWeight.Bold)
        Text(HM.format(times.last()), color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
    }
    Text("Колкото по-ярка клетката, толкова по-близо е блокът до пълна мощност. Сиво = спрян.", color = EColors.Muted, fontSize = 10.sp,
        fontFamily = Body, modifier = Modifier.padding(top = 6.dp))
}

/** Starts and stops of the units in the period. */
@Composable
private fun Events(units: List<GenUnit>) {
    val ev = remember(units) { PowerStats.events(units) }
    if (ev.isEmpty()) { BodyText("Няма пускания и спирания на блокове за периода.", EColors.Muted, 12); return }
    ev.take(30).forEach { e ->
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(DHM.format(e.time), color = EColors.Muted, fontSize = 11.sp, fontFamily = Body, style = TNU, modifier = Modifier.width(78.dp))
            Text(if (e.start) "▲ ПУСК" else "▼ СТОП", color = if (e.start) EColors.Lime else EColors.Coral, fontSize = 11.sp, fontFamily = Body,
                fontWeight = FontWeight.Bold, modifier = Modifier.width(64.dp))
            Text("${e.plant?.name ?: e.unit} · ${PowerStats.unitLabel(e.unit)}", color = EColors.Text, fontSize = 12.sp, fontFamily = Body,
                modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${fmt0(e.mw)} MW", color = EColors.Text, fontSize = 12.sp, fontFamily = Body, style = TNU)
        }
    }
}
