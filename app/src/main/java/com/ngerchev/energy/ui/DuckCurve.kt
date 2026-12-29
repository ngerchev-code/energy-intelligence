package com.ngerchev.energy.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ngerchev.energy.logic.CaptureMonth

private val DM = listOf("яну", "фев", "мар", "апр", "май", "юни", "юли", "авг", "сеп", "окт", "ное", "дек")

/** „Патешката крива“: average price by hour (line) over average solar output by hour (area) for one month. */
@Composable
fun DuckCurveTile(months: List<CaptureMonth>) {
    val list = months.filter { it.priceByHour.size == 24 }.takeLast(12)
    if (list.isEmpty()) return
    var sel by remember(list.size) { mutableIntStateOf(list.lastIndex) }
    var hour by remember { mutableIntStateOf(19) }
    val m = list[sel.coerceIn(0, list.lastIndex)]
    val solar = m.solar?.mwByHour?.takeIf { it.size == 24 }
    val sun = Color(0xFFFFD166).onTheme()
    val line = EColors.Coral
    Tile(padding = 12.dp) {
        SectionTitle("Патешката крива", "средна цена и соларно производство по часове")
        val labels = list.map { "${DM[(it.month.substring(5, 7).toIntOrNull() ?: 1) - 1]} ${it.month.substring(2, 4)}" }
        ChipRow(labels, labels[sel], { l -> if (l != null) sel = labels.indexOf(l) }, allLabel = null)
        Spacer(Modifier.height(10.dp))
        val measurer = rememberTextMeasurer()
        val grid = EColors.Line; val muted = EColors.Muted; val text = EColors.Text
        val prices = m.priceByHour
        val pMax = (prices.filterNotNull().maxOrNull() ?: 1.0).coerceAtLeast(1.0)
        val pMin = (prices.filterNotNull().minOrNull() ?: 0.0).coerceAtMost(0.0)
        val sMax = (solar?.maxOrNull() ?: 1.0).coerceAtLeast(1.0)
        Canvas(Modifier.fillMaxWidth().height(190.dp).pointerInput(Unit) {
            detectTapGestures { o -> hour = ((o.x / size.width) * 24).toInt().coerceIn(0, 23) }
        }) {
            val left = 34.dp.toPx(); val bottom = size.height - 18.dp.toPx(); val top = 8.dp.toPx()
            val w = size.width - left
            fun x(h: Float) = left + w * (h + 0.5f) / 24f
            fun yp(v: Double) = (bottom - (bottom - top) * ((v - pMin) / (pMax - pMin))).toFloat()
            fun ys(v: Double) = (bottom - (bottom - top) * (v / sMax) * 0.85).toFloat()
            listOf(pMin, (pMin + pMax) / 2, pMax).forEach { v ->
                drawLine(grid, Offset(left, yp(v)), Offset(size.width, yp(v)), 1f)
                mapText(measurer, fmt0(v), Offset(0f, yp(v) - 6.dp.toPx()), TextStyle(color = muted, fontSize = 9.sp))
            }
            if (pMin < 0) drawLine(muted, Offset(left, yp(0.0)), Offset(size.width, yp(0.0)), 2f)
            solar?.let { s ->
                val area = Path().apply {
                    moveTo(x(0f), bottom)
                    s.forEachIndexed { i, v -> lineTo(x(i.toFloat()), ys(v)) }
                    lineTo(x(23f), bottom); close()
                }
                drawPath(area, sun.copy(alpha = 0.35f))
            }
            val p = Path(); var started = false
            prices.forEachIndexed { i, v ->
                if (v == null) return@forEachIndexed
                if (!started) { p.moveTo(x(i.toFloat()), yp(v)); started = true } else p.lineTo(x(i.toFloat()), yp(v))
            }
            drawPath(p, line, style = Stroke(width = 2.5.dp.toPx()))
            drawLine(text.copy(alpha = 0.5f), Offset(x(hour.toFloat()), top), Offset(x(hour.toFloat()), bottom), 1.dp.toPx())
            prices.getOrNull(hour)?.let { drawCircle(line, 4.dp.toPx(), Offset(x(hour.toFloat()), yp(it))) }
            listOf(0, 6, 12, 18, 23).forEach { h ->
                mapText(measurer, "%02d".format(h), Offset(x(h.toFloat()) - 6.dp.toPx(), bottom + 3.dp.toPx()), TextStyle(color = muted, fontSize = 9.sp))
            }
        }
        Text("%02d:00 – цена %s €/MWh%s".format(hour, prices.getOrNull(hour)?.let { fmt0(it) } ?: "—",
            solar?.getOrNull(hour)?.let { " · слънце %s MW".format(fmt0(it)) } ?: ""),
            color = EColors.Text, fontSize = 12.sp, fontFamily = Body, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("Соларен MWh", m.solar?.capture?.let { fmt0(it) } ?: "—", "€")
            Stat("Вечер 18–22 ч.", m.evening?.let { fmt0(it) } ?: "—", "€")
            val gain = if (m.evening != null && m.solar != null) m.evening - m.solar.capture else null
            Stat("Преместване", gain?.let { (if (it >= 0) "+" else "−") + fmt0(kotlin.math.abs(it)) } ?: "—", "€/MWh",
                EColors.OnLime, if ((gain ?: 0.0) >= 0) EColors.Mint else EColors.Coral)
        }
        Text("Линия – средна цена ден напред за часа; жълто – средно соларно производство. „Преместване“ = колко повече " +
            "струва MWh вечер спрямо соларния MWh – грубата стойност на батерия до PV (преди загуби ~12 %).",
            color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, modifier = Modifier.padding(top = 6.dp))
    }
}
