@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.ngerchev.energy.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ngerchev.energy.logic.Ship
import com.ngerchev.energy.logic.ShipLogic
import com.ngerchev.energy.logic.Ships
import java.time.Instant

// Map box: Black Sea, Straits, Aegean, Eastern Mediterranean.
private const val LAT0 = 30.0
private const val LAT1 = 47.5
private const val LON0 = 18.5
private const val LON1 = 42.5

/** Cities shown on the map for orientation (rounded city coordinates, not terminal positions). */
private val CITIES = listOf(
    Triple("Бургас", 42.50, 27.47), Triple("Варна", 43.21, 27.91), Triple("Констанца", 44.17, 28.64),
    Triple("Одеса", 46.48, 30.73), Triple("Новоросийск", 44.72, 37.77), Triple("Истанбул", 41.01, 28.98),
    Triple("Александруполис", 40.85, 25.87), Triple("Пирея", 37.94, 23.65), Triple("Джейхан", 36.88, 35.93),
    Triple("Батуми", 41.64, 41.64),
)

private fun kindColor(kind: String): Color = when (kind) {
    "lng" -> Color(0xFF8EC5FF); "lpg" -> Color(0xFFF2E9DC); "oil" -> Color(0xFFFF8A6B); else -> Color(0xFF9FB3A8)
}

/** Tankers and LNG/LPG carriers from live AIS; tap a ship for its route and data. */
@Composable
fun ShipsScreen(s: Ships?, padding: PaddingValues) {
    val ctx = LocalContext.current
    val coast = remember { runCatching { ShipLogic.parseCoast(ctx.assets.open("coast_bs_med.txt").bufferedReader().readText()) }.getOrDefault(emptyList()) }
    var filter by rememberSaveable { mutableStateOf("all") }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val now = remember(s) { Instant.now() }
    val ships = s?.ships.orEmpty().filter { filter == "all" || it.kind == filter }
    LazyColumn(contentPadding = screenPadding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { LiveVesselMap() }
        if (s?.ships.orEmpty().isNotEmpty()) item {
            Tile {
                SectionTitle("Танкери и LNG кораби", "Черно море · Проливите · Егейско · Източно Средиземно")
                val kinds = listOf("all" to "Всички", "lng" to "LNG", "lpg" to "LPG", "oil" to "Нефт")
                TabsBar(kinds.map { (k, l) -> "$l ${s?.ships.orEmpty().count { k == "all" || it.kind == k }}" },
                    kinds.indexOfFirst { it.first == filter }.coerceAtLeast(0)) { filter = kinds[it].first }
                Spacer(Modifier.height(10.dp))
                ShipMap(coast, ships, selected) { selected = it }
                Text("Два пръста – мащаб и местене · докосни кораб – маршрут 48 ч.", color = EColors.Muted, fontSize = 10.sp,
                    fontFamily = Body, modifier = Modifier.padding(top = 6.dp))
            }
        }
        when {
            s == null || s.status == "no_key" -> Unit
            s.status == "error" -> item { Notice("Последното свързване с AIS е неуспешно", s.message ?: "", EColors.Track) }
        }
        val sel = ships.firstOrNull { it.mmsi == selected }
        if (sel != null) item { ShipCard(sel, now) }
        if (ships.isNotEmpty()) item { SectionTitle("Кораби", "${ships.size} с позиция за последните 48 ч. · ${s?.registry ?: 0} разпознати танкера") }
        items(ships.take(60), key = { it.mmsi }) { sh ->
            val age = ShipLogic.ageHours(sh.last.time, now)
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (sh.mmsi == selected) EColors.Track else EColors.Tile)
                .border(1.dp, EColors.Line, RoundedCornerShape(8.dp)).clickable(role = Role.Button) { selected = sh.mmsi }
                .padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Dot(kindColor(sh.kind), 10.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(sh.name, color = EColors.Text, fontSize = 14.sp, fontFamily = Body, fontWeight = FontWeight.Bold)
                    Text(listOfNotNull(sh.kindLabel, sh.destination?.let { "→ $it" }).joinToString(" · "), color = EColors.Muted,
                        fontSize = 11.sp, fontFamily = Body)
                }
                Text(age?.let { if (it < 1) "${(it * 60).toInt()} мин" else "${fmt0(it)} ч" } ?: "—", color = EColors.Muted, fontSize = 11.sp, fontFamily = Body)
            }
        }
        s?.src?.let { src -> item { Tile { SourceLine(src); BodyText("Карта: Natural Earth (обществено достояние).", EColors.Muted, 10) } } }
    }
}

