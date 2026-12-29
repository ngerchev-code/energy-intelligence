package com.ngerchev.energy.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ngerchev.energy.logic.Commodities
import com.ngerchev.energy.logic.CommodityLogic
import com.ngerchev.energy.logic.GasDay
import com.ngerchev.energy.logic.Series
import com.ngerchev.energy.logic.Ships
import com.ngerchev.energy.logic.Src
import java.time.LocalDate
import kotlin.math.abs

private enum class Dir(val label: String) {
    OVERVIEW("Табло"), OIL("Петрол"), FUELS("Горива BG"), GAS("Газ · борса"), COAL("Въглища"),
    METALS("Метали"), SHIPS("Кораби")
}

private val TNUM = TextStyle(fontFeatureSettings = "tnum")
private val UP get() = EColors.Coral   // price up = dearer
private val DOWN get() = EColors.Mint

/** „Енергиен бизнес“ – terminal board: quotes, details with period, exchange trades, flows; every number with its source. */
@Composable
fun BusinessScreen(c: Commodities?, ships: Ships?, padding: PaddingValues, go: (Screen) -> Unit) {
    var dir by rememberSaveable { mutableIntStateOf(0) }
    Column {
        TabsBar(Dir.entries.map { it.label }, dir) { i -> if (Dir.entries[i] == Dir.SHIPS) go(Screen.SHIPS) else dir = i }
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = padding.calculateBottomPadding() + 80.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (c == null) {
                item { Notice("Очаква данни", "Сървърът още не е публикувал данните за суровините. Обновете след малко.") }
                return@LazyColumn
            }
            when (Dir.entries[dir]) {
                Dir.OVERVIEW -> item { Overview(c, ships) { dir = it.ordinal } }
                Dir.OIL -> item { Oil(c) }
                Dir.FUELS -> item { Fuels(c) }
                Dir.GAS -> item { Gas(c) }
                Dir.COAL -> item { Group(c, "coal", "Въглища", COAL_NOTE) }
                Dir.METALS -> item { Group(c, "metals", "Метали", STEEL_NOTE, extra = "chem") }
                Dir.SHIPS -> Unit
            }
            if (c.errors.isNotEmpty()) item {
                Text("Неуспешно последно изтегляне: ${c.errors.keys.joinToString()} – показани са последните успешни данни.",
                    color = EColors.Muted, fontSize = 11.sp, fontFamily = Body)
            }
        }
    }
}

// ------------------------------------------------------------------ building blocks

/** Flat scrollable tab bar with a lime underline, like the dock. */
@Composable
fun TabsBar(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Box(Modifier.fillMaxWidth()) {
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(1.dp).background(EColors.Line))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp)) {
            labels.forEachIndexed { i, l ->
                val on = i == selected
                Column(Modifier.clickable(role = Role.Tab) { onSelect(i) }.padding(horizontal = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(l.uppercase(), color = if (on) EColors.Text else EColors.Muted, fontSize = 12.sp, fontFamily = Body,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold, letterSpacing = 0.8.sp,
                        modifier = Modifier.padding(vertical = 10.dp))
                    Box(Modifier.width(28.dp).height(2.dp).background(if (on) EColors.Lime else Color.Transparent))
                }
            }
        }
    }
}

private fun fmtV(v: Double): String = when {
    abs(v) >= 1000 -> fmt0(v)
    abs(v) >= 10 -> fmt1(v)
    else -> fmt2(v)
}

private val monthsBg = listOf("яну", "фев", "мар", "апр", "май", "юни", "юли", "авг", "сеп", "окт", "ное", "дек")

private fun dateBg(d: String): String = when (d.length) {
    10 -> "${d.substring(8, 10)}.${d.substring(5, 7)}.${d.substring(2, 4)}"
    7 -> "${monthsBg[(d.substring(5, 7).toIntOrNull() ?: 1) - 1]} ${d.substring(0, 4)}"
    else -> d
}

