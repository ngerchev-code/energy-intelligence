package com.ngerchev.energy.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ngerchev.energy.data.MarketData
import com.ngerchev.energy.logic.PlantNow
import com.ngerchev.energy.logic.PowerMap
import com.ngerchev.energy.logic.ShipLogic
import kotlinx.coroutines.delay
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.sqrt

private const val PM_LAT0 = 40.7
private const val PM_LAT1 = 44.6
private const val PM_LON0 = 21.6
private const val PM_LON1 = 29.0
private val HHMM = DateTimeFormatter.ofPattern("dd.MM HH:mm").withZone(ZoneId.of("Europe/Sofia"))

private fun plantColor(kind: String): Color = when (kind) {
    "nuclear" -> Color(0xFFB79CFF)
    "lignite" -> Color(0xFFB08968)
    "coal" -> Color(0xFF8D8D8D)
    "gas" -> Color(0xFFFFB454)
    "pumped" -> Color(0xFF4FC3F7)
    "hydro" -> Color(0xFF2F9BFF)
    else -> Color(0xFF9FB3A8)
}

private val KIND_LABEL = mapOf("nuclear" to "Ядрена", "lignite" to "Лигнитни въглища", "coal" to "Въглища", "gas" to "Газ",
    "pumped" to "ПАВЕЦ", "hydro" to "ВЕЦ")