@Composable
private fun ShipCard(sh: Ship, now: Instant) {
    Tile {
        SectionTitle(sh.name, sh.kindLabel + " · автоматично разпознат")
        val l = sh.last
        KeyValue("Последен сигнал", ShipLogic.ageHours(l.time, now)?.let { "преди ${fmt1(it)} ч (${l.time.take(16).replace('T', ' ')} UTC)" } ?: l.time)
        KeyValue("Позиция", "${fmt2(l.lat)}° с.ш., ${fmt2(l.lon)}° и.д.")
        l.sog?.let { KeyValue("Скорост", "${fmt1(it)} възела") }
        sh.destination?.let { KeyValue("Обявено пристанище", it) }
        sh.draught?.let { KeyValue("Газене", "${fmt1(it)} м") }
        sh.length?.let { KeyValue("Дължина", "${fmt0(it)} м") }
        sh.imo?.let { KeyValue("IMO", "$it") }
        KeyValue("MMSI", sh.mmsi)
        KeyValue("Точки от маршрута", "${sh.track.size} за последните 48 ч")
        BodyText("Пристанището е въведено от екипажа в AIS и може да е неточно.", EColors.Muted, 11)
    }
}

@Composable
private fun ShipMap(coast: List<List<Pair<Double, Double>>>, ships: List<Ship>, selected: String?, onPick: (String?) -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var off by remember { mutableStateOf(Offset.Zero) }
    val land = EColors.Track; val shore = EColors.Line; val sea = EColors.Bg; val muted = EColors.Muted; val text = EColors.Text
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = muted, fontSize = 9.sp, fontFamily = Body)
    Box(Modifier.fillMaxWidth().aspectRatio(1.15f).clip(RoundedCornerShape(8.dp)).border(1.dp, EColors.Line, RoundedCornerShape(8.dp))
        .background(sea).clipToBounds()) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(1.15f)
            .pointerInput(Unit) {
                detectTransformGestures { c, pan, zoom, _ ->
                    val ns = (scale * zoom).coerceIn(1f, 10f)
                    off = (off - c) * (ns / scale) + c + pan
                    scale = ns
                }
            }
            .pointerInput(ships) {
                detectTapGestures { tap ->
                    val p = ShipLogic.Projection(LAT0, LAT1, LON0, LON1, size.width.toFloat(), size.height.toFloat())
                    fun d2(sh: Ship): Float {
                        val x = p.x(sh.last.lon) * scale + off.x; val y = p.y(sh.last.lat) * scale + off.y
                        return (x - tap.x) * (x - tap.x) + (y - tap.y) * (y - tap.y)
                    }
                    val pick = ships.minByOrNull(::d2)
                    onPick(if (pick != null && d2(pick) < 48f * 48f) pick.mmsi else null)
                }
            }) {
            val p = ShipLogic.Projection(LAT0, LAT1, LON0, LON1, size.width, size.height)
            // faint graticule every 5 degrees
            withTransform({ translate(off.x, off.y); scale(scale, scale, Offset.Zero) }) {
                var lon = 20.0
                while (lon <= 40.0) { drawLine(shore.copy(alpha = 0.35f), Offset(p.x(lon), p.y(LAT1)), Offset(p.x(lon), p.y(LAT0)), 0.6f / scale); lon += 5.0 }
                var lat = 30.0
                while (lat <= 45.0) { drawLine(shore.copy(alpha = 0.35f), Offset(p.x(LON0), p.y(lat)), Offset(p.x(LON1), p.y(lat)), 0.6f / scale); lat += 5.0 }
                coast.forEach { ring ->
                    val path = Path()
                    ring.forEachIndexed { i, (lo, la) -> if (i == 0) path.moveTo(p.x(lo), p.y(la)) else path.lineTo(p.x(lo), p.y(la)) }
                    path.close()
                    drawPath(path, land)
                    drawPath(path, shore, style = Stroke(width = 1.2f / scale))
                }
                ships.forEach { sh ->
                    val c = kindColor(sh.kind)
                    if (sh.mmsi == selected && sh.track.size > 1) {
                        val tr = Path()
                        sh.track.forEachIndexed { i, q -> if (i == 0) tr.moveTo(p.x(q.lon), p.y(q.lat)) else tr.lineTo(p.x(q.lon), p.y(q.lat)) }
                        drawPath(tr, c, style = Stroke(width = 2.5f / scale, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f / scale, 5f / scale))))
                    }
                    val r = (if (sh.mmsi == selected) 7f else 4.5f) / scale
                    drawCircle(c.copy(alpha = 0.25f), r * 2.2f, Offset(p.x(sh.last.lon), p.y(sh.last.lat)))
                    drawCircle(c, r, Offset(p.x(sh.last.lon), p.y(sh.last.lat)))
                    if (sh.mmsi == selected) drawCircle(text, r + 3f / scale, Offset(p.x(sh.last.lon), p.y(sh.last.lat)), style = Stroke(1.5f / scale))
                }
            }
            // city markers and labels in screen space, so text stays readable at any zoom
            CITIES.forEach { (name, lat, lon) ->
                val x = p.x(lon) * scale + off.x; val y = p.y(lat) * scale + off.y
                if (x in -20f..size.width + 20f && y in -20f..size.height + 20f) {
                    drawCircle(muted, 2.5f, Offset(x, y))
                    drawText(measurer, name, Offset(x + 5f, y - 14f), labelStyle)
                }
            }
        }
        Row(Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(5.dp)).background(EColors.Tile.copy(alpha = 0.85f))
            .padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("lng" to "LNG", "lpg" to "LPG", "oil" to "Нефт").forEach { (k, l) ->
                Dot(kindColor(k), 7.dp); Spacer(Modifier.width(3.dp))
                Text("$l ${ships.count { it.kind == k }}", color = EColors.Text, fontSize = 10.sp, fontFamily = Body, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
            }
        }
        if (scale > 1.01f) Text("⟲ 1:1", color = EColors.OnLime, fontSize = 11.sp, fontFamily = Body, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).clip(RoundedCornerShape(5.dp)).background(EColors.Lime)
                .clickable(role = Role.Button) { scale = 1f; off = Offset.Zero }.padding(horizontal = 8.dp, vertical = 4.dp))
        if (ships.isEmpty()) Text("НЯМА ПОЗИЦИИ", color = EColors.Muted, fontSize = 11.sp, fontFamily = Body, fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp, modifier = Modifier.align(Alignment.Center))
    }
}


