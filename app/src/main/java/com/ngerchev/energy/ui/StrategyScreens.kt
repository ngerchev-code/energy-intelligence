package com.ngerchev.energy.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ngerchev.energy.data.EnergyParser
import com.ngerchev.energy.data.MarketData
import com.ngerchev.energy.logic.ForumLogic
import com.ngerchev.energy.logic.Plan90
import com.ngerchev.energy.logic.Profile
import java.time.LocalDate

private fun today(): LocalDate = LocalDate.now(EnergyParser.SOFIA)

// ================================================================ Strategic Command Center

@Composable
fun CommandCenterScreen(
    data: MarketData, profile: Map<String, String>, done: Set<String>, onToggle: (String) -> Unit,
    padding: PaddingValues, go: (Screen) -> Unit,
) {
    val now = today()
    val week = Plan90.week(now)
    val phase = Plan90.phaseOf(week)
    val progress = Plan90.progress(done)
    val thisWeek = Plan90.dueThisWeek(done, now)
    val overdue = Plan90.overdue(done, now)
    val nextForum = data.forums?.let { ForumLogic.next(it.events, now) }
    val cycle2 = data.lab?.cycle?.get("2h")
    val topRadar = data.radar?.items.orEmpty()
        .filter { it.published?.toLocalDate()?.isAfter(now.minusDays(45)) == true }
        .sortedByDescending { it.score }.take(3)

    LazyColumn(contentPadding = screenPadding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Tile(color = EColors.Lime, radius = 30.dp) {
                Label("STRATEGIC COMMAND CENTER", EColors.OnLime)
                Spacer(Modifier.height(6.dp))
                Text("Управленско ниво в енергетиката, BESS, ВЕИ и инвестициите", color = EColors.OnLime,
                    fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 23.sp)
                Spacer(Modifier.height(14.dp))
                val wText = when {
                    week == 0 -> "Планът започва на ${fmtDate(Plan90.START)}"
                    week > Plan90.WEEKS -> "Планът приключи на ${fmtDate(Plan90.END)}"
                    else -> "Седмица $week от ${Plan90.WEEKS} · фаза ${phase?.number}: ${phase?.title}"
                }
                Label(wText, EColors.OnLime)
                Spacer(Modifier.height(8.dp))
                Progress(progress, color = EColors.OnLime, track = EColors.OnLime.copy(alpha = 0.18f))
                Spacer(Modifier.height(6.dp))
                Label("Изпълнени задачи: ${pct(progress)} · ${done.size} от ${Plan90.tasks.size}", EColors.OnLime)
            }
        }
        item {
            Tile {
                SectionTitle("Тази седмица", if (overdue.isNotEmpty()) "закъснели: ${overdue.size}" else null)
                val list = (overdue + thisWeek).take(5)
                if (list.isEmpty()) BodyText(if (week in 1..Plan90.WEEKS) "Всичко за седмицата е изпълнено." else "Няма задачи за този период.", EColors.Muted, 13)
                list.forEach { t ->
                    TickBox(t.id in done, t.title, (if (t.week < week) "седмица ${t.week} · " else "") + t.area) { onToggle(t.id) }
                }
                Spacer(Modifier.height(6.dp))
                ActionPill("Целият 90-дневен план", filled = false) { go(Screen.PLAN90) }
            }
        }
        item {
            Tile {
                SectionTitle("Предстоящи етапи")
                Plan90.nextMilestones(now).forEach { m ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.width(76.dp)) {
                            Text(fmtDayMonth(m.date), color = EColors.Lime, fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(daysWord(java.time.temporal.ChronoUnit.DAYS.between(now, m.date)), color = EColors.Muted, fontFamily = Body, fontSize = 11.sp)
                        }
                        Text(m.title, color = EColors.Text, fontFamily = Body, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        item {
            StatRow {
                HubTile("Investment Radar", data.radar?.let { "${it.itemsBg}" } ?: "—",
                    data.radar?.let { "сигнала за БГ за ${it.windowDays} дни" } ?: "очаква сървъра") { go(Screen.RADAR) }
                HubTile("Forum Radar", nextForum?.let { ForumLogic.daysLeft(it, now)?.let { d -> "$d дни" } } ?: "—",
                    nextForum?.name ?: (if (data.forums == null) "очаква сървъра" else "няма потвърдени дати"),
                    bg = EColors.Sand, fg = EColors.OnSand) { go(Screen.FORUMS) }
            }
        }
        item {
            StatRow {
                HubTile("BESS Lab · 2 ч.", cycle2?.eurPerMwYear?.let { "${fmt0(it / 1000)}k €" } ?: "—",
                    if (cycle2 != null) "€/MW/год. исторически индикатор" else "очаква сървъра",
                    bg = EColors.Track) { go(Screen.LAB) }
                HubTile("Профил", pct(Profile.completeness(profile)), "попълнени полета") { go(Screen.PROFILE) }
            }
        }
        if (topRadar.isNotEmpty()) item {
            Tile {
                SectionTitle("Най-значими сигнали", "последни 45 дни")
                val ctx = LocalContext.current
                topRadar.forEach { r ->
                    Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { openUrl(ctx, r.link) }.padding(vertical = 7.dp)) {
                        Text(r.title, color = EColors.Text, fontFamily = Body, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(listOf(r.country, r.tech.joinToString("/"), r.stage, fmtTime(r.published)).joinToString(" · "),
                            color = EColors.Muted, fontFamily = Body, fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.height(4.dp))
                ActionPill("Целият радар", filled = false) { go(Screen.RADAR) }
            }
        }
        item { MarketPulse(data, go) }
    }
}

@Composable
private fun MarketPulse(data: MarketData, go: (Screen) -> Unit) {
    val now = today()
    val todayPts = data.prices30d.filter { it.time.withZoneSameInstant(EnergyParser.SOFIA).toLocalDate() == now }
    val tm = data.tomorrow
    Tile(modifier = Modifier.clickable(role = Role.Button) { go(Screen.MARKET) }) {
        SectionTitle("Пазарен пулс", "€/MWh")
        StatRow {
            Stat("Днес средна", todayPts.takeIf { it.isNotEmpty() }?.let { fmt0(it.map { p -> p.eurMwh }.average()) } ?: "—")
            Stat("Утре мин.", tm.minOfOrNull { it.eurMwh }?.let { fmt0(it) } ?: "—")
            Stat("Утре макс.", tm.maxOfOrNull { it.eurMwh }?.let { fmt0(it) } ?: "—")
        }
        val last = (tm.lastOrNull() ?: todayPts.lastOrNull())?.time
        Fresh(Kind.DAY_AHEAD, data.feed?.pricesMeta, data.fetchedAt,
            extra = if (tm.isEmpty()) "цените за утре още не са публикувани" else null)
        if (last == null) BodyText("Няма цени за днес в последните данни.", EColors.Muted, 12)
    }
}

// ================================================================ Professional profile

@Composable
fun ProfileScreen(values: Map<String, String>, onChange: (String, String) -> Unit, padding: PaddingValues) {
    val ctx = LocalContext.current
    val completeness = Profile.completeness(values)
    val missing = Profile.missing(values)
    LazyColumn(contentPadding = screenPadding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Tile(color = EColors.Sand, radius = 30.dp) {
                Label("ПРОФЕСИОНАЛЕН ПРОФИЛ", EColors.OnSand)
                Num(pct(completeness), 34.sp, EColors.OnSand)
                Label("готовност · пази се само на телефона", EColors.OnSand)
                Spacer(Modifier.height(10.dp))
                Progress(completeness, color = EColors.OnSand, track = EColors.OnSand.copy(alpha = 0.15f))
                if (missing.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text("Липсват: " + missing.joinToString(", ") { it.label.lowercase() }, color = EColors.OnSand,
                        fontFamily = Body, fontSize = 12.sp, lineHeight = 17.sp)
                }
            }
        }
        item {
            Notice("Само твоите факти", "Попълнените отначало редове са от вече споделеното от теб. Образование, години опит и " +
                "числа не се попълват автоматично – добави ги сам, за да е профилът проверим.")
        }
        items(Profile.fields, key = { it.key }) { f ->
            Tile(padding = 14.dp) {
                FieldInput(f.label, values[f.key].orEmpty(), f.hint, f.multiline) { onChange(f.key, it) }
            }
        }
        item {
            Tile {
                SectionTitle("Чернова „За мен“ (LinkedIn)", "от попълнените полета")
                val about = Profile.aboutDraft(values)
                BodyText(about.ifBlank { "Попълни заглавие, текуща позиция и опит, за да се състави чернова." },
                    if (about.isBlank()) EColors.Muted else EColors.Text, 13)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionPill("Сподели черновата") { shareText(ctx, "За мен", about) }
                    ActionPill("Сподели профила", filled = false) { shareText(ctx, "Професионален профил", Profile.asText(values)) }
                }
                Spacer(Modifier.height(8.dp))
                Label("Споделянето отваря менюто на телефона – нищо не се изпраща автоматично.")
            }
        }
    }
}

// ================================================================ 90-day plan

@Composable
fun Plan90Screen(done: Set<String>, onToggle: (String) -> Unit, padding: PaddingValues) {
    val now = today()
    val week = Plan90.week(now)
    var phaseSel by rememberSaveable { mutableStateOf((Plan90.phaseOf(week) ?: Plan90.phases.first()).number) }
    val phase = Plan90.phases.first { it.number == phaseSel }
    val overdue = Plan90.overdue(done, now)
    LazyColumn(contentPadding = screenPadding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Tile(radius = 30.dp) {
                Label("90-ДНЕВЕН ПЛАН · ${fmtDate(Plan90.START)} – ${fmtDate(Plan90.END)}")
                Num(pct(Plan90.progress(done)), 34.sp)
                Label(when {
                    week == 0 -> "започва след ${java.time.temporal.ChronoUnit.DAYS.between(now, Plan90.START)} дни"
                    week > Plan90.WEEKS -> "приключил"
                    else -> "седмица $week от ${Plan90.WEEKS}"
                })
                Spacer(Modifier.height(10.dp))
                Progress(Plan90.progress(done))
            }
        }
        if (overdue.isNotEmpty()) item {
            Notice("Закъснели задачи: ${overdue.size}", overdue.joinToString("\n") { "• седм. ${it.week}: ${it.title}" }, EColors.Track)
        }
        item {
            val labels = Plan90.phases.map { "${it.number}. ${it.title}" }
            ChipRow(labels, labels[phaseSel - 1], { l -> if (l != null) phaseSel = labels.indexOf(l) + 1 }, allLabel = null)
        }
        item { Notice("Фаза ${phase.number}: ${phase.title}", phase.goal) }
        phase.weeks.forEach { w ->
            val list = Plan90.tasks.filter { it.week == w }
            if (list.isNotEmpty()) item(key = "w$w") {
                Tile(color = if (w == week) EColors.Track else EColors.Tile) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Седмица $w", color = EColors.Text, fontFamily = Body, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                            modifier = Modifier.weight(1f))
                        if (w == week) Badge("СЕГА", EColors.Lime)
                        Spacer(Modifier.width(8.dp))
                        Label("от ${fmtDayMonth(Plan90.weekStart(w))}")
                    }
                    Spacer(Modifier.height(4.dp))
                    list.forEach { t -> TickBox(t.id in done, t.title, "${t.area} · ${t.detail}") { onToggle(t.id) } }
                }
            }
        }
        item {
            Tile {
                SectionTitle("Етапи с дати")
                Plan90.milestones.forEach { m ->
                    KeyValue(m.title, fmtDate(m.date))
                    m.source?.let { LinkText("източник", it) }
                }
            }
        }
    }
}
