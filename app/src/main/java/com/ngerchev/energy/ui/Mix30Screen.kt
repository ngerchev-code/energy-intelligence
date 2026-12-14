@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.ngerchev.energy.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ngerchev.energy.logic.Mix30
import com.ngerchev.energy.logic.Mix30Logic
import com.ngerchev.energy.logic.MixDay
import com.ngerchev.energy.logic.MixFactor
import com.ngerchev.energy.logic.MixGroup
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val dm = DateTimeFormatter.ofPattern("dd.MM")
private val dmy = DateTimeFormatter.ofPattern("EEEE, dd.MM.yyyy", java.util.Locale("bg"))

private fun groupColor(g: MixGroup) = sourceColor(when (g) {
    MixGroup.NUCLEAR -> "nuclear"; MixGroup.COAL -> "lignite coal"; MixGroup.GAS -> "gas"; MixGroup.HYDRO -> "hydro reservoir"
    MixGroup.PUMPED -> "hydro pumped"; MixGroup.SOLAR -> "solar"; MixGroup.WIND -> "wind"; MixGroup.BIO -> "biomass"
    MixGroup.STORAGE -> "storage"; MixGroup.OTHER -> "other"
})

/** „Микс · 30 дни“: how the mix changed, by source, against price and weather; tap a day for its details. */
@Composable
fun Mix30Screen(mix: Mix30?, padding: PaddingValues) {
    LazyColumn(contentPadding = screenPadding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Tile(radius = 30.dp) {
                Text("Енергиен микс · 30 дни", color = EColors.Text, fontFamily = Display, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                Spacer(Modifier.height(4.dp))
                BodyText("Изберете източник и фактор. Докоснете ден в графиката за всички числа за него.", EColors.Muted, 13)
            }
        }
        if (mix == null || mix.days.isEmpty()) {
            item { Notice("Очаква данни", "Файлът с 30-дневния микс се изгражда веднъж дневно от сървърната задача (ENTSO-E + Open-Meteo). Обновете по-късно.") }
            return@LazyColumn
        }
        item { Mix30Body(mix) }
    }
}

