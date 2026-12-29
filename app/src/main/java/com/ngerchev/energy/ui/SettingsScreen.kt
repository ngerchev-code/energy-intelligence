package com.ngerchev.energy.ui
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.lazy.grid.GridItemSpan

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ngerchev.energy.data.EnergyRepository
import com.ngerchev.energy.data.MarketData

/** All twelve sections. */
enum class Screen(val title: String, val short: String) {
    HOME("Табло", "Табло"),
    COMMAND("Strategic Command Center", "Стратегия"),
    RADAR("Energy Investment Radar", "Радар"),
    FORUMS("Strategic Forum Radar", "Форуми"),
    LAB("BESS Investment Lab", "Lab"),
    PLAN90("90-дневен план", "План"),
    PROFILE("Професионален профил", "Профил"),
    BUSINESS("Енергиен бизнес · суровини и сделки", "Бизнес"),
    SHIPS("Танкери и LNG кораби", "Кораби"),
    CARBON("CO₂ и спредове на централите", "CO₂"),
    MARKET("Енергиен пазар", "Пазар"),
    EUROPE("Европа и Балкани", "Европа"),
    PRODUCTION("Производство", "Производство"),
    TRADE("Пренос и търговия", "Пренос"),
    POWERMAP("Карта на производството", "Карта"),
    PLANTS30("Централи · 30 дни", "Централи"),
    ARB("Батерия · приход по дни", "Приход"),
    CAPTURE("Стойност на слънцето и вятъра", "Capture"),
    BESS("BESS анализатор", "BESS"),
    PVBESS("PV + BESS инвестиция", "PV+BESS"),
    NEWS("Новини", "Новини"),
    VISION("Energy Vision", "Vision"),
    KNOWLEDGE("Знаете ли, че...?", "Знаете ли"),
    TUTORIAL("Самоучител", "Самоучител"),
    MIX30("Микс · 30 дни", "Микс 30 дни"),
    ANALYST("AI анализатор", "AI"),
    REPORTS("Отчети", "Отчети"),
    WEEKLY("Седмичен бюлетин", "Бюлетин"),
    UPDATE("Обновяване", "Обновяване"),
    SETTINGS("Настройки", "Настройки"),
    MORE("Всички раздели", "Още"),
}

/** A themed group of sections on the "Още" screen: name, neon colour, sections (the first ones are featured large). */
private data class SectionGroup(val title: String, val sub: String, val color: Color, val featured: Int, val items: List<Pair<Screen, String>>)

private val GROUPS = listOf(
    SectionGroup("Производство и мониторинг", "на живо · централи · микс", Color(0xFF39FF88), 1, listOf(
        Screen.POWERMAP to "MAP", Screen.PLANTS30 to "30D", Screen.PRODUCTION to "PWR", Screen.MIX30 to "MIX", Screen.TRADE to "GRID")),
    SectionGroup("Море и кораби", "танкери · LNG · пристанища", Color(0xFF3DB8FF), 1, listOf(Screen.SHIPS to "SEA")),
    SectionGroup("Пазари и цени", "ток · газ · горива · суровини", Color(0xFFFFC247), 1, listOf(
        Screen.BUSINESS to "CMD", Screen.CARBON to "CO₂", Screen.MARKET to "DAM", Screen.EUROPE to "EU")),
    SectionGroup("Батерии и инвестиции", "BESS · PV+BESS · проекти", Color(0xFFB388FF), 1, listOf(
        Screen.ARB to "BAT", Screen.CAPTURE to "PV€", Screen.BESS to "BESS", Screen.PVBESS to "PV", Screen.LAB to "LAB", Screen.RADAR to "RDR")),
    SectionGroup("Стратегия и кариера", "план · профил · форуми", Color(0xFFFF6E9C), 0, listOf(
        Screen.COMMAND to "HQ", Screen.PLAN90 to "90D", Screen.PROFILE to "CV", Screen.FORUMS to "FRM", Screen.VISION to "VIS")),
    SectionGroup("Анализи и знание", "бюлетин · AI · отчети · новини · обучение", Color(0xFF4DD0C4), 1, listOf(
        Screen.WEEKLY to "WK", Screen.ANALYST to "AI", Screen.REPORTS to "RPT", Screen.NEWS to "NEWS", Screen.KNOWLEDGE to "?", Screen.TUTORIAL to "EDU")),
    SectionGroup("Система", "обновяване · настройки", Color(0xFF9AA7A0), 0, listOf(
        Screen.HOME to "HOME", Screen.UPDATE to "UPD", Screen.SETTINGS to "SET")),
)

/** "Още": every section grouped by theme, each group in its own neon colour; the key sections are large. */
@Composable
fun MoreScreen(padding: PaddingValues, go: (Screen) -> Unit) {
    val listed = GROUPS.flatMap { g -> g.items.map { it.first } }.toSet()
    val rest = Screen.entries.filter { it != Screen.MORE && it !in listed }  // a new section is never lost
    val groups = if (rest.isEmpty()) GROUPS else GROUPS + SectionGroup("Други", "", Color(0xFF9AA7A0), 0, rest.map { it to it.short.take(3).uppercase() })
    LazyVerticalGrid(
        columns = GridCells.Fixed(2), contentPadding = screenPadding(padding),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        groups.forEach { g ->
            item(span = { GridItemSpan(2) }) { GroupHeader(g.copy(color = g.color.onTheme())) }
            g.items.forEachIndexed { i, (s, code) ->
                val big = i < g.featured
                item(span = { GridItemSpan(if (big) 2 else 1) }) { SectionCard(s, code, g.color.onTheme(), big) { go(s) } }
            }
        }
    }
}