/** Signed change badge: ▲ coral (dearer), ▼ mint (cheaper). */
@Composable
private fun Delta(pct: Double?, small: Boolean = false) {
    if (pct == null) { Text("—", color = EColors.Muted, fontSize = 12.sp, fontFamily = Body); return }
    val c = if (pct >= 0) UP else DOWN
    Text("${if (pct >= 0) "▲" else "▼"} ${fmt1(abs(pct))}%", color = c, fontSize = if (small) 11.sp else 12.sp,
        fontFamily = Body, fontWeight = FontWeight.Bold, style = TNUM,
        modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(c.copy(alpha = 0.14f)).padding(horizontal = 6.dp, vertical = 2.dp))
}

@Composable
private fun Spark(values: List<Double>, color: Color, w: Dp = 60.dp, h: Dp = 24.dp) {
    if (values.size < 2) { Spacer(Modifier.width(w)); return }
    val lo = values.min(); val span = (values.max() - lo).takeIf { it > 1e-9 } ?: 1.0
    Canvas(Modifier.size(w, h)) {
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = i * size.width / (values.size - 1); val y = (size.height - (v - lo) / span * size.height).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(width = 2.5f))
        drawCircle(color, 3.5f, Offset(size.width, (size.height - (values.last() - lo) / span * size.height).toFloat()))
    }
}

/** One row of a quote board: name/date · sparkline · value/change. */
@Composable
private fun QuoteRow(name: String, sub: String, value: String, unit: String, change: Double?, spark: List<Double>, onClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(role = Role.Button, onClick = onClick) else it }
        .padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, color = EColors.Text, fontSize = 14.sp, fontFamily = Body, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, color = EColors.Muted, fontSize = 11.sp, fontFamily = Body, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TNUM)
        }
        Spark(spark, if ((change ?: 0.0) >= 0) UP else DOWN)
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(96.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Num(value, 16.sp, EColors.Text, FontWeight.Bold)
                Text(" $unit", color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, modifier = Modifier.padding(bottom = 2.dp))
            }
            Spacer(Modifier.height(2.dp))
            Delta(change, small = true)
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(EColors.Line.copy(alpha = 0.6f)))
}

@Composable
private fun SeriesRow(s: Series, back: Int, onClick: (() -> Unit)? = null) {
    val l = s.last ?: return
    QuoteRow(s.name, dateBg(l.first), fmtV(l.second), s.unit, CommodityLogic.change(s.points, back), s.values.takeLast(30), onClick)
}

/** Collapsible source footer: one line closed; note, retrieval time, licence and link when open. */
@Composable
fun SourceLine(s: Src?, asOf: String? = null) {
    if (s == null) return
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { open = !open }, verticalAlignment = Alignment.CenterVertically) {
            Badge(when (s.kind) { "measured" -> "ИЗМЕРЕНО"; "history" -> "ИСТОРИЯ"; else -> s.kind.uppercase() },
                if (s.kind == "measured") EColors.Mint else EColors.Sky)
            Spacer(Modifier.width(8.dp))
            Text(listOfNotNull(s.source, asOf).joinToString(" · "), color = EColors.Muted, fontSize = 11.sp, fontFamily = Body,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(if (open) "▴" else "▾", color = EColors.Muted, fontSize = 12.sp)
        }
        if (open) {
            s.note?.let { BodyText(it, EColors.Muted, 11) }
            if (s.retrievedAt.length >= 16) Text("Изтеглено: ${s.retrievedAt.take(16).replace('T', ' ')} UTC", color = EColors.Muted,
                fontSize = 11.sp, fontFamily = Body)
            s.license?.let { Text("Лиценз: $it", color = EColors.Muted, fontSize = 11.sp, fontFamily = Body) }
            if (s.url.isNotBlank()) LinkText("Отвори източника ↗", s.url)
        }
    }
}