/** „Карта на производството“: who produces how much, where, and what crosses the borders – with a 24-hour replay. */
@Composable
fun PowerMapScreen(data: MarketData, padding: PaddingValues) {
    val units = data.feed?.units.orEmpty()
    val times = remember(units) { PowerMap.timeline(units) }
    var idx by rememberSaveable(times.size) { mutableIntStateOf((times.size - 1).coerceAtLeast(0)) }
    var playing by remember { mutableStateOf(false) }
    var full by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var layers by rememberSaveable { mutableStateOf(LAYERS.map { it.first }.toSet().toList()) }
    var osmPick by remember { mutableStateOf<com.ngerchev.energy.logic.OsmPlant?>(null) }
    var facPick by remember { mutableStateOf<Pair<String?, com.ngerchev.energy.logic.Facility?>?>(null) }
    val infra = data.infra
    LaunchedEffect(playing, times.size) {
        while (playing && times.isNotEmpty()) {
            delay(220)
            idx = if (idx >= times.lastIndex) 0 else idx + 1
        }
    }
    LazyColumn(contentPadding = screenPadding(padding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (times.isEmpty()) {
            item { Notice("Очаква данни", "Данните по централи (ENTSO-E) още не са заредени. Обновете след малко.") }
            return@LazyColumn
        }
        val t = times[idx.coerceIn(0, times.lastIndex)]
        val plants = PowerMap.at(units, t)
        val flows = PowerMap.flowsAt(data.flows, t)
        val total = plants.sumOf { it.mw }
        item {
            Tile(padding = 12.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { SectionTitle("Производство · карта", "централи ≥ 100 MW · обмен по граници") }
                    Text("⛶  ЦЯЛ ЕКРАН", color = EColors.OnLime, fontSize = 11.sp, fontFamily = Body, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(EColors.Lime).clickable(role = Role.Button) { full = true }
                            .padding(horizontal = 10.dp, vertical = 7.dp))
                }
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 4.dp)) {
                    Num(fmt0(total), 30.sp, EColors.Lime)
                    Text("  MW от големите централи", color = EColors.Muted, fontSize = 12.sp, fontFamily = Body, modifier = Modifier.padding(bottom = 5.dp))
                }
                Spacer(Modifier.height(8.dp))
                LayerChips(layers, infra) { layers = it }
                Spacer(Modifier.height(6.dp))
                PowerCanvas(plants, flows, selected, Modifier.fillMaxWidth().aspectRatio(1.2f), infra, layers.toSet(),
                    { osmPick = it }, { facPick = it.key to it }) { selected = it }
                Text("Два пръста – увеличение (от ×2,5 – колони по блокове) · докосни централа – пълна информация", color = EColors.Muted,
                    fontSize = 10.sp, fontFamily = Body, modifier = Modifier.padding(top = 4.dp))
                Timeline(times, idx, playing, { idx = it; playing = false }) { playing = !playing }
                Legend()
            }
        }
        item { UnitsAnalysis(units, times, idx) { idx = it; playing = false } }
        item { GasInfraTile { facPick = it to null } }
        if (infra != null) item { AllObjectsTile(infra) }
        item {
            Tile(padding = 12.dp) {
                SectionTitle("Централи в момента", HHMM.format(t))
                plants.forEach { p ->
                    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { selected = p.plant.key }.padding(vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Dot(plantColor(p.plant.kind), 10.dp)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.plant.name, color = EColors.Text, fontSize = 13.sp, fontFamily = Body, fontWeight = FontWeight.SemiBold)
                            Text("${KIND_LABEL[p.plant.kind]} · работят ${p.running} от ${p.units.size} блока", color = EColors.Muted, fontSize = 11.sp, fontFamily = Body)
                        }
                        Num(fmt0(p.mw), 16.sp, if (p.mw > 1) EColors.Lime else EColors.Muted)
                        Text(" MW", color = EColors.Muted, fontSize = 10.sp, fontFamily = Body)
                    }
                }
                PowerMap.unplaced(units).takeIf { it.isNotEmpty() }?.let { u ->
                    Text("Блокове без координати на картата: ${u.joinToString { it.name }}", color = EColors.Muted, fontSize = 10.sp, fontFamily = Body)
                }
            }
        }
        if (flows.isNotEmpty()) item {
            Tile(padding = 12.dp) {
                SectionTitle("Обмен със съседите", "+ внос · − износ · физически потоци")
                val max = flows.values.maxOf { kotlin.math.abs(it) }.coerceAtLeast(1.0)
                flows.entries.sortedByDescending { kotlin.math.abs(it.value) }.forEach { (k, v) ->
                    ShareBar("${PowerMap.NEIGHBOUR_NAMES[k] ?: k} · ${if (v >= 0) "внос" else "износ"}", kotlin.math.abs(v), max,
                        if (v >= 0) EColors.Sky else EColors.Lime, "${fmt0(v)} MW")
                }
                Text("Нето: ${fmt0(flows.values.sum())} MW (${if (flows.values.sum() >= 0) "България внася" else "България изнася"})",
                    color = EColors.Text, fontSize = 12.sp, fontFamily = Body, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            }
        }
        item {
            Tile(padding = 12.dp) {
                SectionTitle("Какво показва картата")
                BodyText("Реално производство по блокове (ENTSO-E 16.1.D, 15 мин.) и физически потоци по граници (ENTSO-E 12.1.G, 1 ч.). " +
                    "Публикуват се само блоковете ≥ 100 MW; слънчевите, вятърните и малките централи са в общия микс по тип. " +
                    "ENTSO-E публикува данните с няколко часа закъснение – последната точка е от ${HHMM.format(times.last())}.", EColors.Muted, 11)
                BodyText("Местоположения: Global Energy Monitor и Wikipedia. Граници: Natural Earth (обществено достояние).", EColors.Muted, 10)
                data.feed?.unitsMeta?.let { m -> LinkText("ENTSO-E Transparency ↗", m.sourceUrl) }
            }
        }
    }
    if (full) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { full = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            val t = times[idx.coerceIn(0, times.lastIndex)]
            Column(Modifier.fillMaxSize().background(EColors.Bg).statusBarsPadding().navigationBarsPadding()) {
                Row(Modifier.fillMaxWidth().background(EColors.Tile).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(EColors.Lime)); Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("ПРОИЗВОДСТВО · КАРТА", color = EColors.Text, fontSize = 13.sp, fontFamily = Body, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        Text("${HHMM.format(t)} · ${fmt0(PowerMap.at(units, t).sumOf { it.mw })} MW", color = EColors.Muted, fontSize = 11.sp, fontFamily = Body)
                    }
                    Text("✕", color = EColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(EColors.Track).clickable(role = Role.Button) { full = false }
                            .padding(horizontal = 14.dp, vertical = 6.dp))
                }
                Box(Modifier.background(EColors.Tile).padding(horizontal = 8.dp)) { LayerChips(layers, infra) { layers = it } }
                PowerCanvas(PowerMap.at(units, t), PowerMap.flowsAt(data.flows, t), selected, Modifier.fillMaxWidth().weight(1f), infra, layers.toSet(),
                    { osmPick = it }, { facPick = it.key to it }) { selected = it }
                Column(Modifier.background(EColors.Tile).padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Timeline(times, idx, playing, { idx = it; playing = false }) { playing = !playing }
                    Legend()
                }
            }
        }
    }
    osmPick?.let { o -> OsmPlantSheet(o) { osmPick = null } }
    facPick?.let { (k, f) -> FacilitySheet(k, f, data.commodities) { facPick = null } }
    selected?.let { key -> PowerMap.PLANTS.firstOrNull { it.key == key } }?.let { pl ->
        PlantSheet(pl, data, times, idx) { selected = null }
    }
}