@Composable
private fun Mix30Body(m: Mix30) {
    val groups = remember(m) { Mix30Logic.groups(m) }
    var gName by rememberSaveable { mutableStateOf<String?>(null) }      // null = all renewables
    var fName by rememberSaveable { mutableStateOf(MixFactor.TEMP.name) }
    var pick by rememberSaveable { mutableStateOf(m.days.lastIndex) }
    val g = groups.firstOrNull { it.name == gName }
    val f = MixFactor.valueOf(fName)
    val label = g?.label ?: "ВЕИ общо"
    fun value(d: MixDay) = if (g == null) d.gen.filterKeys { MixGroup.of(it).renewable }.values.sumOf { it.coerceAtLeast(0.0) }
                           else Mix30Logic.groupMwh(d, g)
    val values = m.days.map(::value)
    val factor = m.days.map { f.of(it) }
    val r = Mix30Logic.pearson(values, factor)
    val rPrice = Mix30Logic.pearson(values, m.days.map { it.price })
    val total = values.sum()
    val allTotal = m.days.sumOf { it.total }
    val change = if (g == null) null else Mix30Logic.weekChange(m, g)
    val maxI = values.indices.maxByOrNull { values[it] } ?: 0
    val minI = values.indices.minByOrNull { values[it] } ?: 0

    androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1) Share of each source over the 30 days
        Tile {
            SectionTitle("Кой колко е произвел", "${m.days.first().date.format(dm)}–${m.days.last().date.format(dm)}")
            val parts = groups.map { gr -> groupColor(gr) to m.days.sumOf { Mix30Logic.groupMwh(it, gr) } }
            val resAll = m.days.sumOf { d -> d.gen.filterKeys { MixGroup.of(it).renewable }.values.sumOf { it.coerceAtLeast(0.0) } }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Donut(parts, "${fmt0(resAll / allTotal * 100)} %", "ВЕИ за 30 дни", 190.dp, 28.dp)
            }
            Spacer(Modifier.height(8.dp))
            groups.forEach { gr ->
                val v = m.days.sumOf { Mix30Logic.groupMwh(it, gr) }
                val ch = Mix30Logic.weekChange(m, gr)
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Dot(groupColor(gr), 8.dp); Spacer(Modifier.width(8.dp))
                    Text(gr.label, color = EColors.Text, fontFamily = Body, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text("${fmt1(v / allTotal * 100)} %", color = EColors.Lime, fontFamily = Body, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    Text(" · ${fmt0(v / 1000)} GWh" + (ch?.let { " · ${if (it >= 0) "▲" else "▼"} ${fmt0(abs(it) * 100)} %" } ?: ""),
                        color = EColors.Muted, fontFamily = Body, fontSize = 12.sp)
                }
            }
            Label("▲▼ = средно на ден през последните 7 спрямо първите 7 дни от периода")
        }

        // 1b) Daily mix as stacked columns
        Tile {
            SectionTitle("Микс по дни", "MWh/ден")
            StackedChart(m.days.map { d -> groups.map { gr -> groupColor(gr) to Mix30Logic.groupMwh(d, gr) } },
                m.days.map { it.date.format(dm) }, height = 170.dp, labelEvery = 7)
            Spacer(Modifier.height(6.dp))
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                groups.forEach { gr -> Row(verticalAlignment = Alignment.CenterVertically) { Dot(groupColor(gr), 8.dp); Label(" ${gr.label}") } }
            }
        }

        // 2) Interactive chart: source (bars) vs factor (line)
        Tile {
            SectionTitle("Източник и фактор", "докоснете ден")
            ChipRow(groups.map { it.label }, g?.label, { s -> gName = groups.firstOrNull { it.label == s }?.name }, allLabel = "ВЕИ общо")
            Spacer(Modifier.height(6.dp))
            ChipRow(MixFactor.entries.map { it.label }, f.label, { s -> s?.let { fName = MixFactor.entries.first { e -> e.label == it }.name } }, allLabel = null)
            Spacer(Modifier.height(10.dp))
            DualChart(values, factor, pick, if (g == null) EColors.Lime else groupColor(g)) { pick = it }
            Row(Modifier.fillMaxWidth()) {
                Label(m.days.first().date.format(dm)); Spacer(Modifier.weight(1f)); Label(m.days.last().date.format(dm))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box8(if (g == null) EColors.Lime else groupColor(g)); Label(" $label, MWh/ден   ")
                Box8(EColors.Sand); Label(" ${f.label}, ${f.unit}")
            }
            Spacer(Modifier.height(10.dp))
            BodyText(Mix30Logic.explain("производството от „$label“", f.label, r))
            if (f != MixFactor.PRICE) {
                Spacer(Modifier.height(6.dp))
                BodyText("Цена: " + Mix30Logic.explain("цената", "производство от $label", rPrice)
                    .replace("в дните с по-висока стойност на „производство от $label“ цената",
                        "в дните с повече производство от $label цената"), EColors.Muted, 13)
            }
        }

        // 3) The selected day
        val d = m.days[pick.coerceIn(m.days.indices)]
        Tile(color = EColors.Track) {
            SectionTitle(d.date.format(dmy).replaceFirstChar { it.uppercase() }, "избран ден")
            KeyValue("Общо производство", "${fmt0(d.total)} MWh")
            KeyValue("Дял ВЕИ", "${fmt0(Mix30Logic.renewableShare(d) * 100)} %")
            groups.forEach { gr -> val v = Mix30Logic.groupMwh(d, gr); if (v > 0.5) KeyValue(gr.label, "${fmt0(v)} MWh · ${fmt0(v / d.total * 100)} %") }
            Spacer(Modifier.height(6.dp))
            KeyValue("Цена ден напред (средна)", d.price?.let { "${fmt1(it)} €/MWh" } ?: "няма данни")
            KeyValue("Температура (средна)", d.temp?.let { "${fmt1(it)} °C" } ?: "няма данни")
            KeyValue("Вятър на 100 м", d.wind?.let { "${fmt1(it)} km/h" } ?: "няма данни")
            KeyValue("Слънчева радиация (средна)", d.rad?.let { "${fmt0(it)} W/m²" } ?: "няма данни")
            KeyValue("Облачност", d.cloud?.let { "${fmt0(it)} %" } ?: "няма данни")
            KeyValue("Валежи", d.precip?.let { "${fmt1(it)} mm" } ?: "няма данни")
        }

        // 4) Key numbers for the chosen source
        Tile {
            SectionTitle("„$label“ за 30 дни")
            KeyValue("Общо", "${fmt0(total / 1000)} GWh · ${fmt1(if (allTotal > 0) total / allTotal * 100 else 0.0)} % от производството")
            KeyValue("Средно на ден", "${fmt0(total / m.days.size)} MWh")
            KeyValue("Най-много", "${m.days[maxI].date.format(dm)} · ${fmt0(values[maxI])} MWh")
            KeyValue("Най-малко", "${m.days[minI].date.format(dm)} · ${fmt0(values[minI])} MWh")
            change?.let { KeyValue("Последните 7 срещу първите 7 дни", "${if (it >= 0) "+" else "−"}${fmt0(abs(it) * 100)} %") }
        }

        // 5) Effect of renewables on the price
        Mix30Logic.priceEffect(m)?.let { e ->
            Tile(color = EColors.Sand) {
                Text("Как ВЕИ влияят на цената", color = EColors.OnSand, fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Spacer(Modifier.height(6.dp))
                Text("В ${e.n}-те дни с най-висок дял ВЕИ (средно ${fmt0(e.highShare * 100)} %) средната цена е ${fmt1(e.priceHigh)} €/MWh; " +
                    "в ${e.n}-те дни с най-нисък дял (${fmt0(e.lowShare * 100)} %) – ${fmt1(e.priceLow)} €/MWh. " +
                    "Разлика ${if (e.priceHigh <= e.priceLow) "−" else "+"}${fmt1(abs(e.priceHigh - e.priceLow))} €/MWh.",
                    color = EColors.OnSand, fontFamily = Body, fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                Text("Сравнение на реални дни, не доказателство за причина: цената зависи и от товара, вноса и цената на газа.",
                    color = EColors.OnSand, fontFamily = Body, fontSize = 12.sp)
            }
        }

        Notice("Източници и метод",
            "Производство: ${m.genSource}, реално измерено по видове, ${m.genResolution?.let(::resLabel) ?: "—"}, сумирано в MWh за денонощие (София). " +
            "Цена: ENTSO-E ден напред, средна за деня. Времето: ${m.weatherSource}, средно за ${m.weatherPoints.joinToString(", ")} – " +
            "моделна оценка за изминалите дни, не измерване от станции. Връзките са корелация на Пирсън между дните (r от −1 до 1). " +
            "Изтеглено: ${m.retrievedAt.replace("T", " ").removeSuffix("Z")} UTC.")
    }
}