/** Big quote + chart + period selector + where the price sits in the period's range. */
@Composable
private fun Hero(title: String, sub: String, unit: String, points: List<Pair<String, Double>>, back: Int, backLabel: String,
                 daily: Boolean, color: Color = EColors.Lime, src: Src? = null, extra: @Composable () -> Unit = {}) {
    val periods = if (daily) listOf("1М" to 22, "3М" to 66, "6М" to 130, "1Г" to 260, "ВСИЧКО" to 0)
                  else listOf("1Г" to 12, "2Г" to 24, "ВСИЧКО" to 0)
    var per by rememberSaveable(title) { mutableIntStateOf(if (daily) 1 else 0) }
    val shown = periods[per.coerceIn(0, periods.lastIndex)].second.let { n -> if (n == 0) points else points.takeLast(n) }
    Tile {
        SectionTitle(title, sub)
        val last = points.lastOrNull()
        if (last == null || shown.isEmpty()) { BodyText("Очаква данни", EColors.Muted); return@Tile }
        Row(verticalAlignment = Alignment.Bottom) {
            Num(fmtV(last.second), 34.sp, color)
            Text("  $unit", color = EColors.Muted, fontSize = 13.sp, fontFamily = Body, modifier = Modifier.padding(bottom = 7.dp))
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(bottom = 4.dp)) {
                Delta(CommodityLogic.change(points, back))
                Text(backLabel, color = EColors.Muted, fontSize = 10.sp, fontFamily = Body)
            }
        }
        val age = if (last.first.length == 10) CommodityLogic.ageDays(last.first, LocalDate.now())?.takeIf { it > 1 } else null
        Text("към ${dateBg(last.first)}" + (age?.let { " · преди $it дни" } ?: ""), color = EColors.Muted, fontSize = 11.sp,
            fontFamily = Body, style = TNUM)
        extra()
        Spacer(Modifier.height(10.dp))
        TrendChart(shown, color, unit)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            periods.forEachIndexed { i, (l, _) ->
                val on = i == per
                Text(l, color = if (on) EColors.OnLime else EColors.Muted, fontSize = 11.sp, fontFamily = Body, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(5.dp)).background(if (on) EColors.Lime else EColors.Track)
                        .clickable(role = Role.Button) { per = i }.padding(vertical = 6.dp))
            }
        }
        RangeBar(shown.minOf { it.second }, shown.maxOf { it.second }, last.second)
        SourceLine(src, dateBg(last.first))
    }
}

/** Where the last value sits between the period's min and max. */
@Composable
private fun RangeBar(lo: Double, hi: Double, v: Double) {
    val f = if (hi - lo > 1e-9) ((v - lo) / (hi - lo)).toFloat().coerceIn(0.02f, 1f) else 0.5f
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text("мин ${fmtV(lo)}", color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, style = TNUM, modifier = Modifier.weight(1f))
            Text("ДИАПАЗОН НА ПЕРИОДА", color = EColors.Muted, fontSize = 9.sp, fontFamily = Body, letterSpacing = 0.6.sp,
                modifier = Modifier.weight(1.4f), textAlign = TextAlign.Center)
            Text("макс ${fmtV(hi)}", color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, style = TNUM,
                modifier = Modifier.weight(1f), textAlign = TextAlign.End)
        }
        Box(Modifier.fillMaxWidth().padding(top = 4.dp).height(6.dp).clip(RoundedCornerShape(3.dp))
            .background(Brush.horizontalGradient(listOf(DOWN.copy(alpha = 0.6f), EColors.Track, UP.copy(alpha = 0.6f))))) {
            Box(Modifier.fillMaxWidth(f).fillMaxHeight()) {
                Box(Modifier.align(Alignment.CenterEnd).width(3.dp).fillMaxHeight().background(EColors.Text))
            }
        }
    }
}

