package com.ngerchev.energy.ui

import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ngerchev.energy.data.EnergyParser
import com.ngerchev.energy.data.MarketData
import com.ngerchev.energy.data.Meta
import com.ngerchev.energy.logic.ForumEvent
import com.ngerchev.energy.logic.ForumLogic
import com.ngerchev.energy.logic.ForumPhase
import com.ngerchev.energy.logic.LabData
import com.ngerchev.energy.logic.LabLogic
import com.ngerchev.energy.logic.RadarItem
import java.time.LocalDate
import java.time.ZoneOffset

private fun today(): LocalDate = LocalDate.now(EnergyParser.SOFIA)

private const val WAITING = "Модулът е готов в приложението; данните идват от сървърната задача (pipeline/strategy.py). " +
    "Те ще се появят след като промяната бъде слята в main и задачата се изпълни (до 15 минути)."

// ================================================================ Energy Investment Radar

fun stageColor(stage: String): Color = when (stage) {
    "Въведен в експлоатация" -> EColors.Lime
    "Строителство", "Финансиране / FID", "Сделка (M&A)", "Договор / доставка" -> EColors.Mint
    "Търг / програма", "Разрешителни" -> EColors.Sky
    "Обявен" -> EColors.Sand
    else -> EColors.Muted
}

fun radarNumbers(r: RadarItem): String = listOfNotNull(
    r.mw?.let { "${fmt0(it)} MW" }, r.mwh?.let { "${fmt0(it)} MWh" },
    r.moneyM?.let { "${fmt0(it)} млн. ${r.currency ?: ""}".trim() },
).joinToString(" · ")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InvestRadarScreen(data: MarketData, padding: PaddingValues) {
    val radar = data.radar
    val ctx = LocalContext.current
    var region by rememberSaveable { mutableStateOf<String?>("България") }
    var tech by rememberSaveable { mutableStateOf<String?>(null) }
    var kind by rememberSaveable { mutableStateOf<String?>(null) }
    var byScore by rememberSaveable { mutableStateOf(false) }
    LazyColumn(contentPadding = screenPadding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (radar == null) {
            item { Notice("Investment Radar очаква първите данни", WAITING) }
            return@LazyColumn
        }
        item {
            Tile(radius = 30.dp, color = EColors.Track) {
                Label("ENERGY INVESTMENT RADAR · БЪЛГАРИЯ, ${radar.windowDays} ДНИ")
                Row(verticalAlignment = Alignment.Bottom) {
                    Num("${radar.itemsBg}", 34.sp)
                    Text("  сигнала · общо с ЮИЕ ${radar.itemsTotal}", color = EColors.Muted, fontFamily = Body, fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 6.dp))
                }
                Spacer(Modifier.height(8.dp))
                radar.bgByTech.entries.sortedByDescending { it.value.count }.forEach { (t, a) ->
                    KeyValue(t, listOfNotNull("${a.count} бр.", a.mw.takeIf { it > 0 }?.let { "${fmt0(it)} MW" },
                        a.mwh.takeIf { it > 0 }?.let { "${fmt0(it)} MWh" }).joinToString(" · "))
                }
                if (radar.note.isNotBlank()) { Spacer(Modifier.height(6.dp)); Label(radar.note) }
                Fresh(Kind.HISTORY, null, radar.generatedAt, "автоматично извлечено от RSS")
            }
        }
        item {
            Tile {
                SectionTitle("Филтри")
                ChipRow(listOf("България", "Югоизточна Европа"), region, { region = it }, allLabel = "Всички")
                Spacer(Modifier.height(8.dp))
                val techs = radar.items.flatMap { it.tech }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
                ChipRow(techs, tech, { tech = it }, allLabel = "Всички технологии")
                Spacer(Modifier.height(8.dp))
                ChipRow(listOf("проект", "пазар и регулация"), kind, { kind = it }, allLabel = "Проекти и регулация")
                Spacer(Modifier.height(8.dp))
                ChipRow(listOf("Най-нови", "Най-значими"), if (byScore) "Най-значими" else "Най-нови", { byScore = it == "Най-значими" }, allLabel = null)
            }
        }
        val list = radar.items.filter { r ->
            (region == null || (region == "България" && r.country == "България") || (region == "Югоизточна Европа" && r.country != "България")) &&
                (tech == null || tech in r.tech) && (kind == null || r.kind == kind)
        }.let { l -> if (byScore) l.sortedByDescending { it.score } else l }
        if (list.isEmpty()) item { Notice("Няма сигнали за този филтър", "Промени филтрите или изчакай следващото обновяване.") }
        items(list, key = { it.id }) { r ->
            Tile(modifier = Modifier.clickable(role = Role.Button, onClickLabel = "Отвори статията") { openUrl(ctx, r.link) }) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Badge(r.stage.uppercase(), stageColor(r.stage))
                    r.tech.forEach { Badge(it, EColors.Track) }
                    Badge("${r.score}/100", if (r.score >= 70) EColors.Lime else EColors.Track)
                }
                Spacer(Modifier.height(8.dp))
                Text(r.title, color = EColors.Text, fontFamily = Body, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 20.sp)
                val nums = radarNumbers(r)
                if (nums.isNotEmpty()) { Spacer(Modifier.height(4.dp)); Num(nums, 15.sp, EColors.Lime, FontWeight.SemiBold) }
                if (r.summary.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(r.summary, color = EColors.Muted, fontFamily = Body, fontSize = 12.sp, lineHeight = 17.sp, maxLines = 3)
                }
                Spacer(Modifier.height(6.dp))
                Label("${r.countries.joinToString(", ")} · ${r.source} · ${fmtTime(r.published)} · ↗ оригинал")
            }
        }
        item { Notice("Как се получава", radar.method) }
    }
}