@Composable
private fun GroupHeader(g: SectionGroup) {
    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 4.dp, height = 18.dp).background(g.color))
        Spacer(Modifier.width(8.dp))
        Text(g.title.uppercase(), color = g.color, fontFamily = Body, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.2.sp)
        if (g.sub.isNotBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(g.sub, color = EColors.Muted, fontFamily = Body, fontSize = 11.sp, maxLines = 1)
        }
    }
}

@Composable
private fun SectionCard(s: Screen, code: String, color: Color, big: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    val bg = if (big) Brush.linearGradient(listOf(color.copy(alpha = 0.34f), color.copy(alpha = 0.06f), EColors.Tile))
             else Brush.linearGradient(listOf(color.copy(alpha = 0.13f), EColors.Tile))
    Box(Modifier.fillMaxWidth().clip(shape).background(bg).border(1.dp, color.copy(alpha = if (big) 0.85f else 0.4f), shape)
        .clickable(role = Role.Button, onClick = onClick).padding(if (big) 18.dp else 14.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(code, color = color, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = if (big) 13.sp else 11.sp, letterSpacing = 1.sp,
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).border(1.dp, color.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp))
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(if (big) 8.dp else 6.dp).clip(RoundedCornerShape(50)).background(color))
            }
            Spacer(Modifier.height(if (big) 22.dp else 16.dp))
            Text(s.title, color = EColors.Text, fontFamily = Body, fontWeight = FontWeight.Bold, fontSize = if (big) 20.sp else 14.sp, maxLines = 2)
            if (big) Text(MORE_SUB[s] ?: "", color = EColors.Muted, fontFamily = Body, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

private val MORE_SUB = mapOf(
    Screen.POWERMAP to "централи на живо · ВЕИ · газопроводи · блокове",
    Screen.SHIPS to "жива карта на корабите на цял екран",
    Screen.BUSINESS to "петрол · горива BG · газова борса · въглища · метали",
    Screen.ARB to "колко изкарва батерия 1 MW / 2 MWh всеки ден",
    Screen.CARBON to "квоти EU ETS · газова и лигнитна централа",
    Screen.WEEKLY to "миналата седмица: цени, производство, батерия, CO₂, газ",
)

@Composable
fun SettingsScreen(data: MarketData?, theme: Int, onTheme: (Int) -> Unit, padding: PaddingValues) {
    val ctx = LocalContext.current
    val version = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: ""
    val feed = data?.feed
    LazyColumn(contentPadding = screenPadding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Tile {
                SectionTitle("Тема")
                // stored index: 0 system, 1 blue (dark), 2 light, 3 „Среда“
                val names = listOf("Синя", "Среда", "Светла", "Системна"); val idx = listOf(1, 3, 2, 0)
                ChipRow(names, names.getOrNull(idx.indexOf(theme)),
                    { l -> if (l != null) onTheme(idx[names.indexOf(l)]) }, allLabel = null)
            }
        }
        item { AlertsTile() }
        item {
            Tile {
                SectionTitle("Източници на данни", feed?.let { "сървър: ${fmtTime(it.generatedAt)}" })
                if (feed == null) {
                    BodyText("Сървърните данни не са заредени – приложението ползва директно Energy-Charts.", EColors.Muted, 13)
                } else feed.sources.forEach { s ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Dot(when (s.status) { "ok" -> EColors.Lime; "degraded" -> EColors.Sand; "not_configured" -> EColors.Muted; else -> EColors.Coral }, 10.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.name, color = EColors.Text, fontFamily = Body, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(when (s.status) {
                                "ok" -> "работи · ${fmtTime(s.lastSuccess)}"
                                "degraded" -> "частично · ${s.message ?: ""}"
                                "not_configured" -> "не е настроен · ${s.message ?: ""}"
                                else -> "грешка · ${s.message ?: ""}"
                            }, color = EColors.Muted, fontFamily = Body, fontSize = 12.sp, maxLines = 2)
                        }
                    }
                }
            }
        }
        item {
            Notice("Ключове (само на сървъра)",
                "ENTSOE_TOKEN – цени, товар, прогнози за ВЕИ, физически потоци от ENTSO-E.\n" +
                    "ANTHROPIC_API_KEY (по желание) – български резюмета на новините и дневен AI анализ.\n" +
                    "Добавят се в GitHub → Settings → Secrets and variables → Actions. Приложението никога не съдържа ключове.")
        }
        item {
            Tile {
                SectionTitle("Energy Intelligence Bulgaria", "версия $version")
                BodyText("Цени ден напред, производство, обмен, сравнение с Европа, времето, BESS, новини, Energy Vision, " +
                    "справочник и отчети. Данните се обновяват на сървъра на всеки 15 минути.", size = 13)
                Spacer(Modifier.height(8.dp))
                LinkText("ENTSO-E Transparency Platform", "https://transparency.entsoe.eu")
                LinkText("Energy-Charts (Fraunhofer ISE)", "https://www.energy-charts.info")
                LinkText("Open-Meteo", "https://open-meteo.com")
                LinkText("Данни (JSON) и състояние", EnergyRepository.FEED + "/status.json")
                data?.license?.let { Label("Лиценз на цените: $it") }
            }
        }
    }
}
