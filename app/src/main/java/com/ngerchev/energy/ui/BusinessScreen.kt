@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.ngerchev.energy.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ngerchev.energy.logic.Commodities
import com.ngerchev.energy.logic.CommodityLogic
import com.ngerchev.energy.logic.GasDay
import com.ngerchev.energy.logic.Series
import com.ngerchev.energy.logic.Ships
import com.ngerchev.energy.logic.Src
import java.time.LocalDate

private enum class Dir(val label: String) {
    OVERVIEW("Обзор"), OIL("Петрол"), FUELS("Горива · BG"), GAS("Газ и сделки"), COAL("Въглища"),
    METALS("Метали и стомана"), SHIPS("Кораби")
}

/** „Енергиен бизнес“: oil, fuels, gas exchange trades and flows, coal, metals, tankers – each with its source. */
@Composable
fun BusinessScreen(c: Commodities?, ships: Ships?, padding: PaddingValues, go: (Screen) -> Unit) {
    var dir by rememberSaveable { mutableIntStateOf(0) }
    LazyColumn(contentPadding = screenPadding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Dir.entries.forEach { d -> Chip(d.label, dir == d.ordinal) { if (d == Dir.SHIPS) go(Screen.SHIPS) else dir = d.ordinal } }
            }
        }
        if (c == null) {
            item { Notice("Очаква данни", "Сървърът още не е публикувал feed/commodities.json. Обновете след малко.") }
            return@LazyColumn
        }
        when (Dir.entries[dir]) {
            Dir.OVERVIEW -> item { Overview(c, ships) { dir = it.ordinal } }
            Dir.OIL -> item { Oil(c) }
            Dir.FUELS -> item { Fuels(c) }
            Dir.GAS -> item { Gas(c) }
            Dir.COAL -> item { Coal(c) }
            Dir.METALS -> item { Metals(c) }
            Dir.SHIPS -> Unit
        }
        if (c.errors.isNotEmpty()) item {
            Tile {
                SectionTitle("Последно изтегляне – грешки")
                c.errors.forEach { (k, v) -> BodyText("$k: $v", EColors.Muted, 12) }
                BodyText("При грешка се показват последните успешно изтеглени данни, с техния час.", EColors.Muted, 12)
            }
        }
    }
}

// ------------------------------------------------------------------ building blocks

private fun kindLabel(k: String) = when (k) { "measured" -> "ИЗМЕРЕНО"; "history" -> "ИСТОРИЯ"; "day-ahead" -> "ДЕН НАПРЕД"; else -> k.uppercase() }

@Composable
fun SourceLine(s: Src?, asOf: String? = null) {
    if (s == null) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.padding(top = 8.dp)) {
        Badge(kindLabel(s.kind), if (s.kind == "measured") EColors.Mint else EColors.Sky)
        val parts = listOfNotNull(s.source, asOf?.let { "данни към $it" }, s.retrievedAt.takeIf { it.length >= 16 }?.let { "изтеглено ${it.take(16).replace('T', ' ')} UTC" })
        Text(parts.joinToString(" · "), color = EColors.Muted, fontSize = 11.sp, fontFamily = Body,
            modifier = Modifier.align(Alignment.CenterVertically))
    }
    s.note?.let { BodyText(it, EColors.Muted, 11) }
    s.license?.let { Text("Лиценз: $it", color = EColors.Muted, fontSize = 10.sp, fontFamily = Body) }
    if (s.url.isNotBlank()) LinkText("Източник ↗", s.url)
}

private fun fmtV(v: Double): String = when {
    kotlin.math.abs(v) >= 1000 -> fmt0(v)
    kotlin.math.abs(v) >= 10 -> fmt1(v)
    else -> fmt2(v)
}

private fun dateBg(d: String): String = when (d.length) {
    10 -> "${d.substring(8, 10)}.${d.substring(5, 7)}.${d.substring(0, 4)}"
    7 -> "${d.substring(5, 7)}.${d.substring(0, 4)}"
    else -> d
}

@Composable
private fun ChangeText(pct: Double?, label: String) {
    if (pct == null) return
    val c = if (pct >= 0) EColors.Coral else EColors.Mint
    Text("${if (pct >= 0) "▲" else "▼"} ${fmt1(kotlin.math.abs(pct))} % $label", color = c, fontSize = 12.sp, fontFamily = Body,
        fontWeight = FontWeight.Bold)
}