@Composable
private fun Legend() {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf("nuclear", "lignite", "gas", "pumped", "hydro").forEach { k ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(plantColor(k), 8.dp); Spacer(Modifier.width(3.dp))
                Text(KIND_LABEL[k] ?: k, color = EColors.Muted, fontSize = 10.sp, fontFamily = Body)
            }
        }
    }
}

@Composable
private fun Timeline(times: List<java.time.ZonedDateTime>, idx: Int, playing: Boolean, onSeek: (Int) -> Unit, onPlay: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(if (playing) "❚❚" else "▶", color = EColors.OnLime, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(EColors.Lime).clickable(role = Role.Button, onClick = onPlay)
                .padding(horizontal = 12.dp, vertical = 6.dp))
        Spacer(Modifier.width(8.dp))
        Slider(value = idx.toFloat(), onValueChange = { onSeek(it.toInt()) }, valueRange = 0f..(times.lastIndex.coerceAtLeast(1)).toFloat(),
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(thumbColor = EColors.Lime, activeTrackColor = EColors.Lime, inactiveTrackColor = EColors.Track))
    }
    Row(Modifier.fillMaxWidth()) {
        Text(HHMM.format(times.first()), color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, modifier = Modifier.weight(1f))
        Text(HHMM.format(times[idx.coerceIn(0, times.lastIndex)]), color = EColors.Text, fontSize = 12.sp, fontFamily = Body, fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Text(HHMM.format(times.last()), color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, modifier = Modifier.weight(1f),
            textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}

@Composable
private fun PlantCard(p: PlantNow, units: List<com.ngerchev.energy.data.GenUnit>, times: List<java.time.ZonedDateTime>, idx: Int) {
    Tile(padding = 12.dp) {
        SectionTitle(p.plant.name, "${KIND_LABEL[p.plant.kind]} · ${fmt0(p.mw)} MW · ${HHMM.format(times[idx.coerceIn(0, times.lastIndex)])}")
        p.units.forEach { (n, v) -> KeyValue(n, v?.let { "${fmt0(it)} MW" } ?: "няма данни") }
        // 24 h of the whole plant
        val own = units.filter { PowerMap.plantOf(it.name) == p.plant }
        val series = times.map { t -> HHMM.format(t) to PowerMap.at(own, t).sumOf { it.mw } }
        if (series.size > 1) TrendChart(series, plantColor(p.plant.kind), "MW", 110)
    }
}

/** The map: neighbours and Bulgaria, plants as pulsing circles sized by output, border flows as labelled arrows. */
@Composable
private fun PowerCanvas(plants: List<PlantNow>, flows: Map<String, Double>, selected: String?, modifier: Modifier,
                        infra: com.ngerchev.energy.logic.Infra? = null, layers: Set<String> = setOf("big"),
                        onPickOsm: (com.ngerchev.energy.logic.OsmPlant) -> Unit = {}, onPickFac: (com.ngerchev.energy.logic.Facility) -> Unit = {},
                        onPick: (String?) -> Unit) {
    val facilities = remember(infra) { infra?.facilities.orEmpty() + com.ngerchev.energy.logic.InfraLogic.EXTRA }
    val osmVisible = remember(infra, layers) { infra?.plants.orEmpty().filter { it.kind != "nuclear" && osmLayer(it.kind) in layers } }
    val ctx = LocalContext.current
    val region = remember { runCatching { PowerMap.parseRegion(ctx.assets.open("bg_region.txt").bufferedReader().readText()) }.getOrDefault(emptyList()) }
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart), label = "p")
    var scale by remember { mutableFloatStateOf(1f) }
    var off by remember { mutableStateOf(Offset.Zero) }
    val measurer = rememberTextMeasurer()
    val lt = Palette.light
    val bgFill = if (lt) Color(0xFFF6F2E6) else Color(0xFF2C4038); val other = if (lt) Color(0xFFE2E7E2) else Color(0xFF1E2B2B); val line = if (lt) Color(0xFFAFBDB8) else Color(0xFF4A5C56); val sea = if (lt) Color(0xFFCDE5F4) else Color(0xFF10324A); val text = EColors.Text; val muted = EColors.Muted
    val small = TextStyle(color = text, fontSize = 10.sp, fontFamily = Body, fontWeight = FontWeight.Bold)
    val tiny = TextStyle(color = muted, fontSize = 9.sp, fontFamily = Body)
    val maxMw = (plants.maxOfOrNull { it.mw } ?: 1.0).coerceAtLeast(500.0)
    Box(modifier.clip(RoundedCornerShape(8.dp)).border(1.dp, EColors.Line, RoundedCornerShape(8.dp)).background(sea).clipToBounds()) {
        // static layer: borders, pipelines, every OSM object, gas/oil facilities (redrawn only on pan/zoom, not by the pulse)
        Canvas(Modifier.fillMaxSize()) {
            val p = ShipLogic.Projection(PM_LAT0, PM_LAT1, PM_LON0, PM_LON1, size.width, size.height)
            val dp = density
            withTransform({ translate(off.x, off.y); scale(scale, scale, Offset.Zero) }) {
                region.forEach { (iso, ring) ->
                    val path = Path()
                    ring.forEachIndexed { i, (lo, la) -> if (i == 0) path.moveTo(p.x(lo), p.y(la)) else path.lineTo(p.x(lo), p.y(la)) }
                    path.close()
                    drawPath(path, if (iso == "BG") bgFill else other)
                    drawPath(path, if (iso == "BG") EColors.Lime.copy(alpha = 0.5f) else line, style = Stroke(width = (if (iso == "BG") 1.6f else 1f) / scale))
                }
                if ("gas" in layers) infra?.pipelines?.forEach { pl ->
                    if (pl.coords.size < 2) return@forEach
                    val path = Path()
                    pl.coords.forEachIndexed { i, (lo, la) -> if (i == 0) path.moveTo(p.x(lo), p.y(la)) else path.lineTo(p.x(lo), p.y(la)) }
                    drawPath(path, if (pl.substance == "oil") Color(0xFFD84315) else Color(0xCCFFB454), style = Stroke(width = 1.6f * dp / scale))
                }
                osmVisible.forEach { o ->
                    val r = if (o.turbine) 1.4f * dp else (2.2f * dp + 1.1f * dp * sqrt(((o.mw ?: 1.0).coerceIn(0.0, 400.0)).toFloat()) / 2f)
                    drawCircle(osmKindColor(o.kind).copy(alpha = if (o.turbine) 0.9f else 0.8f), r / scale, Offset(p.x(o.lon), p.y(o.lat)))
                }
                if ("gas" in layers) facilities.forEach { f ->
                    val s = (if (f.key != null) 7f else 4.5f) * dp / scale
                    drawRect(facilityColor(f.kind), Offset(p.x(f.lon) - s / 2, p.y(f.lat) - s / 2), androidx.compose.ui.geometry.Size(s, s))
                }
            }
            if ("gas" in layers) facilities.filter { it.key != null }.forEach { f ->
                mapText(measurer, f.name ?: "", Offset(p.x(f.lon) * scale + off.x + 6 * dp, p.y(f.lat) * scale + off.y - 6 * dp),
                    TextStyle(color = Color(0xFFFFCC80), fontSize = 9.sp, fontFamily = Body, fontWeight = FontWeight.Bold), 220 * dp)
            }
        }
        Canvas(Modifier.fillMaxSize()
            .pointerInput(Unit) {
                detectTransformGestures { c, pan, zoom, _ ->
                    val ns = (scale * zoom).coerceIn(1f, 8f); off = (off - c) * (ns / scale) + c + pan; scale = ns
                }
            }
            .pointerInput(plants, layers, infra) {
                detectTapGestures { tap ->
                    val p = ShipLogic.Projection(PM_LAT0, PM_LAT1, PM_LON0, PM_LON1, size.width.toFloat(), size.height.toFloat())
                    fun d2(x: PlantNow): Float {
                        val px = p.x(x.plant.lon) * scale + off.x; val py = p.y(x.plant.lat) * scale + off.y
                        return (px - tap.x) * (px - tap.x) + (py - tap.y) * (py - tap.y)
                    }
                    fun dd(la: Double, lo: Double): Float {
                        val px = p.x(lo) * scale + off.x; val py = p.y(la) * scale + off.y
                        return (px - tap.x) * (px - tap.x) + (py - tap.y) * (py - tap.y)
                    }
                    val near = if ("big" in layers) plants.minByOrNull(::d2) else null
                    val fac = if ("gas" in layers) facilities.minByOrNull { dd(it.lat, it.lon) } else null
                    val osm = osmVisible.minByOrNull { dd(it.lat, it.lon) }
                    val lim = (28 * density) * (28 * density)
                    when {
                        near != null && d2(near) < 56f * 56f -> onPick(near.plant.key)
                        fac != null && dd(fac.lat, fac.lon) < lim -> onPickFac(fac)
                        osm != null && dd(osm.lat, osm.lon) < lim -> onPickOsm(osm)
                        else -> onPick(null)
                    }
                }
            }) {
            val p = ShipLogic.Projection(PM_LAT0, PM_LAT1, PM_LON0, PM_LON1, size.width, size.height)
            withTransform({ translate(off.x, off.y); scale(scale, scale, Offset.Zero) }) {
                if ("big" in layers) plants.forEach { pl ->
                    val c = plantColor(pl.plant.kind)
                    val o = Offset(p.x(pl.plant.lon), p.y(pl.plant.lat))
                    val r = (6f + 34f * sqrt((pl.mw / maxMw).toFloat())) / scale
                    if (pl.mw > 1) {
                        drawCircle(c.copy(alpha = 0.35f * (1 - pulse)), r * (1f + pulse * 0.9f), o)
                        drawCircle(c.copy(alpha = 0.85f), r, o)
                    } else {
                        drawCircle(c.copy(alpha = 0.6f), 5f / scale, o, style = Stroke(1.5f / scale))
                    }
                    if (pl.plant.key == selected) drawCircle(text, r + 4f / scale, o, style = Stroke(2f / scale))
                }
            }
            // labels in screen space (sizes in dp so they read the same on every screen density)
            val dp = density
            if ("big" in layers) plants.forEach { pl ->
                val x = p.x(pl.plant.lon) * scale + off.x; val y = p.y(pl.plant.lat) * scale + off.y
                if (scale < 2.5f) {
                    if (pl.mw > 1) mapText(measurer, "${fmt0(pl.mw)} MW", Offset(x + 8 * dp, y - 8 * dp), small)
                    if (scale > 1.6f) mapText(measurer, pl.plant.name, Offset(x + 8 * dp, y + 6 * dp), tiny)
                } else {
                    // zoomed in: a column chart of the plant's units next to the plant
                    val n = pl.units.size.coerceAtLeast(1)
                    val bw = 10 * dp; val gap = 4 * dp; val hMax = 54 * dp
                    val w = n * bw + (n - 1) * gap + 16 * dp
                    val left = x + 12 * dp; val top = y - hMax / 2 - 30 * dp
                    if (left < size.width && top < size.height && left + w > 0 && top + hMax + 60 * dp > 0) {
                        drawRoundRect(Color(0xE6101614), Offset(left, top), androidx.compose.ui.geometry.Size(w.coerceAtLeast(150 * dp), hMax + 58 * dp),
                            androidx.compose.ui.geometry.CornerRadius(6 * dp))
                        mapText(measurer, pl.plant.name, Offset(left + 8 * dp, top + 4 * dp), tiny, w.coerceAtLeast(150 * dp))
                        mapText(measurer, "${fmt0(pl.mw)} MW", Offset(left + 8 * dp, top + 16 * dp), small)
                        val ref = pl.units.maxOf { it.second ?: 0.0 }.coerceAtLeast(1.0).let { m -> if (pl.plant.kind == "nuclear") maxOf(m, 1050.0) else maxOf(m, 230.0) }
                        val base = top + 30 * dp + hMax
                        pl.units.forEachIndexed { k, (n2, v) ->
                            val bx = left + 8 * dp + k * (bw + gap)
                            val h = (((v ?: 0.0) / ref).toFloat().coerceIn(0f, 1f) * hMax).coerceAtLeast(2 * dp)
                            val on = (v ?: 0.0) > 1.0
                            drawRect(Color(0xFF26332D), Offset(bx, base - hMax), androidx.compose.ui.geometry.Size(bw, hMax))
                            drawRect(if (on) plantColor(pl.plant.kind) else Color(0xFF5A6660), Offset(bx, base - h), androidx.compose.ui.geometry.Size(bw, h))
                            mapText(measurer, com.ngerchev.energy.logic.PowerStats.unitLabel(n2).filter { it.isDigit() }, Offset(bx, base + 2 * dp), tiny, bw + gap)
                        }
                    }
                }
            }
            flows.forEach { (k, v) ->
                val a = PowerMap.NEIGHBOUR_ANCHORS[k] ?: return@forEach
                val x = p.x(a.second) * scale + off.x; val y = p.y(a.first) * scale + off.y
                val imp = v >= 0
                mapText(measurer, "${PowerMap.NEIGHBOUR_NAMES[k] ?: k}\n${if (imp) "▶ внос" else "◀ износ"} ${fmt0(kotlin.math.abs(v))} MW",
                    Offset(x - 40 * dp, y - 14 * dp), TextStyle(color = if (imp) Color(0xFF8EC5FF) else Color(0xFFC6F432), fontSize = 10.sp, fontFamily = Body, fontWeight = FontWeight.Bold))
            }
        }
        if (scale > 1.01f) Text("⟲ 1:1", color = EColors.OnLime, fontSize = 11.sp, fontFamily = Body, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).clip(RoundedCornerShape(5.dp)).background(EColors.Lime)
                .clickable(role = Role.Button) { scale = 1f; off = Offset.Zero }.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}


/** Map layer of an OSM object kind. */
fun osmLayer(kind: String) = when (kind) { "solar" -> "solar"; "wind" -> "wind"; "hydro" -> "hydro"; "battery" -> "battery"; else -> "thermal" }

val LAYERS = listOf("big" to "На живо ≥100 MW", "solar" to "Слънце", "wind" to "Вятър", "hydro" to "ВЕЦ", "thermal" to "ТЕЦ / газ / био",
    "battery" to "Батерии", "gas" to "Газ и нефт")

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun LayerChips(on: List<String>, infra: com.ngerchev.energy.logic.Infra?, onChange: (List<String>) -> Unit) {
    val counts = infra?.plants.orEmpty().groupBy { osmLayer(it.kind) }.mapValues { it.value.size }
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(vertical = 6.dp)) {
        LAYERS.forEach { (k, l) ->
            val n = counts[k]
            Chip(if (n != null) "$l · $n" else l, k in on) { onChange(if (k in on) on - k else on + k) }
        }
    }
}