// ================================================================ Strategic Forum Radar

fun addToCalendar(ctx: Context, e: ForumEvent) {
    val start = e.start ?: return
    val end = (e.end ?: start).plusDays(1)  // all-day events end exclusive
    val i = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.Events.TITLE, e.name)
        .putExtra(CalendarContract.Events.EVENT_LOCATION, listOfNotNull(e.venue, e.city, e.country).joinToString(", "))
        .putExtra(CalendarContract.Events.DESCRIPTION, "${e.url}\n${e.notes}")
        .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { ctx.startActivity(i) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ForumRadarScreen(data: MarketData, padding: PaddingValues) {
    val forums = data.forums
    val ctx = LocalContext.current
    val now = today()
    var region by rememberSaveable { mutableStateOf<String?>(null) }
    LazyColumn(contentPadding = screenPadding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (forums == null) {
            item { Notice("Forum Radar очаква първите данни", WAITING) }
            return@LazyColumn
        }
        val sorted = ForumLogic.sorted(forums.events, now)
        val next = ForumLogic.next(forums.events, now)
        item {
            Tile(radius = 30.dp, color = EColors.Sand) {
                Label("STRATEGIC FORUM RADAR", EColors.OnSand)
                if (next != null) {
                    Num(daysWord(ForumLogic.daysLeft(next, now) ?: 0), 30.sp, EColors.OnSand)
                    Text(next.name, color = EColors.OnSand, fontFamily = Body, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Label("${fmtRange(next.start, next.end)} · ${next.city}", EColors.OnSand)
                } else {
                    Num("—", 30.sp, EColors.OnSand)
                    Label("Няма предстоящо събитие с обявена дата", EColors.OnSand)
                }
                Spacer(Modifier.height(8.dp))
                Label("${forums.events.size} събития в списъка · ${forums.events.count { it.status == "unannounced" }} без обявена дата", EColors.OnSand)
            }
        }
        item {
            ChipRow(listOf("България", "Европа"), region, { region = it }, allLabel = "Всички")
        }
        val list = sorted.filter { e -> region == null || (region == "България" && e.country == "България") || (region == "Европа" && e.country != "България") }
        items(list, key = { it.id }) { e ->
            val phase = ForumLogic.phase(e, now)
            val days = ForumLogic.daysLeft(e, now)
            Tile(color = if (phase == ForumPhase.PAST) EColors.Track else EColors.Tile) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Badge(ForumLogic.statusLabel(e.status), when (e.status) {
                        "confirmed" -> EColors.Lime; "date_conflict" -> EColors.Coral; else -> EColors.Muted })
                    Badge(phase.label.uppercase(), EColors.Track)
                    Badge("значимост ${e.score}/100", if (e.score >= 60) EColors.Sand else EColors.Track)
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(e.name, color = EColors.Text, fontFamily = Body, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 20.sp)
                        Label(listOfNotNull(e.city, e.country, e.venue).joinToString(" · "))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Num(if (days != null && phase == ForumPhase.UPCOMING) "$days" else "—", 22.sp,
                            if (phase == ForumPhase.UPCOMING) EColors.Lime else EColors.Muted)
                        Label(if (days != null && phase == ForumPhase.UPCOMING) "дни" else phase.label)
                    }
                }
                Spacer(Modifier.height(6.dp))
                KeyValue("Дати", fmtRange(e.start, e.end))
                KeyValue("Формат", e.format)
                KeyValue("Организатор", e.organizer)
                if (e.topics.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(e.topics.joinToString(" · "), color = EColors.Sand, fontFamily = Body, fontSize = 12.sp)
                }
                if (e.notes.isNotBlank()) { Spacer(Modifier.height(6.dp)); BodyText(e.notes, EColors.Muted, 12) }
                if (e.linkOk == false) { Spacer(Modifier.height(4.dp)); Label("Автоматичната проверка на сайта не успя (${e.linkChecked ?: "—"}) – възможно е сайтът да спира ботове; отвори го ръчно.", EColors.Coral) }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionPill("Сайт ↗") { openUrl(ctx, e.url) }
                    if (e.start != null && phase != ForumPhase.PAST) ActionPill("В календара", filled = false) { addToCalendar(ctx, e) }
                }
                Spacer(Modifier.height(6.dp))
                e.sources.forEach { LinkText("източник: " + it.removePrefix("https://").substringBefore('/'), it) }
                Label("проверено на ${e.verifiedAt}")
            }
        }
        item { Notice("Как се поддържа списъкът", forums.note) }
    }
}