/** Line + area chart; tap shows that day's value. */
@Composable
fun TrendChart(points: List<Pair<String, Double>>, color: Color, unit: String, height: Int = 150) {
    if (points.size < 2) return
    var sel by remember(points) { mutableIntStateOf(points.lastIndex) }
    val lo = points.minOf { it.second }; val hi = points.maxOf { it.second }
    val span = (hi - lo).takeIf { it > 1e-9 } ?: 1.0
    val grid = EColors.Line; val text = EColors.Text; val bg = EColors.Tile
    val p = points[sel.coerceIn(0, points.lastIndex)]
    Row(Modifier.fillMaxWidth()) {
        Text(dateBg(p.first), color = EColors.Muted, fontSize = 11.sp, fontFamily = Body, style = TNUM, modifier = Modifier.weight(1f))
        Text("${fmtV(p.second)} $unit", color = EColors.Text, fontSize = 11.sp, fontFamily = Body, fontWeight = FontWeight.Bold, style = TNUM)
    }
    Row(Modifier.fillMaxWidth()) {
    Column(Modifier.width(36.dp).height(height.dp).padding(vertical = 6.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Text(fmtV(hi), color = EColors.Muted, fontSize = 9.sp, fontFamily = Body, style = TNUM)
        Text(fmtV((hi + lo) / 2), color = EColors.Muted, fontSize = 9.sp, fontFamily = Body, style = TNUM)
        Text(fmtV(lo), color = EColors.Muted, fontSize = 9.sp, fontFamily = Body, style = TNUM)
    }
    Canvas(Modifier.weight(1f).height(height.dp).padding(vertical = 6.dp).pointerInput(points) {
        detectTapGestures { o -> sel = (o.x / size.width * (points.size - 1) + 0.5f).toInt().coerceIn(0, points.lastIndex) }
    }) {
        val n = points.size
        fun x(i: Int) = i * size.width / (n - 1)
        fun y(v: Double) = (size.height - ((v - lo) / span * size.height * 0.92) - size.height * 0.04).toFloat()
        for (k in 0..3) {
            val yy = size.height * k / 3f
            drawLine(grid, Offset(0f, yy), Offset(size.width, yy), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 7f)))
        }
        val line = Path(); val area = Path()
        points.forEachIndexed { i, (_, v) ->
            if (i == 0) { line.moveTo(x(i), y(v)); area.moveTo(x(i), size.height); area.lineTo(x(i), y(v)) }
            else { line.lineTo(x(i), y(v)); area.lineTo(x(i), y(v)) }
        }
        area.lineTo(x(n - 1), size.height); area.close()
        drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.28f), color.copy(alpha = 0f))))
        drawPath(line, color, style = Stroke(width = 2.2.dp.toPx()))
        drawLine(text.copy(alpha = 0.35f), Offset(x(sel), 0f), Offset(x(sel), size.height), 1.dp.toPx())
        drawCircle(color, 5.dp.toPx(), Offset(x(sel), y(points[sel].second)))
        drawCircle(bg, 2.dp.toPx(), Offset(x(sel), y(points[sel].second)))
    }
    }
    Row(Modifier.fillMaxWidth().padding(start = 36.dp)) {
        Text(dateBg(points.first().first), color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, style = TNUM, modifier = Modifier.weight(1f))
        Text(dateBg(points.last().first), color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, style = TNUM)
    }
}

@Composable
private fun Board(title: String, sub: String? = null, content: @Composable () -> Unit) {
    Tile(padding = 12.dp) {
        SectionTitle(title, sub)
        Box(Modifier.fillMaxWidth().height(1.dp).background(EColors.Line.copy(alpha = 0.6f)))
        content()
    }
}

// ------------------------------------------------------------------ directories

