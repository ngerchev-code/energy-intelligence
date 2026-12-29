package com.ngerchev.energy.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue

private val sym = DecimalFormatSymbols(Locale("bg", "BG")).apply { groupingSeparator = ' '; decimalSeparator = ',' }
private val f0 = DecimalFormat("#,##0", sym)
private val f1 = DecimalFormat("#,##0.0", sym)
private val f2 = DecimalFormat("#,##0.00", sym)

fun fmt0(v: Double): String = f0.format(v)
fun fmt1(v: Double): String = f1.format(v)
fun fmt2(v: Double): String = f2.format(v)
fun eur(v: Double) = f0.format(v) + " €"

/** Panel with a hairline border — the basic building block of the terminal look. Radius is capped at 10 dp. */
@Composable
fun Tile(
    modifier: Modifier = Modifier,
    color: Color = EColors.Tile,
    radius: Dp = 10.dp,
    padding: Dp = 14.dp,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(if (radius > 10.dp) 10.dp else radius)
    Column(
        modifier.fillMaxWidth().clip(shape).background(color)
            .border(1.dp, if (color == EColors.Tile) EColors.Line else Color.Transparent, shape).padding(padding)
    ) { content() }
}

/** Kept name for older call sites. */
@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) = Tile(modifier, content = content)

@Composable
fun Label(text: String, color: Color = EColors.Muted, modifier: Modifier = Modifier) {
    Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, fontFamily = Body, modifier = modifier,
        style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
}

@Composable
fun Num(text: String, size: TextUnit = 22.sp, color: Color = EColors.Text, weight: FontWeight = FontWeight.ExtraBold) {
    // Tabular figures so columns of numbers line up, as on a trading screen.
    Text(text, color = color, fontSize = size, fontWeight = if (weight == FontWeight.ExtraBold) FontWeight.Bold else weight,
        fontFamily = Body, letterSpacing = (-0.2).sp, maxLines = 1,
        style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
}

@Composable
fun SectionTitle(text: String, sub: String? = null) {
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(3.dp).height(12.dp).background(EColors.Lime))
        Spacer(Modifier.width(8.dp))
        Text(text.uppercase(), color = EColors.Text, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = Body,
            letterSpacing = 0.8.sp, modifier = Modifier.weight(1f))
        if (sub != null) Text(sub, color = EColors.Muted, fontSize = 11.sp, fontFamily = Body,
            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
    }
}

/** Small tile with a label and a number, used in rows of 2–3. */
@Composable
fun RowScope.Stat(label: String, value: String, unit: String = "", color: Color = EColors.Text, bg: Color = EColors.Tile) {
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(bg)
            .border(1.dp, if (bg == EColors.Tile) EColors.Line else Color.Transparent, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(label.uppercase(), color = if (bg == EColors.Tile) EColors.Muted else color.copy(alpha = 0.8f), fontSize = 10.sp,
            fontWeight = FontWeight.Bold, fontFamily = Body, letterSpacing = 0.6.sp, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Num(value, 17.sp, color, FontWeight.SemiBold)
            if (unit.isNotEmpty()) Text(" $unit", color = if (bg == EColors.Tile) EColors.Muted else color,
                fontSize = 11.sp, fontFamily = Body, modifier = Modifier.padding(bottom = 2.dp))
        }
    }
}

@Composable
fun StatRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
fun Dot(color: Color, size: Dp = 10.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

/** Pill-shaped segmented choice. */
@Composable
fun RowScope.Pill(text: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        text,
        color = when {
            selected -> EColors.OnLime
            enabled -> EColors.Text
            else -> EColors.Muted
        },
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        fontFamily = Body,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) EColors.Lime else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 12.dp),
    )
}

/** Bar colour: cheap hours mint, expensive sand, the rest muted; negative prices sky. */
fun barColor(v: Double, lo: Double, hi: Double): Color {
    if (v < 0) return EColors.Sky
    val t = if (hi - lo < 1e-6) 0.5 else (v - lo) / (hi - lo)
    return when {
        t < 0.25 -> EColors.Mint
        t > 0.75 -> EColors.Sand
        else -> EColors.BarIdle
    }
}

/** Kept for older call sites: text colour for a price. */
fun priceColor(v: Double, lo: Double, hi: Double): Color {
    if (v < 0) return EColors.Sky
    val t = if (hi - lo < 1e-6) 0.5 else (v - lo) / (hi - lo)
    return when {
        t < 0.25 -> EColors.Mint
        t > 0.75 -> EColors.Sand
        else -> EColors.Text
    }
}

