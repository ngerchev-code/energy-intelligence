package com.ngerchev.energy.ui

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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ngerchev.energy.data.EnergyParser
import com.ngerchev.energy.data.MarketData
import com.ngerchev.energy.logic.Balance
import com.ngerchev.energy.logic.Balances
import com.ngerchev.energy.logic.Knowledge
import com.ngerchev.energy.logic.Prices
import java.time.ZonedDateTime
import kotlin.math.abs

/** Home: one glance at the Bulgarian system, Europe, weather, news and the daily fact. */
@Composable
fun HomeScreen(data: MarketData, kb: Knowledge?, padding: PaddingValues, go: (Screen) -> Unit) {
    val feed = data.feed
    val now = ZonedDateTime.now(EnergyParser.SOFIA)
    val hours = Prices.hourly(data.prices30d, now.toLocalDate())
    val stats = Prices.stats(hours)
    val cur = hours.firstOrNull { it.hour == now.hour }

    LazyColumn(contentPadding = screenPadding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (feed != null && !feed.entsoeActive) item {
            Notice("ENTSO-E още не е свързан",
                "Данните са от резервния източник Energy-Charts. Добавете ENTSOE_TOKEN в GitHub Secrets, за да се " +
                    "включат товар, прогнози за ВЕИ и физически потоци. Състояние: Настройки.")
        }
        item {
            val names = feed?.europe?.associate { it.code to it.name }.orEmpty()
            val pn = remember(data.prices30d, feed) {
                val bgStart = data.prices30d.lastOrNull { !it.time.isAfter(now) }?.time
                val nb = listOf("RO", "GR").associate { c ->
                    (names[c] ?: c) to feed?.priceNow?.get(c)?.let { (t, v) ->
                        // only the same interval start counts (the neighbour may be hourly)
                        if (t != null && bgStart != null && !t.isAfter(bgStart)) v else null
                    }
                }
                com.ngerchev.energy.logic.PriceCheck.now(data.prices30d, now, nb)
            }
            Tile(radius = 30.dp, modifier = Modifier.clickable(role = Role.Button) { go(Screen.MARKET) }) {
                Label(pn?.let { "Цена сега · ${fmtHm(it.start)}–${fmtHm(it.end)} · ден напред" } ?: "Цена в България · днес")
                if (stats != null) {
                    val shown = pn?.value ?: stats.avg
                    Box(Modifier.fillMaxWidth().height(118.dp), contentAlignment = Alignment.BottomCenter) {
                        Gauge(shown, stats.min.eurMwh, stats.max.eurMwh,
                            Modifier.fillMaxWidth(0.62f).height(110.dp).offset(y = (-4).dp), stroke = 14.dp)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Num(fmt1(shown), 34.sp)
                            Label("€/MWh · ср ${fmt0(stats.avg)} · мин ${fmt0(stats.min.eurMwh)} · макс ${fmt0(stats.max.eurMwh)}")
                        }
                    }
                } else BodyText("Няма цени за днес.", EColors.Muted)
                if (pn != null) {
                    Spacer(Modifier.height(8.dp))
                    Text("ПРОВЕРКА НА ЦЕНАТА", color = EColors.Muted, fontFamily = Body, fontSize = 10.sp,
                        fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
                    pn.checks.forEach { c ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(when (c.ok) { true -> "✓"; false -> "!"; null -> "·" },
                                color = when (c.ok) { true -> EColors.Lime; false -> EColors.Coral; null -> EColors.Muted },
                                fontFamily = Body, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, modifier = Modifier.width(18.dp))
                            Text(c.label, color = EColors.Text, fontFamily = Body, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            Text(c.result, color = EColors.Muted, fontFamily = Body, fontSize = 11.sp,
                                style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
                        }
                    }
                }
                Fresh(Kind.DAY_AHEAD, feed?.pricesMeta, data.fetchedAt, "официален резултат на SDAC/IBEX през ENTSO-E")
            }
        }
        item {
            val load = feed?.loadActual?.lastOrNull()
            val gen = data.generation
            val gi = gen?.lastFilledIndex() ?: -1
            val genTotal = if (gen != null && gi >= 0) gen.series.sumOf { (it.values.getOrNull(gi) ?: 0.0).coerceAtLeast(0.0) } else null
            val fl = data.flows
            val fi = fl?.lastFilledIndex() ?: -1
            val net = if (fl != null && fi >= 0) fl.series.sumOf { it.values.getOrNull(fi) ?: 0.0 } else null
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StatRow {
                    MiniTile("Потребление", load?.let { fmt0(it.value) } ?: "—", "MW",
                        load?.let { "${measuredKind(it.time).label} · ${fmtHm(it.time)}" } ?: "нужен е ENTSO-E") { go(Screen.PRODUCTION) }
                    MiniTile("Производство", genTotal?.let { fmt0(it) } ?: "—", "MW",
                        gen?.times?.getOrNull(gi)?.let { "${measuredKind(it).label} · ${fmtHm(it)}" } ?: "") { go(Screen.PRODUCTION) }
                }
                StatRow {
                    MiniTile(if ((net ?: 0.0) >= 0) "Нетен внос" else "Нетен износ", net?.let { fmt0(abs(it)) } ?: "—", "MW",
                        fl?.times?.getOrNull(fi)?.let { "${feed?.flowsMeta?.kind?.let(::flowKind) ?: ""} · ${fmtHm(it)}" } ?: "",
                        bg = EColors.Sand, fg = EColors.OnSand) { go(Screen.TRADE) }
                    val eu = feed?.europe?.filter { it.today != null }?.sortedBy { it.today!!.avg }.orEmpty()
                    val rank = eu.indexOfFirst { it.code == "BG" }
                    MiniTile("BG в Европа", if (rank >= 0) "${rank + 1}/${eu.size}" else "—", "",
                        eu.firstOrNull()?.let { "най-евтино: ${it.name}" } ?: "", bg = EColors.Lime, fg = EColors.OnLime) { go(Screen.EUROPE) }
                }
            }
        }
        data.generation?.let { gen ->
            val gi = gen.lastFilledIndex()
            if (gi >= 0) item { MixTile(gen, gi, feed?.genMeta, data.mix30 != null, { go(Screen.MIX30) }) { go(Screen.PRODUCTION) } }
        }
        val balance = Balances.latest(data.generation, feed?.loadActual.orEmpty(), data.flows)
        if (balance != null) item { BalanceTile(balance, feed?.flowsMeta) { go(Screen.TRADE) } }
        if (feed != null && feed.entsoeActive) item { UnitsTile(feed, balance?.time) }
        item { BusinessTile(data.commodities) { go(Screen.BUSINESS) } }
        item { ArbTile(data.arbitrage) { go(Screen.ARB) } }
        item { MapTile(data) { go(Screen.POWERMAP) } }
        item {
            Tile(color = EColors.Sand, modifier = Modifier.clickable(role = Role.Button) { go(Screen.COMMAND) }) {
                Text("Strategic Command Center →", color = EColors.OnSand, fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Spacer(Modifier.height(4.dp))
                Text("90-дневен план, Investment Radar, форуми, BESS Lab и професионален профил.",
                    color = EColors.OnSand, fontFamily = Body, fontSize = 13.sp)
            }
        }
        item {
            Tile(color = EColors.Track, modifier = Modifier.clickable(role = Role.Button) { go(Screen.PVBESS) }) {
                Text("PV + BESS инвестиция →", color = EColors.Text, fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Spacer(Modifier.height(4.dp))
                Text("NPV, IRR, сценарии и чувствителност върху реалните цени за 12 месеца и реално слънце (PVGIS).",
                    color = EColors.Muted, fontFamily = Body, fontSize = 13.sp)
            }
        }
        val wx = feed?.weather.orEmpty()
        if (wx.isNotEmpty()) item {
            val impact = Weather.impact(wx)
            Tile(modifier = Modifier.clickable(role = Role.Button) { go(Screen.PRODUCTION) }) {
                SectionTitle("Времето и енергията", "следващите 24 ч.")
                BodyText(impact.text)
                Fresh(Kind.FORECAST, feed?.weatherMeta, feed?.weatherMeta?.retrievedAt,
                    impact.members.takeIf { it > 0 }?.let { "неопределеност от $it ансамблови члена" })
            }
        }
        val news = data.news
        if (news.isNotEmpty()) item {
            Tile {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Последни новини", color = EColors.Text, fontFamily = Body, fontWeight = FontWeight.Bold,
                        fontSize = 15.sp, modifier = Modifier.weight(1f))
                    Text("Всички →", color = EColors.Lime, fontFamily = Body, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable(role = Role.Button) { go(Screen.NEWS) }.padding(8.dp))
                }
                news.take(3).forEach { n -> NewsLine(n.title, "${n.source} · ${fmtTime(n.published)}") }
            }
        }
        val vision = news.filter { isVision(it) }
        if (vision.isNotEmpty()) item {
            Tile(color = EColors.Track) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("ENERGY VISION", color = EColors.Lime, fontFamily = Display, fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text("Още →", color = EColors.Text, fontFamily = Body, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable(role = Role.Button) { go(Screen.VISION) }.padding(8.dp))
                }
                vision.take(2).forEach { n -> NewsLine(n.title, "${n.maturity} · ${n.source}") }
            }
        }
        val fact = kb?.daily()
        if (fact != null) item {
            Tile(color = EColors.Lime, modifier = Modifier.clickable(role = Role.Button) { go(Screen.KNOWLEDGE) }) {
                Text("ЗНАЕТЕ ЛИ, ЧЕ...?", color = EColors.OnLime, fontFamily = Display, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                Text(fact.title, color = EColors.OnLime, fontFamily = Body, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(Modifier.height(4.dp))
                Text(fact.summary, color = EColors.OnLime, fontFamily = Body, fontSize = 13.sp)
            }
        }
        item { SourceNote(data) }
    }
}

fun flowKind(k: String) = when (k) { "physical" -> "физически"; "commercial" -> "търговски"; else -> k }

fun isVision(n: com.ngerchev.energy.data.NewsItem) =
    n.type != "Регулаторна промяна" && n.categories.any { it in VISION_CATS }

val VISION_CATS = setOf("Ядрен синтез", "Водород", "Батерии", "Слънчеви технологии", "Вятърни технологии",
    "Геотермална енергия", "AI и автоматизация", "Интелигентни мрежи", "Ядрена енергетика", "Водни технологии")

@Composable
private fun androidx.compose.foundation.layout.RowScope.MiniTile(
    label: String, value: String, unit: String, note: String,
    bg: Color = EColors.Tile, fg: Color = EColors.Text, onClick: () -> Unit,
) {
    Column(Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).background(bg)
        .clickable(role = Role.Button, onClick = onClick).padding(14.dp)) {
        Label(label, if (bg == EColors.Tile) EColors.Muted else fg)
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Num(value, 20.sp, fg)
            if (unit.isNotEmpty()) Text(" $unit", color = fg, fontSize = 11.sp, fontFamily = Body,
                modifier = Modifier.padding(bottom = 3.dp))
        }
        if (note.isNotEmpty()) Text(note, color = if (bg == EColors.Tile) EColors.Muted else fg, fontSize = 10.sp,
            fontFamily = Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun NewsLine(title: String, sub: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(title, color = EColors.Text, fontFamily = Body, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(sub, color = EColors.Muted, fontFamily = Body, fontSize = 11.sp)
    }
}


/** Energy mix at the latest measured interval (ENTSO-E actual generation per type). */
@Composable
private fun MixTile(gen: com.ngerchev.energy.data.SeriesSet, i: Int, meta: com.ngerchev.energy.data.Meta?, has30: Boolean, on30: () -> Unit, onOpen: () -> Unit) {
    val now = gen.series.mapNotNull { sr -> sr.values.getOrNull(i)?.let { sr to it } }.filter { it.second > 0.5 }
        .sortedByDescending { it.second }
    val total = now.sumOf { it.second }
    if (total <= 0) return
    val res = now.filter { isRenewable(it.first.id + " " + it.first.name) }.sumOf { it.second }
    val step = when (meta?.resolution) { "PT15M" -> "15 мин."; "PT30M" -> "30 мин."; "PT60M" -> "60 мин."; else -> meta?.resolution ?: "—" }
    Tile(modifier = Modifier.clickable(role = Role.Button, onClick = onOpen)) {
        SectionTitle("Енергиен микс · ${fmtHm(gen.times[i])}", "${fmt0(total)} MW")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Donut(now.map { (sr, v) -> sourceColor(sr.id + " " + sr.name) to v }, "${fmt0(res / total * 100)} %", "ВЕИ", 112.dp, 18.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                now.forEach { (sr, v) ->
                    Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Dot(sourceColor(sr.id + " " + sr.name), 8.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(sourceLabel(sr.id, sr.name), color = EColors.Text, fontFamily = Body, fontSize = 12.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("${fmt0(v)} MW", color = EColors.Text, fontFamily = Body, fontSize = 12.sp,
                            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
                        Text("${fmt0(v / total * 100)} %", color = EColors.Lime, fontFamily = Body, fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.width(38.dp),
                            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        val lagH = java.time.Duration.between(gen.times[i], ZonedDateTime.now(EnergyParser.SOFIA)).toMinutes() / 60.0
        Fresh(measuredKind(gen.times[i]), meta, gen.times[i], "интервал $step" +
            (if (lagH >= 2) " · последният публикуван час е отпреди ${fmt0(lagH)} ч." else ""))
        if (lagH >= 2) Label("ENTSO-E публикува производството по видове за България с няколко часа закъснение; " +
            "приложението показва последния измерен час, без да го представя като текущ.", EColors.Muted)
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(EColors.Lime)
            .clickable(role = Role.Button, onClick = on30).padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
            Text(if (has30) "Статистика за 30 дни · цена и време →" else "Статистика за 30 дни (очаква данни) →",
                color = EColors.OnLime, fontFamily = Body, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
    }
}


/** Production → home consumption → export, for one and the same hour. */
@Composable
private fun BalanceTile(b: Balance, flowsMeta: com.ngerchev.energy.data.Meta?, onOpen: () -> Unit) {
    Tile(modifier = Modifier.clickable(role = Role.Button, onClick = onOpen)) {
        SectionTitle("Баланс · ${fmtHm(b.time)}", "същия час")
        StatRow {
            Stat("Производство", fmt0(b.production), "MW")
            Stat("Потребление", fmt0(b.consumption), "MW")
        }
        Spacer(Modifier.height(8.dp))
        StatRow {
            if (b.surplus >= 0) Stat("Остава за износ", fmt0(b.surplus), "MW", EColors.OnLime, EColors.Lime)
            else Stat("Дефицит (внос)", fmt0(-b.surplus), "MW", EColors.OnSand, EColors.Sand)
            Stat("За страната", fmt0(b.domestic), "MW")
        }
        // Share of the production that stays at home vs. leaves (bar).
        if (b.production > 0) {
            val home = (b.domestic / b.production).toFloat().coerceIn(0f, 1f)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(EColors.Track)) {
                if (home > 0f) Box(Modifier.weight(home).height(8.dp).background(EColors.Sand))
                if (home < 1f) Box(Modifier.weight(1f - home).height(8.dp).background(EColors.Lime))
            }
            Spacer(Modifier.height(4.dp))
            Label("${fmt0(home * 100.0)} % от производството остава в България · ${fmt0((1 - home) * 100.0)} % излишък", EColors.Muted)
        }
        if (b.flows.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("Физически потоци", EColors.Text, Modifier.weight(1f))
                Label("износ ${fmt0(b.export)} · внос ${fmt0(b.import)} MW")
            }
            b.flows.sortedBy { it.second }.forEach { (n, v) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Dot(if (v < 0) EColors.Lime else EColors.Sand, 8.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(countryLabel(n, n), color = EColors.Text, fontFamily = Body, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Text(if (v < 0) "износ" else "внос", color = EColors.Muted, fontFamily = Body, fontSize = 11.sp)
                    Spacer(Modifier.width(8.dp))
                    Text("${fmt0(abs(v))} MW", color = EColors.Text, fontFamily = Body, fontSize = 12.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.width(72.dp),
                        style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
                }
            }
            val gap = b.residual
            if (abs(gap) >= 50) Label("Разлика ${fmt0(gap)} MW между производство + нетен внос и потреблението " +
                "(загуби, ПАВЕЦ помпи, непубликувани малки централи).", EColors.Muted)
        } else {
            Spacer(Modifier.height(8.dp))
            Label("Потоците за ${fmtHm(b.time)} още не са публикувани от ENTSO-E.", EColors.Muted)
        }
        Fresh(measuredKind(b.time), flowsMeta, b.time, "производство A75, товар A65, потоци A11")
    }
}

/** Output of each large unit (ENTSO-E 16.1.D) and how much of its installed capacity is free. */
@Composable
private fun UnitsTile(feed: com.ngerchev.energy.data.Feed, at: java.time.ZonedDateTime?) {
    var all by remember { mutableStateOf(false) }
    val now = Balances.unitsAt(feed.units, at).ifEmpty { Balances.unitsAt(feed.units, null) }
    Tile {
        val t = now.maxOfOrNull { it.time }
        SectionTitle("По централи${t?.let { " · " + fmtHm(it) } ?: ""}", if (now.isNotEmpty()) "${fmt0(now.sumOf { it.mw })} MW" else null)
        if (now.isEmpty()) {
            BodyText("Очаква данни: ENTSO-E още не е публикувал производството по блокове.", EColors.Muted, 13)
            return@Tile
        }
        Row {
            Label("Блок", modifier = Modifier.weight(1f))
            Label("произвежда", modifier = Modifier.width(76.dp))
            Label("свободни", modifier = Modifier.width(64.dp))
        }
        (if (all) now else now.take(8)).forEach { u ->
            Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(sourceColor(u.unit.type), 8.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(u.unit.name, color = EColors.Text, fontFamily = Body, fontSize = 12.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("${fmt0(u.mw)} MW", color = EColors.Text, fontFamily = Body, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(76.dp), style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
                    Text(u.free?.let { "${fmt0(it)} MW" } ?: "—", color = EColors.Muted, fontFamily = Body, fontSize = 12.sp,
                        modifier = Modifier.width(64.dp), style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
                }
                val load = u.load
                if (load != null) {
                    Spacer(Modifier.height(3.dp))
                    Row(Modifier.padding(start = 14.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(EColors.Track)) {
                        if (load > 0) Box(Modifier.weight(load.toFloat()).height(4.dp).background(sourceColor(u.unit.type)))
                        if (load < 1) Box(Modifier.weight((1 - load).toFloat()).height(4.dp))
                    }
                    Text(androidx.compose.ui.text.buildAnnotatedString {
                        append("${sourceLabel(u.unit.type, u.unit.type)} · ")
                        withStyle(androidx.compose.ui.text.SpanStyle(color = EColors.Lime, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)) {
                            append("${fmt0(load * 100)} %")
                        }
                        append(" от ${fmt0(u.unit.installed!!)} MW")
                    }, color = EColors.Muted, fontFamily = Body, fontSize = 11.sp, modifier = Modifier.padding(start = 14.dp),
                        style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
                } else Text("${sourceLabel(u.unit.type, u.unit.type)} · инсталирана мощност не е обявена",
                    color = EColors.Muted, fontFamily = Body, fontSize = 10.sp, modifier = Modifier.padding(start = 14.dp))
            }
        }
        if (now.size > 8) Text(if (all) "Скрий" else "Всички ${now.size} блока →", color = EColors.Lime, fontFamily = Body,
            fontWeight = FontWeight.Bold, fontSize = 13.sp,
            modifier = Modifier.clickable(role = Role.Button) { all = !all }.padding(vertical = 8.dp))
        feed.unitsNote?.let { Label(it, EColors.Muted) }
        Fresh(measuredKind(t), feed.unitsMeta, t, "производство по блок A73 · мощност A71")
    }
}


/** Energy business at a glance: Brent, Bulgarian gas exchange, diesel in Bulgaria; opens „Енергиен бизнес“. */
@Composable
private fun BusinessTile(c: com.ngerchev.energy.logic.Commodities?, open: () -> Unit) {
    Tile(modifier = Modifier.clickable(role = Role.Button, onClick = open)) {
        SectionTitle("Енергиен бизнес", "петрол · горива · газова борса · въглища · метали · кораби")
        if (c == null) { BodyText("Очаква данни от сървъра.", EColors.Muted, 13); return@Tile }
        StatRow {
            val brent = c.series("brent")?.last
            Stat("Brent", brent?.let { fmt1(it.second) } ?: "—", "USD/bbl")
            val gas = c.bgh["DA"]?.let { com.ngerchev.energy.logic.CommodityLogic.lastIndex(it) }?.first
            Stat("Газ BG", gas?.index?.let { fmt1(it) } ?: "—", "EUR/MWh")
            val diesel = c.fuels["BG"]?.get("diesel")?.withTax?.lastOrNull()
            Stat("Дизел BG", diesel?.let { fmt2(it.second) } ?: "—", "EUR/l")
        }
        Text("Brent: EIA · газ: Balkan Gas Hub (BGHSPOT) · дизел: ЕК Oil Bulletin. Всичко →", color = EColors.Muted,
            fontSize = 11.sp, fontFamily = Body, modifier = Modifier.padding(top = 8.dp))
    }
}


/** What a 1 MW / 2 MWh battery earned on the last full day and this month (day-ahead arbitrage scenario). */
@Composable
private fun ArbTile(a: com.ngerchev.energy.logic.Arbitrage?, open: () -> Unit) {
    val last = a?.history?.lastOrNull() ?: return
    Tile(modifier = Modifier.clickable(role = Role.Button, onClick = open)) {
        SectionTitle("Батерия · приход", "1 MW / 2 MWh · арбитраж ден напред · сценарий")
        StatRow {
            Stat("${last.day.substring(8, 10)}.${last.day.substring(5, 7)}", fmt0(last.rev1), "€", EColors.OnLime, EColors.Lime)
            Stat("Този месец", a.summary?.let { fmt0(it.month) } ?: "—", "€")
            Stat("Утре", a.tomorrow?.let { fmt0(it.rev1) } ?: "—", "€")
        }
        Text("Зареждане ${last.charge ?: "—"} · разреждане ${last.discharge ?: "—"} →", color = EColors.Muted,
            fontSize = 11.sp, fontFamily = Body, modifier = Modifier.padding(top = 8.dp))
    }
}


/** Opens the live power map: the largest plant now and the total of the big plants. */
@Composable
private fun MapTile(data: MarketData, open: () -> Unit) {
    val units = data.feed?.units.orEmpty()
    val t = com.ngerchev.energy.logic.PowerMap.timeline(units).lastOrNull() ?: return
    val plants = com.ngerchev.energy.logic.PowerMap.at(units, t)
    Tile(modifier = Modifier.clickable(role = Role.Button, onClick = open)) {
        SectionTitle("Карта на производството", "централи и обмен по граници · последни 24 ч.")
        StatRow {
            Stat("Големи централи", fmt0(plants.sumOf { it.mw }), "MW", EColors.OnLime, EColors.Lime)
            Stat("Работят", "${plants.count { it.mw > 1 }}", "от ${plants.size}")
        }
        Text("Отвори картата →", color = EColors.Muted, fontSize = 11.sp, fontFamily = Body, modifier = Modifier.padding(top = 8.dp))
    }
}