/** Name, last value with unit and date, change and an interactive trend line. */
@Composable
private fun SeriesTile(s: Series, src: Src?, back: Int, backLabel: String, color: Color = EColors.Lime, take: Int = 0) {
    val pts = if (take > 0) s.points.takeLast(take) else s.points
    Tile {
        SectionTitle(s.name)
        val last = s.last
        if (last == null) { BodyText("Очаква данни", EColors.Muted); return@Tile }
        Row(verticalAlignment = Alignment.Bottom) {
            Num(fmtV(last.second), 30.sp, EColors.Lime)
            Spacer(Modifier.width(6.dp))
            Text(s.unit, color = EColors.Muted, fontSize = 13.sp, fontFamily = Body, modifier = Modifier.padding(bottom = 5.dp))
        }
        Text("последна стойност: ${dateBg(last.first)}" + (CommodityLogic.ageDays(last.first, LocalDate.now())
            ?.takeIf { last.first.length == 10 && it > 1 }?.let { " (преди $it дни)" } ?: ""),
            color = EColors.Muted, fontSize = 12.sp, fontFamily = Body)
        ChangeText(CommodityLogic.change(s.points, back), backLabel)
        Spacer(Modifier.height(8.dp))
        TrendChart(pts, color, s.unit)
        SourceLine(src, last.first.let(::dateBg))
    }
}

/** Line chart of a series; tap shows the value of that day. */
@Composable
fun TrendChart(points: List<Pair<String, Double>>, color: Color, unit: String, height: Int = 130) {
    if (points.size < 2) return
    var sel by remember(points) { mutableIntStateOf(points.lastIndex) }
    val lo = points.minOf { it.second }; val hi = points.maxOf { it.second }
    val span = (hi - lo).takeIf { it > 1e-9 } ?: 1.0
    val line = EColors.Line; val text = EColors.Text
    val p = points[sel.coerceIn(0, points.lastIndex)]
    Text("${dateBg(p.first)} · ${fmtV(p.second)} $unit", color = EColors.Text, fontSize = 12.sp, fontFamily = Body, fontWeight = FontWeight.Bold)
    Canvas(Modifier.fillMaxWidth().height(height.dp).padding(vertical = 6.dp).pointerInput(points) {
        detectTapGestures { o -> sel = (o.x / size.width * (points.size - 1) + 0.5f).toInt().coerceIn(0, points.lastIndex) }
    }) {
        val n = points.size
        fun x(i: Int) = i * size.width / (n - 1)
        fun y(v: Double) = (size.height - ((v - lo) / span * size.height)).toFloat()
        listOf(hi, (hi + lo) / 2, lo).forEach { v ->
            drawLine(line, Offset(0f, y(v)), Offset(size.width, y(v)), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 8f)))
        }
        val path = Path()
        points.forEachIndexed { i, (_, v) -> if (i == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v)) }
        drawPath(path, color, style = Stroke(width = 3.5f))
        drawLine(text.copy(alpha = 0.4f), Offset(x(sel), 0f), Offset(x(sel), size.height), 1.5f)
        drawCircle(color, 7f, Offset(x(sel), y(points[sel].second)))
    }
    Row(Modifier.fillMaxWidth()) {
        Text(dateBg(points.first().first), color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, modifier = Modifier.weight(1f))
        Text("мин ${fmtV(lo)} · макс ${fmtV(hi)}", color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, modifier = Modifier.weight(1f))
        Text(dateBg(points.last().first), color = EColors.Muted, fontSize = 10.sp, fontFamily = Body)
    }
}

@Composable
private fun Headline(title: String, value: String, unit: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = EColors.Text, fontSize = 14.sp, fontFamily = Body, fontWeight = FontWeight.Bold)
            Text(sub, color = EColors.Muted, fontSize = 11.sp, fontFamily = Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Num(value, 20.sp, EColors.Lime)
        Spacer(Modifier.width(4.dp))
        Text(unit, color = EColors.Muted, fontSize = 11.sp, fontFamily = Body)
    }
}

// ------------------------------------------------------------------ directories