@Composable
private fun Overview(c: Commodities, ships: Ships?, open: (Dir) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("Brent", c.series("brent")?.last?.let { fmt1(it.second) } ?: "—", "$/bbl")
            val gas = c.bgh["DA"]?.let(CommodityLogic::lastIndex)?.first
            Stat("Газ BG", gas?.index?.let { fmt1(it) } ?: "—", "€/MWh", EColors.OnLime, EColors.Lime)
            Stat("Дизел BG", c.fuels["BG"]?.get("diesel")?.withTax?.lastOrNull()?.let { fmt2(it.second) } ?: "—", "€/l")
        }
        Board("Енергия", "цена · промяна") {
            c.series("brent")?.let { SeriesRow(it, 5) { open(Dir.OIL) } }
            c.series("wti")?.let { SeriesRow(it, 5) { open(Dir.OIL) } }
            c.series("ulsd")?.let { SeriesRow(it, 5) { open(Dir.OIL) } }
            c.bgh["DA"]?.let { days ->
                CommodityLogic.lastIndex(days)?.let { (d, prev) ->
                    val v = d.index!!
                    QuoteRow("Газ България · BGHSPOT", "${dateBg(d.day)} · ${d.trades} сделки", fmt2(v), "€/MWh",
                        prev?.index?.let { (v - it) / it * 100 }, days.mapNotNull { it.index }.takeLast(30)) { open(Dir.GAS) }
                }
            }
            c.series("gas_eu")?.let { SeriesRow(it, 1) { open(Dir.GAS) } }
            c.series("lng_jp")?.let { SeriesRow(it, 1) { open(Dir.GAS) } }
            c.series("henry_hub")?.let { SeriesRow(it, 5) { open(Dir.GAS) } }
        }
        Board("Горива · България", "с данъци · седмично") {
            listOf("euro95", "diesel", "LPG").forEach { p ->
                c.fuels["BG"]?.get(p)?.withTax?.takeIf { it.isNotEmpty() }?.let { pts ->
                    QuoteRow(c.products[p] ?: p, dateBg(pts.last().first), fmt2(pts.last().second), "€/l",
                        CommodityLogic.change(pts, 1), pts.map { it.second }.takeLast(26)) { open(Dir.FUELS) }
                }
            }
        }
        Board("Въглища и метали", "средномесечно") {
            listOf("coal_au", "coal_za", "iron_ore", "aluminum", "copper").mapNotNull { c.series(it) }.forEach { s ->
                SeriesRow(s, 1) { open(if (s.group == "coal") Dir.COAL else Dir.METALS) }
            }
        }
        Tile(modifier = Modifier.clickable(role = Role.Button) { open(Dir.SHIPS) }, padding = 12.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("ТАНКЕРИ И LNG КОРАБИ", color = EColors.Text, fontSize = 12.sp, fontFamily = Body, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                    Text("жива карта · Черно море · Проливите · Егейско",
                        color = EColors.Muted, fontSize = 11.sp, fontFamily = Body)
                }
                if (ships != null && ships.ships.isNotEmpty()) Num("${ships.ships.size}", 22.sp, EColors.Lime)
                Text("  →", color = EColors.Muted, fontSize = 16.sp)
            }
        }
        Text("Борсите публикуват обобщени сделки (обем, брой, средна цена). Отделните сделки са поверителни.",
            color = EColors.Muted, fontSize = 11.sp, fontFamily = Body)
    }
}

@Composable
private fun Oil(c: Commodities) {
    var pick by rememberSaveable { mutableStateOf("brent") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val s = c.series(pick) ?: c.series("brent")
        if (s != null) Hero(s.name, "EIA · спот, дневно", s.unit, s.points, 5, "за седмица", daily = true, src = c.eiaSrc[s.id])
        Board("Петрол и горива на едро", "докосни за графика") {
            listOf("brent", "wti", "gasoline", "ulsd", "jet", "propane").mapNotNull { c.series(it) }.forEach { x ->
                SeriesRow(x, 5) { pick = x.id }
            }
            Text("1 барел = 159 л = 42 гал. Цени при затваряне; EIA публикува с 1–3 работни дни закъснение.",
                color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, modifier = Modifier.padding(top = 8.dp))
        }
        Board("Средномесечно", "Световна банка") {
            c.wbGroup("oil").forEach { SeriesRow(it, 1) }
            SourceLine(c.wbSrc, c.wbUpdated)
        }
    }
}

@Composable
private fun Fuels(c: Commodities) {
    var prod by rememberSaveable { mutableIntStateOf(1) }
    val keys = listOf("euro95", "diesel", "LPG", "heating_oil").filter { k -> c.fuels.values.any { it.containsKey(k) } }
    if (keys.isEmpty()) { Notice("Очаква данни", "Няма данни от бюлетина на ЕК."); return }
    val pi = prod.coerceIn(0, keys.lastIndex)
    val p = keys[pi]
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TabsBar(keys.map { c.products[it] ?: it }, pi) { prod = it }
        val bg = c.fuels["BG"]?.get(p)
        if (bg == null || bg.withTax.isEmpty()) {
            Notice(c.products[p] ?: p, "България не докладва тази цена в бюлетина на ЕК.")
        } else {
            Hero("${c.products[p] ?: p} · България", "с данъци · седмично", "€/l", bg.withTax, 1, "за седмица", daily = false,
                src = c.fuelsSrc) {
                val w = bg.withTax.last(); val n = bg.woTax.lastOrNull { it.first == w.first }
                if (n != null) TaxSplit(w.second, n.second)
            }
        }
        Board("Сравнение", c.products[p] ?: p) {
            c.countries.keys.mapNotNull { cc -> c.fuels[cc]?.get(p)?.withTax?.takeIf { it.isNotEmpty() }?.let { cc to it } }
                .sortedBy { it.second.last().second }.forEach { (cc, pts) ->
                    QuoteRow((if (cc == "BG") "● " else "") + (c.countries[cc] ?: cc), dateBg(pts.last().first), fmt2(pts.last().second), "€/l",
                        CommodityLogic.change(pts, 1), pts.map { it.second }.takeLast(26))
                }
        }
    }
}