/** Half-circle gauge: where [value] sits between [min] and [max]. */
@Composable
fun Gauge(value: Double, min: Double, max: Double, modifier: Modifier = Modifier, stroke: Dp = 18.dp) {
    val frac = if (max - min < 1e-9) 0.5f else ((value - min) / (max - min)).toFloat().coerceIn(0f, 1f)
    Canvas(modifier) {
        val sw = stroke.toPx()
        val d = min(size.width, size.height * 2) - sw
        val tl = Offset((size.width - d) / 2, sw / 2)
        val sz = Size(d, d)
        drawArc(EColors.Track, 180f, 180f, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
        drawArc(EColors.Lime, 180f, 180f * frac, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
    }
}

/**
 * Rounded bar chart with an optional dashed average line and hour labels.
 * [highlight] marks one bar in lime (e.g. the current hour).
 */
@Composable
fun BarChart(
    values: List<Double>,
    labels: List<String>,
    modifier: Modifier = Modifier,
    height: Dp = 150.dp,
    labelEvery: Int = 6,
    highlight: Int? = null,
    colorFor: (Double) -> Color,
    average: Double? = null,
    unit: String = "",
) {
    if (values.isEmpty()) return
    val maxV = max(values.max(), 0.0)
    val minV = min(values.min(), 0.0)
    val range = (maxV - minV).takeIf { it > 1e-9 } ?: 1.0
    var sel by remember(values) { mutableStateOf<Int?>(null) }
    Column(modifier) {
        // tapped bar: label and exact value
        val s = sel
        Row(Modifier.fillMaxWidth().height(18.dp)) {
            if (s != null && s in values.indices) {
                Text(labels.getOrElse(s) { "" }, color = EColors.Muted, fontSize = 11.sp, fontFamily = Body, modifier = Modifier.weight(1f))
                Text("${fmt1(values[s])} $unit".trim(), color = EColors.Lime, fontSize = 12.sp, fontFamily = Body, fontWeight = FontWeight.Bold,
                    style = TextStyle(fontFeatureSettings = "tnum"))
            } else {
                Text("докосни колона за стойност", color = EColors.Muted.copy(alpha = 0.6f), fontSize = 10.sp, fontFamily = Body)
            }
        }
        Row(Modifier.fillMaxWidth()) {
            Column(Modifier.width(38.dp).height(height), verticalArrangement = Arrangement.SpaceBetween) {
                Text(fmt0(maxV), color = EColors.Muted, fontSize = 9.sp, fontFamily = Body)
                Text(fmt0((maxV + minV) / 2), color = EColors.Muted, fontSize = 9.sp, fontFamily = Body)
                Text(fmt0(minV), color = EColors.Muted, fontSize = 9.sp, fontFamily = Body)
            }
            Canvas(Modifier.weight(1f).height(height).pointerInput(values) {
                detectTapGestures { o -> val k = (o.x / size.width * values.size).toInt().coerceIn(0, values.lastIndex); sel = if (sel == k) null else k }
            }) {
                val n = values.size
                val slot = size.width / n
                val gap = if (slot < 3.dp.toPx()) 0f else (slot * 0.22f).coerceIn(1.dp.toPx(), 4.dp.toPx())
                val zeroY = (maxV / range * size.height).toFloat()
                for (g in 0..2) {
                    val y = size.height * g / 2f
                    drawLine(EColors.Line, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 8f)))
                }
                values.forEachIndexed { i, v ->
                    val minH = 3.dp.toPx()
                    val c = if (highlight == i || sel == i) EColors.Lime else colorFor(v)
                    val (y, h) = if (v >= 0) {
                        val top = ((maxV - v) / range * size.height).toFloat()
                        val hh = (zeroY - top).coerceAtLeast(minH)
                        (zeroY - hh) to hh
                    } else {
                        val bottom = ((maxV - v) / range * size.height).toFloat()
                        zeroY to (bottom - zeroY).coerceAtLeast(minH)
                    }
                    drawRoundRect(c, Offset(i * slot + gap / 2, y), Size(slot - gap, h), CornerRadius(if (slot < 6.dp.toPx()) 0f else 3.dp.toPx()))
                }
                if (minV < 0) drawLine(EColors.Text.copy(alpha = 0.5f), Offset(0f, zeroY), Offset(size.width, zeroY), 1.dp.toPx())
                if (average != null) {
                    val y = ((maxV - average) / range * size.height).toFloat()
                    drawLine(EColors.Text.copy(alpha = 0.55f), Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 8f)))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp, start = 38.dp)) {
            labels.forEachIndexed { i, l ->
                Text(if (i % labelEvery == 0) l else "", color = EColors.Muted, fontSize = 10.sp, fontFamily = Body,
                    maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** Label, value and a thin rounded bar proportional to value/total. */
@Composable
fun ShareBar(label: String, value: Double, total: Double, color: Color, valueText: String) {
    val share = if (total > 0) (abs(value) / total).toFloat().coerceIn(0f, 1f) else 0f
    Column(Modifier.padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dot(color, 9.dp)
            Spacer(Modifier.width(8.dp))
            Text(label, color = EColors.Text, fontSize = 14.sp, fontFamily = Body, modifier = Modifier.weight(1f))
            Text(valueText, color = EColors.Text, fontSize = 13.sp, fontFamily = Body, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(EColors.Track)) {
            Box(Modifier.fillMaxWidth(share).height(8.dp).clip(RoundedCornerShape(4.dp)).background(color))
        }
    }
}

/** Stacked rounded columns, one colour per series. */
@Composable
fun StackedChart(
    columns: List<List<Pair<Color, Double>>>,
    labels: List<String>,
    height: Dp = 170.dp,
    labelEvery: Int = 6,
    unit: String = "",
) {
    if (columns.isEmpty()) return
    val maxSum = columns.maxOf { c -> c.sumOf { max(it.second, 0.0) } }.takeIf { it > 0 } ?: 1.0
    var sel by remember(columns) { mutableStateOf<Int?>(null) }
    Column {
        val s = sel
        Row(Modifier.fillMaxWidth().height(18.dp)) {
            if (s != null && s in columns.indices) {
                Text(labels.getOrElse(s) { "" }, color = EColors.Muted, fontSize = 11.sp, fontFamily = Body, modifier = Modifier.weight(1f))
                Text("${fmt0(columns[s].sumOf { max(it.second, 0.0) })} $unit".trim(), color = EColors.Lime, fontSize = 12.sp, fontFamily = Body,
                    fontWeight = FontWeight.Bold)
            } else Text("докосни колона за сумата", color = EColors.Muted.copy(alpha = 0.6f), fontSize = 10.sp, fontFamily = Body)
        }
        Row(Modifier.fillMaxWidth()) {
            Column(Modifier.width(38.dp).height(height), verticalArrangement = Arrangement.SpaceBetween) {
                Text(fmt0(maxSum), color = EColors.Muted, fontSize = 9.sp, fontFamily = Body)
                Text(fmt0(maxSum / 2), color = EColors.Muted, fontSize = 9.sp, fontFamily = Body)
                Text("0", color = EColors.Muted, fontSize = 9.sp, fontFamily = Body)
            }
            Canvas(Modifier.weight(1f).height(height).pointerInput(columns) {
                detectTapGestures { o -> val k = (o.x / size.width * columns.size).toInt().coerceIn(0, columns.lastIndex); sel = if (sel == k) null else k }
            }) {
                val slot = size.width / columns.size
                val gap = if (slot < 3.dp.toPx()) 0f else (slot * 0.2f).coerceIn(1.dp.toPx(), 4.dp.toPx())
                for (g in 0..2) {
                    val y = size.height * g / 2f
                    drawLine(EColors.Line, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 8f)))
                }
                columns.forEachIndexed { i, col ->
                    var y = size.height
                    col.forEach { (c, v) ->
                        val h = (max(v, 0.0) / maxSum * size.height).toFloat()
                        if (h > 0f) {
                            drawRect(if (sel == null || sel == i) c else c.copy(alpha = 0.45f), Offset(i * slot + gap / 2, y - h), Size(slot - gap, h))
                            y -= h
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp, start = 38.dp)) {
            labels.forEachIndexed { i, l ->
                Text(if (i % labelEvery == 0) l else "", color = EColors.Muted, fontSize = 10.sp, fontFamily = Body,
                    maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** Donut diagram of shares with the main figure in the centre. */
@Composable
fun Donut(parts: List<Pair<Color, Double>>, center: String, sub: String, size: Dp = 150.dp, stroke: Dp = 22.dp) {
    val total = parts.sumOf { max(it.second, 0.0) }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val sw = stroke.toPx()
            val arc = Size(this.size.width - sw, this.size.height - sw)
            var start = -90f
            if (total > 0) parts.forEach { (c, v) ->
                val sweep = (max(v, 0.0) / total * 360.0).toFloat()
                if (sweep > 0f) drawArc(c, start, (sweep - 1.2f).coerceAtLeast(0.6f), false, Offset(sw / 2, sw / 2), arc,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(sw))
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(center, color = EColors.Text, fontFamily = Display, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
            Text(sub, color = EColors.Muted, fontFamily = Body, fontSize = 11.sp)
        }
    }
}