@Composable
private fun Overview(c: Commodities, ships: Ships?, open: (Dir) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Tile {
            SectionTitle("Енергиен бизнес", "суровини, горива и сделки · само реални данни")
            c.series("brent")?.last?.let { Headline("Петрол Brent", fmtV(it.second), "USD/bbl", "EIA · ${dateBg(it.first)}") { open(Dir.OIL) } }
            c.bgh["DA"]?.let { CommodityLogic.lastIndex(it) }?.let { (d, _) ->
                Headline("Газ · България (BGHSPOT)", fmtV(d.index!!), "EUR/MWh", "Balkan Gas Hub · ${dateBg(d.day)} · ${d.trades} сделки") { open(Dir.GAS) }
            }
            c.fuels["BG"]?.get("diesel")?.withTax?.lastOrNull()?.let {
                Headline("Дизел · България", fmt2(it.second), "EUR/l", "ЕК Oil Bulletin · ${dateBg(it.first)}") { open(Dir.FUELS) }
            }
            c.fuels["BG"]?.get("euro95")?.withTax?.lastOrNull()?.let {
                Headline("Бензин А95 · България", fmt2(it.second), "EUR/l", "ЕК Oil Bulletin · ${dateBg(it.first)}") { open(Dir.FUELS) }
            }
            c.series("gas_eu")?.last?.let { Headline("Газ Европа (TTF)", fmtV(it.second), "USD/MMBtu", "Световна банка · ${dateBg(it.first)}") { open(Dir.GAS) } }
            c.series("coal_au")?.last?.let { Headline("Въглища Нюкасъл", fmtV(it.second), "USD/t", "Световна банка · ${dateBg(it.first)}") { open(Dir.COAL) } }
            c.series("iron_ore")?.last?.let { Headline("Желязна руда", fmtV(it.second), "USD/dmtu", "Световна банка · ${dateBg(it.first)}") { open(Dir.METALS) } }
            val n = ships?.ships?.size
            Headline("Танкери и LNG кораби", if (n == null || ships?.status == "no_key") "—" else "$n", if (n == null) "" else "кораба",
                if (ships?.status == "no_key") "очаква AIS ключ" else "AIS · Черно море, Егейско, Източно Средиземно") { open(Dir.SHIPS) }
        }
        Notice("Какво е „сделка“ тук",
            "Борсите публикуват обобщени резултати: обем, брой сделки, средно претеглена цена и референтна цена. " +
                "Отделните сделки (кой, на кого, колко) са поверителни за членовете на борсата и не са публични.")
    }
}

@Composable
private fun Oil(c: Commodities) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf("brent", "wti").forEach { id -> c.series(id)?.let { SeriesTile(it, c.eiaSrc[id], 5, "за седмица", take = 130) } }
        Tile {
            SectionTitle("Горива на едро (спот)", "EIA · дневни цени при затваряне")
            listOf("gasoline", "ulsd", "jet", "propane").mapNotNull { c.series(it) }.forEach { s ->
                val l = s.last ?: return@forEach
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.name, color = EColors.Text, fontSize = 14.sp, fontFamily = Body)
                        Text(dateBg(l.first), color = EColors.Muted, fontSize = 11.sp, fontFamily = Body)
                        ChangeText(CommodityLogic.change(s.points, 5), "за седмица")
                    }
                    Num(fmtV(l.second), 18.sp, EColors.Lime)
                    Spacer(Modifier.width(4.dp))
                    Text(s.unit, color = EColors.Muted, fontSize = 11.sp, fontFamily = Body)
                }
            }
            BodyText("1 барел = 42 американски галона = 159 литра.", EColors.Muted, 11)
            SourceLine(c.eiaSrc["ulsd"])
        }
        c.wbGroup("oil").forEach { SeriesTile(it, c.wbSrc, 1, "за месец", EColors.Sand) }
    }
}