/** Price split: fuel without taxes vs. taxes and excise. */
@Composable
private fun TaxSplit(withTax: Double, woTax: Double) {
    val f = (woTax / withTax).toFloat().coerceIn(0f, 1f)
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(3.dp)).background(EColors.Sand)) {
            Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(EColors.Lime))
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Text("гориво ${fmt2(woTax)} € · ${fmt0(f * 100.0)}%", color = EColors.Lime, fontSize = 11.sp, fontFamily = Body, style = TNUM,
                modifier = Modifier.weight(1f))
            Text("данъци ${fmt2(withTax - woTax)} € · ${fmt0((1 - f) * 100.0)}%", color = EColors.Sand, fontSize = 11.sp, fontFamily = Body, style = TNUM)
        }
    }
}

@Composable
private fun GasTable(days: List<GasDay>) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(EColors.Track).padding(horizontal = 8.dp, vertical = 6.dp)) {
        listOf("ДЕН" to 1.0f, "MWh" to 1.2f, "СДЕЛКИ" to 1f, "VWAP" to 1f, "ИНДЕКС" to 1.1f).forEachIndexed { i, (h, w) ->
            Text(h, color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp,
                textAlign = if (i == 0) TextAlign.Start else TextAlign.End, modifier = Modifier.weight(w))
        }
    }
    days.takeLast(14).reversed().forEachIndexed { r, d ->
        Row(Modifier.fillMaxWidth().background(if (r % 2 == 1) EColors.Track.copy(alpha = 0.35f) else Color.Transparent)
            .padding(horizontal = 8.dp, vertical = 6.dp)) {
            Text(dateBg(d.day).take(5), color = EColors.Text, fontSize = 12.sp, fontFamily = Body, style = TNUM, modifier = Modifier.weight(1.0f))
            Text(d.volumeMwh?.let { fmt0(it) } ?: "—", color = EColors.Text, fontSize = 12.sp, fontFamily = Body, style = TNUM,
                textAlign = TextAlign.End, modifier = Modifier.weight(1.2f))
            Text("${d.trades}", color = EColors.Text, fontSize = 12.sp, fontFamily = Body, style = TNUM, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            Text(d.vwap?.let { fmt2(it) } ?: "—", color = EColors.Text, fontSize = 12.sp, fontFamily = Body, style = TNUM,
                textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            Text(d.index?.let { fmt2(it) } ?: "очаква", color = if (d.index != null) EColors.Lime else EColors.Muted, fontSize = 12.sp,
                fontFamily = Body, style = TNUM, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.weight(1.1f))
        }
    }
}

@Composable
private fun Gas(c: Commodities) {
    var seg by rememberSaveable { mutableIntStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        c.bgh["DA"]?.let { days ->
            val idx = days.mapNotNull { d -> d.index?.let { d.day to it } }
            val last = CommodityLogic.lastIndex(days)?.first
            Hero("Газ България · BGHSPOT", "Balkan Gas Hub", "€/MWh", idx, 1, "спрямо предходния ден", daily = true, src = c.bghSrc) {
                if (last != null) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat("Сделки", "${last.trades}")
                    Stat("Обем", last.volumeMwh?.let { fmt0(it) } ?: "—", "MWh")
                    Stat("VWAP", last.vwap?.let { fmt2(it) } ?: "—", "€")
                }
            }
        }
        Tile(padding = 12.dp) {
            SectionTitle("Сделки по газови дни", "Balkan Gas Hub")
            val segs = listOf("DA", "WD").filter { c.bgh.containsKey(it) }
            if (segs.isNotEmpty()) {
                val si = seg.coerceIn(0, segs.lastIndex)
                TabsBar(segs.map { c.bghLabels[it] ?: it }, si) { seg = it }
                Spacer(Modifier.height(8.dp))
                GasTable(c.bgh[segs[si]].orEmpty())
                Text("„очаква“: за деня вече има сделки, референтната цена още не е определена.", color = EColors.Muted,
                    fontSize = 10.sp, fontFamily = Body, modifier = Modifier.padding(top = 6.dp))
            }
            SourceLine(c.bghSrc)
        }
        Tile(padding = 12.dp) {
            val day = CommodityLogic.lastDay(c.flows)
            SectionTitle("Газови потоци · България", day?.let { "газов ден ${dateBg(it)}" })
            val rows = c.flows.mapNotNull { f -> f.points.lastOrNull { it.first == day }?.let { f to it.second } }
            val max = rows.maxOfOrNull { it.second } ?: 1.0
            listOf("entry" to "ВХОД", "exit" to "ИЗХОД").forEach { (dirKey, lbl) ->
                val part = rows.filter { it.first.direction == dirKey }
                if (part.isEmpty()) return@forEach
                Text("$lbl · ${fmt0(part.sumOf { it.second })} GWh", color = EColors.Muted, fontSize = 10.sp, fontFamily = Body,
                    fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp, modifier = Modifier.padding(top = 8.dp))
                part.forEach { (f, v) -> ShareBar(f.name, v, max, if (dirKey == "entry") EColors.Lime else EColors.Sky, "${fmt1(v)} GWh") }
            }
            c.flows.firstOrNull()?.let { f ->
                Spacer(Modifier.height(10.dp))
                Text(f.name, color = EColors.Text, fontSize = 13.sp, fontFamily = Body, fontWeight = FontWeight.Bold)
                TrendChart(f.points, EColors.Lime, "GWh", 110)
            }
            SourceLine(c.flowsSrc, day?.let(::dateBg))
        }
        Board("Газ по света", "1 MMBtu = 0,293 MWh") {
            listOf("gas_eu", "lng_jp", "gas_us").mapNotNull { c.series(it) }.forEach { s ->
                val l = s.last ?: return@forEach
                QuoteRow(s.name, "${dateBg(l.first)} · ≈ ${fmt1(CommodityLogic.mmbtuToMwh(l.second))} $/MWh", fmt2(l.second), "$/MMBtu",
                    CommodityLogic.change(s.points, 1), s.values.takeLast(24))
            }
            c.series("henry_hub")?.let { SeriesRow(it, 5) }
            SourceLine(c.wbSrc, c.wbUpdated)
        }
    }
}