@Composable
private fun Box8(c: androidx.compose.ui.graphics.Color) =
    Spacer(Modifier.width(10.dp).height(10.dp).clip(RoundedCornerShape(3.dp)).background(c))

/** Bars = chosen source per day, line = chosen factor (own scale); tap selects a day. */
@Composable
private fun DualChart(bars: List<Double>, line: List<Double?>, selected: Int, barColor: androidx.compose.ui.graphics.Color, onPick: (Int) -> Unit) {
    val maxB = (bars.maxOrNull() ?: 1.0).coerceAtLeast(1e-9)
    val lv = line.filterNotNull()
    val lo = lv.minOrNull() ?: 0.0; val hi = lv.maxOrNull() ?: 1.0
    val span = (hi - lo).takeIf { it > 1e-9 } ?: 1.0
    val sand = EColors.Sand; val track = EColors.Track; val text = EColors.Text
    Canvas(Modifier.fillMaxWidth().height(190.dp).pointerInput(bars.size) {
        detectTapGestures { p -> onPick((p.x / size.width * bars.size).toInt().coerceIn(0, bars.lastIndex)) }
    }) {
        val n = bars.size; val slot = size.width / n; val h = size.height - 8f
        bars.forEachIndexed { i, v ->
            val bh = (v / maxB * h).toFloat()
            drawRoundRect(if (i == selected) text else barColor.copy(alpha = 0.85f), Offset(i * slot + slot * 0.15f, size.height - bh),
                Size(slot * 0.7f, bh), androidx.compose.ui.geometry.CornerRadius(4f, 4f))
        }
        val path = Path(); var started = false
        line.forEachIndexed { i, v ->
            if (v == null) { started = false; return@forEachIndexed }
            val x = i * slot + slot / 2; val y = (size.height - ((v - lo) / span * h).toFloat() - 4f)
            if (!started) { path.moveTo(x, y); started = true } else path.lineTo(x, y)
            drawCircle(sand, if (i == selected) 7f else 4f, Offset(x, y))
        }
        drawPath(path, sand, style = Stroke(width = 4f))
        drawLine(track, Offset(0f, size.height), Offset(size.width, size.height), 2f)
    }
}