@Composable
private fun Fuels(c: Commodities) {
    var prod by rememberSaveable { mutableIntStateOf(0) }
    val keys = c.products.keys.toList().ifEmpty { listOf("euro95", "diesel", "LPG", "heating_oil") }
    val p = keys[prod.coerceIn(0, keys.lastIndex)]
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Tile {
            SectionTitle("Горива в България", "потребителски цени · ЕК Weekly Oil Bulletin")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                keys.forEachIndexed { i, k -> Chip(c.products[k] ?: k, i == prod) { prod = i } }
            }
            val bg = c.fuels["BG"]?.get(p)
            if (bg == null || bg.withTax.isEmpty()) {
                BodyText("България не докладва цена за „${c.products[p] ?: p}“ в бюлетина.", EColors.Muted, 13)
            } else {
                val last = bg.withTax.last()
                Row(verticalAlignment = Alignment.Bottom) {
                    Num(fmt2(last.second), 32.sp, EColors.Lime)
                    Spacer(Modifier.width(6.dp))
                    Text("EUR/l с данъци", color = EColors.Muted, fontSize = 13.sp, fontFamily = Body, modifier = Modifier.padding(bottom = 6.dp))
                }
                Text("седмица от ${dateBg(last.first)}", color = EColors.Muted, fontSize = 12.sp, fontFamily = Body)
                ChangeText(CommodityLogic.change(bg.withTax, 1), "спрямо предходната седмица")
                bg.woTax.lastOrNull { it.first == last.first }?.let { KeyValue("Без данъци", "${fmt2(it.second)} EUR/l") }
                CommodityLogic.taxShare(bg)?.let { KeyValue("Данъци и акцизи", "${fmt0(it.second)} % от цената") }
                Spacer(Modifier.height(8.dp))
                TrendChart(bg.withTax.takeLast(52), EColors.Lime, "EUR/l")
            }
            SourceLine(c.fuelsSrc, c.fuelsAsOf?.let(::dateBg))
        }
        Tile {
            SectionTitle("Сравнение със съседите", c.products[p] ?: p)
            val rows = c.countries.keys.mapNotNull { cc -> c.fuels[cc]?.get(p)?.withTax?.lastOrNull()?.let { cc to it } }
            if (rows.isEmpty()) BodyText("Няма докладвани цени.", EColors.Muted, 13)
            val max = rows.maxOfOrNull { it.second.second } ?: 1.0
            rows.sortedBy { it.second.second }.forEach { (cc, v) ->
                ShareBar("${c.countries[cc] ?: cc} · ${dateBg(v.first)}", v.second, max,
                    if (cc == "BG") EColors.Lime else EColors.Sand, "${fmt2(v.second)} €/l")
            }
        }
    }
}