@Composable
private fun GasInfraTile(open: (String) -> Unit) {
    Tile(padding = 12.dp) {
        SectionTitle("Газ и нефт", "газопроводи, хранилище, рафинерия, LNG · докосни за подробности")
        listOf("balkan_stream", "igb", "chiren", "neftochim", "alexandroupolis").forEach { k ->
            val f = com.ngerchev.energy.logic.InfraLogic.FACTS[k] ?: return@forEach
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { open(k) }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).background(facilityColor(when (k) { "chiren" -> "storage"; "neftochim" -> "refinery"; "alexandroupolis" -> "lng"; else -> "compressor" })))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(f.title, color = EColors.Text, fontSize = 13.sp, fontFamily = Body, fontWeight = FontWeight.SemiBold)
                    Text(f.facts.firstOrNull { it.first.startsWith("Капацитет") || it.first.startsWith("Работен") }?.second ?: f.type,
                        color = EColors.Muted, fontSize = 11.sp, fontFamily = Body, maxLines = 1)
                }
                Text("›", color = EColors.Muted, fontSize = 18.sp)
            }
        }
    }
}

@Composable
private fun AllObjectsTile(infra: com.ngerchev.energy.logic.Infra) {
    val s = com.ngerchev.energy.logic.InfraLogic.summary(infra.plants)
    Tile(padding = 12.dp) {
        SectionTitle("Всички енергийни обекти", "${infra.plants.size} обекта · OpenStreetMap")
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            listOf("ВИД" to 1.6f, "ОБЕКТИ" to 0.8f, "ПЕРКИ" to 0.7f, "MW (въведени)" to 1f).forEachIndexed { i, (h, w) ->
                Text(h, color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, fontWeight = FontWeight.Bold,
                    textAlign = if (i == 0) androidx.compose.ui.text.style.TextAlign.Start else androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(w))
            }
        }
        s.entries.sortedByDescending { it.value.first + it.value.second }.forEach { (k, v) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1.6f), verticalAlignment = Alignment.CenterVertically) {
                    Dot(osmKindColor(k), 8.dp); Spacer(Modifier.width(6.dp))
                    Text(com.ngerchev.energy.logic.InfraLogic.KIND_BG[k] ?: k, color = EColors.Text, fontSize = 12.sp, fontFamily = Body)
                }
                Text("${v.first}", color = EColors.Text, fontSize = 12.sp, fontFamily = Body, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(0.8f))
                Text(if (v.second > 0) "${v.second}" else "—", color = EColors.Text, fontSize = 12.sp, fontFamily = Body, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(0.7f))
                Text(if (v.third > 0) fmt0(v.third) else "—", color = EColors.Lime, fontSize = 12.sp, fontFamily = Body, fontWeight = FontWeight.Bold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(1f))
            }
        }
        BodyText("„MW (въведени)“ е сумата само на обектите с въведена мощност в OSM – не е пълната инсталирана мощност на страната. " +
            "Батериите (BESS) почти не са въведени в OSM и затова са непълни. Данните се обновяват веднъж дневно.", EColors.Muted, 10)
        LinkText("Open Infrastructure Map – България ↗", "https://openinframap.org/stats/area/Bulgaria")
        Text("© OpenStreetMap contributors, ODbL", color = EColors.Muted, fontSize = 10.sp, fontFamily = Body)
    }
}