private const val COAL_NOTE = "ТЕЦ „Марица изток“ горят местен лигнит, който не се търгува на борса. Международните цени са ориентир " +
    "за вносните въглища и за разходите на въглищната генерация заедно с цената на CO₂."
private const val STEEL_NOTE = "Цените на стоманата (LME, Platts, Argus) са платени и не се публикуват свободно. Ориентир са " +
    "основните ѝ суровини – желязна руда и коксуващи въглища."

@Composable
private fun Group(c: Commodities, group: String, title: String, note: String, extra: String? = null) {
    val list = c.wbGroup(group) + (extra?.let { c.wbGroup(it) } ?: emptyList())
    var pick by rememberSaveable(group) { mutableStateOf(list.firstOrNull()?.id) }
    if (list.isEmpty()) { Notice("Очаква данни", "Няма данни от Световната банка в последното изтегляне."); return }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val s = list.firstOrNull { it.id == pick } ?: list.first()
        Hero(s.name, "Световна банка · средномесечно", s.unit, s.points, 1, "за месец", daily = false, color = EColors.Sand, src = c.wbSrc)
        Board(title, "докосни за графика") { list.forEach { x -> SeriesRow(x, 1) { pick = x.id } } }
        Text(note, color = EColors.Muted, fontSize = 11.sp, fontFamily = Body)
    }
}