@Composable
private fun GasTable(days: List<GasDay>) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        listOf("Ден", "MWh", "Сделки", "VWAP", "BGHSPOT").forEachIndexed { i, h ->
            Text(h, color = EColors.Muted, fontSize = 11.sp, fontFamily = Body, modifier = Modifier.weight(if (i == 0) 1.1f else 1f))
        }
    }
    days.takeLast(14).reversed().forEach { d ->
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
            Text(dateBg(d.day).take(5), color = EColors.Text, fontSize = 12.sp, fontFamily = Body, modifier = Modifier.weight(1.1f))
            Text(d.volumeMwh?.let { fmt0(it) } ?: "—", color = EColors.Text, fontSize = 12.sp, fontFamily = Body, modifier = Modifier.weight(1f))
            Text("${d.trades}", color = EColors.Text, fontSize = 12.sp, fontFamily = Body, modifier = Modifier.weight(1f))
            Text(d.vwap?.let { fmt2(it) } ?: "—", color = EColors.Text, fontSize = 12.sp, fontFamily = Body, modifier = Modifier.weight(1f))
            Text(d.index?.let { fmt2(it) } ?: "очаква", color = if (d.index != null) EColors.Lime else EColors.Muted, fontSize = 12.sp,
                fontFamily = Body, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun Gas(c: Commodities) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        c.bgh["DA"]?.let { days ->
            Tile {
                SectionTitle("Газова борса · България", "Balkan Gas Hub · ${c.bghLabels["DA"] ?: "Ден напред"}")
                CommodityLogic.lastIndex(days)?.let { (d, prev) ->
                    Row(verticalAlignment = Alignment.Bottom) {
                        Num(fmt2(d.index!!), 32.sp, EColors.Lime)
                        Spacer(Modifier.width(6.dp))
                        Text("EUR/MWh · BGHSPOT", color = EColors.Muted, fontSize = 13.sp, fontFamily = Body, modifier = Modifier.padding(bottom = 6.dp))
                    }
                    Text("газов ден ${dateBg(d.day)} · ${d.trades} сделки · ${d.volumeMwh?.let { fmt0(it) } ?: "—"} MWh",
                        color = EColors.Muted, fontSize = 12.sp, fontFamily = Body)
                    prev?.index?.let { pi -> ChangeText((d.index!! - pi) / pi * 100, "спрямо ${dateBg(prev.day).take(5)}") }
                }
                Spacer(Modifier.height(8.dp))
                TrendChart(days.mapNotNull { d -> d.index?.let { d.day to it } }, EColors.Lime, "EUR/MWh")
                SectionTitle("Сделки по дни")
                GasTable(days)
                BodyText("„очаква“ = за газовия ден вече има сделки, но референтната цена още не е определена.", EColors.Muted, 11)
                SourceLine(c.bghSrc)
            }
        }
        c.bgh["WD"]?.let { days ->
            Tile {
                SectionTitle("Газ · в рамките на деня", "Balkan Gas Hub")
                GasTable(days)
                SourceLine(c.bghSrc)
            }
        }
        Tile {
            SectionTitle("Газови потоци · България", c.flows.let(CommodityLogic::lastDay)?.let { "газов ден ${dateBg(it)}" })
            if (c.flows.isEmpty()) BodyText("Очаква данни от ENTSOG.", EColors.Muted, 13)
            val day = CommodityLogic.lastDay(c.flows)
            val rows = c.flows.mapNotNull { f -> f.points.lastOrNull { it.first == day }?.let { f to it.second } }
            val max = rows.maxOfOrNull { it.second } ?: 1.0
            rows.forEach { (f, v) ->
                ShareBar("${if (f.direction == "entry") "▶ вход" else "◀ изход"} · ${f.name}", v, max,
                    if (f.direction == "entry") EColors.Lime else EColors.Sky, "${fmt1(v)} GWh")
            }
            c.flows.firstOrNull()?.let { f ->
                Spacer(Modifier.height(8.dp))
                Text(f.name, color = EColors.Text, fontSize = 13.sp, fontFamily = Body, fontWeight = FontWeight.Bold)
                TrendChart(f.points, EColors.Lime, "GWh/ден")
            }
            SourceLine(c.flowsSrc)
        }
        listOf("gas_eu", "lng_jp", "gas_us").mapNotNull { c.series(it) }.forEach { s ->
            Tile {
                SectionTitle(s.name, "Световна банка · средномесечно")
                s.last?.let { l ->
                    Row(verticalAlignment = Alignment.Bottom) {
                        Num(fmt2(l.second), 26.sp, EColors.Sand)
                        Spacer(Modifier.width(6.dp))
                        Text("USD/MMBtu ≈ ${fmt1(CommodityLogic.mmbtuToMwh(l.second))} USD/MWh", color = EColors.Muted, fontSize = 12.sp,
                            fontFamily = Body, modifier = Modifier.padding(bottom = 4.dp))
                    }
                    Text("месец ${dateBg(l.first)}", color = EColors.Muted, fontSize = 12.sp, fontFamily = Body)
                    ChangeText(CommodityLogic.change(s.points, 1), "за месец")
                }
                TrendChart(s.points, EColors.Sand, "USD/MMBtu")
                SourceLine(c.wbSrc, c.wbUpdated)
            }
        }
        c.series("henry_hub")?.let { SeriesTile(it, c.eiaSrc["henry_hub"], 5, "за седмица", EColors.Sky, take = 130) }
    }
}

@Composable
private fun Coal(c: Commodities) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        c.wbGroup("coal").forEach { SeriesTile(it, c.wbSrc, 1, "за месец", EColors.Sand) }
        Notice("За България",
            "ТЕЦ „Марица изток“ горят местни лигнитни въглища, които не се търгуват на борса. Международните цени " +
                "(Нюкасъл, Ричардс Бей) са ориентир за вносните въглища и за конкурентоспособността на въглищната " +
                "генерация заедно с цената на CO₂.")
        if (c.wbGroup("coal").isEmpty()) Notice("Очаква данни", "Няма данни от Световната банка в последното изтегляне.")
    }
}

@Composable
private fun Metals(c: Commodities) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Notice("Стомана",
            "Цените на стоманата (LME, Platts, Argus) са платени и не се публикуват свободно, затова тук няма цена на " +
                "стоманата. Основните ѝ суровини са желязната руда (по-долу) и коксуващите въглища.")
        c.wbGroup("metals").forEach { SeriesTile(it, c.wbSrc, 1, "за месец", EColors.Sand) }
        c.wbGroup("chem").forEach { SeriesTile(it, c.wbSrc, 1, "за месец", EColors.Sky) }
    }
}