// ================================================================ BESS Investment Lab

data class LabInput(val powerMw: Double = 10.0, val hours: Int = 2,
                    val capexEurPerKwh: Double = com.ngerchev.energy.logic.BessInput().capexEurPerKwh)

private fun labMeta(l: LabData) = Meta(l.source, l.sourceUrl, "historical", "EUR/MWh", "PT60M", l.retrievedAt, null)

@Composable
fun BessLabScreen(data: MarketData, input: LabInput, onInput: (LabInput) -> Unit, padding: PaddingValues, go: (Screen) -> Unit) {
    val lab = data.lab
    LazyColumn(contentPadding = screenPadding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Tile(radius = 30.dp, color = EColors.Lime) {
                Label("BESS INVESTMENT LAB", EColors.OnLime)
                Text("Пазарни индикатори, бърз скрининг и пълният инвестиционен модел на едно място",
                    color = EColors.OnLime, fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 21.sp)
            }
        }
        item {
            StatRow {
                HubTile("Пълен модел", "PV+BESS", "часова симулация, NPV/IRR, P90/P50/P10", bg = EColors.Track) { go(Screen.PVBESS) }
                HubTile("Самостоятелна батерия", "BESS", "арбитраж, технологии, финанси") { go(Screen.BESS) }
            }
        }
        if (lab == null) {
            item { Notice("Пазарните индикатори очакват първите данни", WAITING) }
            return@LazyColumn
        }
        item {
            Tile {
                SectionTitle("Дневен спред", "€/MWh · ${lab.days} дни")
                Row(Modifier.fillMaxWidth()) {
                    listOf("", "средно", "P10", "P50", "P90", "30 дни").forEach {
                        Text(it, color = EColors.Muted, fontFamily = Body, fontSize = 11.sp, modifier = Modifier.weight(1f))
                    }
                }
                listOf("1h" to "1 час", "2h" to "2 часа", "4h" to "4 часа").forEach { (k, l) ->
                    val s = lab.spread[k] ?: return@forEach
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Text(l, color = EColors.Text, fontFamily = Body, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        listOf(s.avg, s.p10, s.p50, s.p90, s.last30Avg).forEach { v ->
                            Text(v?.let { fmt0(it) } ?: "—", color = EColors.Text, fontFamily = Body, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        }
                    }
                }
                Label("Спред = средно от N-те най-скъпи минус N-те най-евтини часа на деня (горна граница).")
                Fresh(Kind.HISTORY, labMeta(lab), lab.retrievedAt, "${lab.from} – ${lab.to}")
            }
        }
        item {
            Tile(color = EColors.Track) {
                SectionTitle("Стойност на един цикъл на ден", "€ на MW мощност")
                StatRow {
                    val c2 = lab.cycle["2h"]; val c4 = lab.cycle["4h"]
                    Stat("2 ч. · год.", c2?.eurPerMwYear?.let { fmt0(it) } ?: "—", bg = EColors.Tile)
                    Stat("4 ч. · год.", c4?.eurPerMwYear?.let { fmt0(it) } ?: "—", bg = EColors.Tile)
                }
                Spacer(Modifier.height(10.dp))
                StatRow {
                    val c2 = lab.cycle["2h"]; val c4 = lab.cycle["4h"]
                    Stat("2 ч. · 30 дни", c2?.eurPerMwLast30?.let { fmt0(it) } ?: "—", bg = EColors.Tile)
                    Stat("4 ч. · 30 дни", c4?.eurPerMwLast30?.let { fmt0(it) } ?: "—", bg = EColors.Tile)
                }
                Spacer(Modifier.height(8.dp))
                Label("Зареждане преди разреждане, КПД ${fmt0(lab.efficiency * 100)}%, 1 цикъл/ден, само пазар ден напред.")
                Label(lab.label, EColors.Coral)
            }
        }
        if (lab.monthly.isNotEmpty()) item {
            Tile {
                SectionTitle("По месеци · цикъл 2 ч.", "€/MW")
                val vals = lab.monthly.map { it.cycle2hEurPerMw ?: 0.0 }
                BarChart(vals, lab.monthly.map { it.month.takeLast(2) }, labelEvery = 1, highlight = vals.lastIndex,
                    colorFor = { EColors.Sand }, average = vals.average())
                Spacer(Modifier.height(14.dp))
                SectionTitle("Часове с отрицателна цена", "общо ${lab.negativeHoursTotal}")
                val neg = lab.monthly.map { it.negativeHours.toDouble() }
                BarChart(neg, lab.monthly.map { it.month.takeLast(2) }, labelEvery = 1, colorFor = { EColors.Sky })
                Label("Последният месец може да е непълен (${lab.monthly.last().days} дни).")
            }
        }
        item {
            Tile {
                SectionTitle("Бърз скрининг", "върху историческия индикатор")
                Stepper("Мощност", "${fmt0(input.powerMw)} MW",
                    { onInput(input.copy(powerMw = (input.powerMw - 5).coerceAtLeast(1.0))) },
                    { onInput(input.copy(powerMw = input.powerMw + 5)) })
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Продължителност", color = EColors.Muted, fontFamily = Body, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Chip("2 ч.", input.hours == 2) { onInput(input.copy(hours = 2)) }
                    Spacer(Modifier.width(8.dp))
                    Chip("4 ч.", input.hours == 4) { onInput(input.copy(hours = 4)) }
                }
                Stepper("CAPEX (допускане)", "${fmt0(input.capexEurPerKwh)} €/kWh",
                    { onInput(input.copy(capexEurPerKwh = (input.capexEurPerKwh - 10).coerceAtLeast(50.0))) },
                    { onInput(input.copy(capexEurPerKwh = input.capexEurPerKwh + 10)) })
                val s = LabLogic.screen(lab, input.powerMw, input.hours, input.capexEurPerKwh)
                Spacer(Modifier.height(10.dp))
                if (s == null) BodyText("Няма достатъчно данни за скрининг.", EColors.Muted, 13) else {
                    StatRow {
                        Stat("Брутен приход/год.", "${fmt0(s.revenueYear / 1000)}k", "€", bg = EColors.Track)
                        Stat("CAPEX", "${fmt1(s.capex / 1_000_000)}", "млн. €", bg = EColors.Track)
                        Stat("Прост срок", s.simplePaybackYears?.let { fmt1(it) } ?: "—", "год.", bg = EColors.Track)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Label("Груб ориентир: без деградация, такси, данъци, балансиране и канибализация на спредовете; O&M 2% от CAPEX/год. " +
                    "За инвестиционно решение – пълният модел PV+BESS.")
            }
        }
        item {
            val bess = data.radar?.items.orEmpty().filter { "BESS" in it.tech && it.country == "България" }
            Tile(modifier = Modifier.clickable(role = Role.Button) { go(Screen.RADAR) }) {
                SectionTitle("BESS сигнали в радара", "България")
                if (bess.isEmpty()) BodyText(if (data.radar == null) "Радарът очаква първите данни." else "Няма BESS сигнали в момента.", EColors.Muted, 13)
                bess.take(4).forEach { r ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                        Text(r.title, color = EColors.Text, fontFamily = Body, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 2)
                        Label(listOf(r.stage, radarNumbers(r), fmtTime(r.published)).filter { it.isNotBlank() }.joinToString(" · "))
                    }
                }
            }
        }
        item { Notice("Методология на индикаторите", lab.method) }
    }
}