/** Sea regions for the live map: name, centre latitude, centre longitude, zoom. */
private data class SeaRegion(val name: String, val lat: Double, val lon: Double, val zoom: Int)

private val REGIONS = listOf(
    SeaRegion("Регион", 41.6, 29.5, 5),
    SeaRegion("Черно море", 43.4, 34.0, 6),
    SeaRegion("Бургас · Варна", 42.85, 28.0, 9),
    SeaRegion("Босфор", 41.1, 29.05, 11),
    SeaRegion("Дарданели", 40.2, 26.4, 10),
    SeaRegion("Александруполис", 40.8, 25.9, 10),
    SeaRegion("Егейско", 38.6, 25.0, 7),
    SeaRegion("Дунав", 43.75, 25.5, 8),
    SeaRegion("Джейхан", 36.85, 35.8, 9),
)

private fun vesselHtml(r: SeaRegion, fullHeight: Boolean, fixedHeight: Int): String = """<!DOCTYPE html><html><head>
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1">
<style>html,body{margin:0;padding:0;background:#0b0d0c;overflow:hidden}</style></head><body>
<script type="text/javascript">
var width="100%"; var height=${if (fullHeight) "String(window.innerHeight)" else "\"$fixedHeight\""};
var latitude="${r.lat}"; var longitude="${r.lon}"; var zoom="${r.zoom}"; var names=${r.zoom >= 9};
</script>
<script type="text/javascript" src="https://www.vesselfinder.com/aismap.js"></script>
</body></html>"""

