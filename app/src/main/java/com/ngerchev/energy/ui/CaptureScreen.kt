package com.ngerchev.energy.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ngerchev.energy.logic.CaptureData
import com.ngerchev.energy.logic.CaptureMonth
import com.ngerchev.energy.logic.TechMonth

private val TNC = TextStyle(fontFeatureSettings = "tnum")
private val CM = listOf("яну", "фев", "мар", "апр", "май", "юни", "юли", "авг", "сеп", "окт", "ное", "дек")
private fun cmon(m: String) = CM[(m.substring(5, 7).toIntOrNull() ?: 1) - 1] + " " + m.substring(2, 4)
private val SUN = Color(0xFFFFD166)

/** „Стойност на слънцето и вятъра“: what a MWh of solar / wind really earned vs. the average price, per month. */
@Composable
fun CaptureScreen(c: CaptureData?, padding: PaddingValues) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    LazyColumn(contentPadding = screenPadding(padding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (c == null || c.months.isEmpty()) {
            item { Notice("Очаква данни", "Сървърът изчислява веднъж дневно от производството и цените на ENTSO-E за последната година.") }
            return@LazyColumn
        }
        val sel: (CaptureMonth) -> TechMonth? = if (tab == 0) { m -> m.solar } else { m -> m.wind }
        val color = if (tab == 0) SUN.onTheme() else EColors.Sky
        val months = c.months.filter { sel(it) != null }
        val last = months.lastOrNull { (sel(it)?.mwh ?: 0.0) > 0 }
        item {
            Tile {
                SectionTitle("Колко струва MWh от ВЕИ", "capture price · ден напред · България")
                TabsBar(listOf("Слънце", "Вятър"), tab) { tab = it }
                Spacer(Modifier.height(10.dp))
                c.yearly(sel)?.let { (cap, base) ->
                    Text("ПОСЛЕДНИТЕ 12 МЕСЕЦА", color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Num(fmt0(cap / base * 100), 40.sp, color)
                        Text(" %  от средната цена", color = EColors.Muted, fontSize = 14.sp, fontFamily = Body, modifier = Modifier.padding(bottom = 8.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Stat(if (tab == 0) "Соларен MWh" else "Вятърен MWh", fmt0(cap), "€")
                        Stat("Средна цена*", fmt0(base), "€")
                        Stat("Разлика", fmt0(base - cap), "€/MWh", EColors.OnLime, if (base >= cap) EColors.Coral else EColors.Mint)
                    }
                    Text("* средната цена е претеглена по същите месеци и обеми, за честно сравнение.", color = EColors.Muted,
                        fontSize = 10.sp, fontFamily = Body, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        item {
            Tile(padding = 12.dp) {
                SectionTitle("По месеци", "% от средната цена")
                BarChart(months.map { sel(it)!!.ratio ?: 0.0 }, months.map { cmon(it.month) }, height = 170.dp, labelEvery = 2,
                    unit = "%", average = 100.0, colorFor = { v -> if (v >= 100) EColors.Mint else color })
                last?.let { m ->
                    val t = sel(m)!!
                    Text("${cmon(m.month)}: ${fmt0(t.capture)} €/MWh срещу ${fmt0(m.base)} средно; ${fmt1(t.negShare)} % от енергията е произведена при цена ≤ 0.",
                        color = EColors.Text, fontSize = 12.sp, fontFamily = Body, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
        if (tab == 0) item { DuckCurveTile(c.months) }
        if (tab == 0) item {
            Tile(padding = 12.dp, color = EColors.Track) {
                SectionTitle("Какво значи за PV + батерия")
                val (cap, base) = c.yearly(sel) ?: (0.0 to 0.0)
                Text("Соларен MWh, продаден на пазара по обяд, е струвал средно ${fmt0(cap)} €. Същият MWh, преместен с батерия " +
                    "в часове със средна цена, би струвал ${fmt0(base)} € – разлика ${fmt0(base - cap)} €/MWh. Вечерните пикове " +
                    "обикновено са над средната цена, така че реалната възможност е по-голяма. Изчислението на проект е в „PV + BESS инвестиция“.",
                    color = EColors.Text, fontSize = 13.sp, fontFamily = Body)
                Text("Извод от данните, не прогноза.", color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, modifier = Modifier.padding(top = 4.dp))
            }
        }
        item {
            Tile(padding = 12.dp) {
                SectionTitle("Таблица")
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    listOf("МЕСЕЦ", "СРЕДНА", "CAPTURE", "%", "≤ 0 €", "GWh").forEachIndexed { i, h ->
                        Text(h, color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, fontWeight = FontWeight.Bold,
                            textAlign = if (i == 0) TextAlign.Start else TextAlign.End, modifier = Modifier.weight(1f))
                    }
                }
                months.reversed().forEach { m ->
                    val t = sel(m)!!
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        listOf(cmon(m.month), fmt0(m.base), fmt0(t.capture), t.ratio?.let { fmt0(it) } ?: "—", fmt1(t.negShare) + "%", fmt0(t.mwh / 1000))
                            .forEachIndexed { i, v ->
                                Text(v, color = if (i == 3 && (t.ratio ?: 100.0) < 80) EColors.Coral else EColors.Text, fontSize = 12.sp, fontFamily = Body,
                                    style = TNC, textAlign = if (i == 0) TextAlign.Start else TextAlign.End, modifier = Modifier.weight(1f))
                            }
                    }
                }
                Text("„≤ 0 €“ – дял от енергията, произведена при нулева или отрицателна цена.", color = EColors.Muted, fontSize = 10.sp,
                    fontFamily = Body, modifier = Modifier.padding(top = 4.dp))
                SourceLine(c.src, c.months.last().month)
            }
        }
    }
}