@android.annotation.SuppressLint("SetJavaScriptEnabled")
private fun vesselWebView(ctx: android.content.Context): android.webkit.WebView = android.webkit.WebView(ctx).apply {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    setBackgroundColor(android.graphics.Color.parseColor("#0B0D0C"))
    webViewClient = object : android.webkit.WebViewClient() {
        // links inside the map (ship pages, ads) open in the browser, not inside the app
        override fun shouldOverrideUrlLoading(view: android.webkit.WebView, req: android.webkit.WebResourceRequest): Boolean {
            if (!req.isForMainFrame) return false
            runCatching { view.context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, req.url)) }
            return true
        }
    }
}

/** The VesselFinder map for a region; reloads only when the region changes. */
@Composable
private fun VesselWeb(region: SeaRegion, fullHeight: Boolean, fixedHeight: Int, modifier: Modifier) {
    androidx.compose.ui.viewinterop.AndroidView(
        factory = { ctx -> vesselWebView(ctx) },
        update = { w ->
            val key = "${region.name}|$fullHeight"
            if (w.tag != key) {
                w.tag = key
                w.loadDataWithBaseURL("https://ngerchev-code.github.io/", vesselHtml(region, fullHeight, fixedHeight), "text/html", "utf-8", null)
            }
        },
        modifier = modifier,
    )
}

@Composable
private fun RegionBar(selected: Int, onPick: (Int) -> Unit) = TabsBar(REGIONS.map { it.name }, selected, onPick)

/**
 * Live AIS map of VesselFinder, embedded with their official free embed script (aismap.js). The data stays inside
 * VesselFinder's map: the app does not read, store or reprocess it. Opens full screen.
 */
@Composable
private fun LiveVesselMap() {
    var region by rememberSaveable { mutableIntStateOf(0) }
    var full by rememberSaveable { mutableStateOf(false) }
    Tile(padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { SectionTitle("Кораби на живо", "VesselFinder · AIS в реално време") }
            Text("⛶  ЦЯЛ ЕКРАН", color = EColors.OnLime, fontSize = 11.sp, fontFamily = Body, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(EColors.Lime).clickable(role = Role.Button) { full = true }
                    .padding(horizontal = 10.dp, vertical = 7.dp))
        }
        RegionBar(region) { region = it }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(420.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, EColors.Line, RoundedCornerShape(8.dp))) {
            VesselWeb(REGIONS[region], fullHeight = false, fixedHeight = 420, modifier = Modifier.fillMaxWidth().height(420.dp))
        }
        Text("Докосни кораб – име, тип, курс и пристанище. Цветовете на корабите са по легендата на VesselFinder.",
            color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, modifier = Modifier.padding(top = 6.dp))
    }
    if (full) FullScreenMap(region, onRegion = { region = it }) { full = false }
}

/** Full-screen live map with region shortcuts; back button or ✕ closes it. Works in landscape too. */
@Composable
private fun FullScreenMap(region: Int, onRegion: (Int) -> Unit, onClose: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(EColors.Bg)) {
            Row(Modifier.fillMaxWidth().background(EColors.Tile).statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(EColors.Lime))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("КОРАБИ НА ЖИВО", color = EColors.Text, fontSize = 13.sp, fontFamily = Body, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text("${REGIONS[region].name} · VesselFinder", color = EColors.Muted, fontSize = 11.sp, fontFamily = Body)
                }
                Text("✕", color = EColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(EColors.Track).clickable(role = Role.Button, onClick = onClose)
                        .padding(horizontal = 14.dp, vertical = 6.dp))
            }
            Box(Modifier.background(EColors.Tile)) { RegionBar(region, onRegion) }
            VesselWeb(REGIONS[region], fullHeight = true, fixedHeight = 0, modifier = Modifier.fillMaxWidth().weight(1f).navigationBarsPadding())
        }
    }
}
