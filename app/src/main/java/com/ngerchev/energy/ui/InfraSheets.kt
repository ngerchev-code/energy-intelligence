package com.ngerchev.energy.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ngerchev.energy.logic.Commodities
import com.ngerchev.energy.logic.Facility
import com.ngerchev.energy.logic.InfraLogic
import com.ngerchev.energy.logic.OsmPlant

fun osmKindColor(kind: String): Color = when (kind) {
    "solar" -> Color(0xFFFFD54F); "wind" -> Color(0xFF80DEEA); "hydro" -> Color(0xFF2F9BFF); "gas" -> Color(0xFFFFB454)
    "coal" -> Color(0xFF9E9E9E); "nuclear" -> Color(0xFFB79CFF); "biomass" -> Color(0xFF8BC34A); "waste" -> Color(0xFFA1887F)
    "battery" -> Color(0xFFC6F432); "oil" -> Color(0xFFD84315); else -> Color(0xFF9FB3A8)
}

fun facilityColor(kind: String): Color = when (kind) {
    "storage" -> Color(0xFFFF7043); "refinery" -> Color(0xFFD84315); "oil_terminal" -> Color(0xFFBF360C); "compressor" -> Color(0xFFFFB454)
    "lng" -> Color(0xFF8EC5FF); else -> Color(0xFFFFCC80)
}

val FACILITY_BG = mapOf("storage" to "Газово хранилище", "refinery" to "Рафинерия", "oil_terminal" to "Нефтен терминал",
    "compressor" to "Компресорна станция", "metering" to "Газоизмервателна / разпределителна станция", "lng" to "LNG терминал")

@Composable
private fun SheetFrame(title: String, sub: String, color: Color, onClose: () -> Unit, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(EColors.Bg).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().background(EColors.Tile).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(color)); Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(title.uppercase(), color = EColors.Text, fontSize = 14.sp, fontFamily = Body, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                    Text(sub, color = EColors.Muted, fontSize = 11.sp, fontFamily = Body)
                }
                Text("✕", color = EColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(EColors.Track).clickable(role = Role.Button, onClick = onClose)
                        .padding(horizontal = 14.dp, vertical = 6.dp))
            }
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        }
    }
}

/** Gas/oil object: curated facts with sources, live ENTSOG flows where the object is a flow point. */
@Composable
fun FacilitySheet(key: String?, facility: Facility?, c: Commodities?, onClose: () -> Unit) {
    val facts = key?.let { InfraLogic.FACTS[it] }
    val title = facts?.title ?: facility?.name ?: FACILITY_BG[facility?.kind] ?: "Обект"
    val color = facilityColor(facility?.kind ?: if (key == "balkan_stream" || key == "igb") "compressor" else "storage")
    SheetFrame(title, facts?.type ?: FACILITY_BG[facility?.kind] ?: "", color, onClose) {
        if (facts != null) item {
            Tile(padding = 12.dp) {
                SectionTitle("Основни данни", "публикувани източници")
                facts.facts.forEach { (k, v) -> KeyValue(k, v) }
            }
        }
        if (facts != null && facts.flows.isNotEmpty()) item {
            Tile(padding = 12.dp) {
                SectionTitle("Потоци на живо", "ENTSOG · ГВтч/ден")
                val flows = c?.flows.orEmpty().filter { f -> facts.flows.any { f.name.contains(it, ignoreCase = true) } }
                if (flows.isEmpty()) BodyText("Очаква данни от ENTSOG.", EColors.Muted, 12)
                flows.forEach { f ->
                    val last = f.points.lastOrNull()
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${if (f.direction == "entry") "▶ вход" else "◀ изход"} · ${f.name}", color = EColors.Text, fontSize = 13.sp, fontFamily = Body,
                            fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text(last?.let { "${fmt1(it.second)} ГВтч" } ?: "—", color = EColors.Lime, fontSize = 13.sp, fontFamily = Body, fontWeight = FontWeight.Bold)
                    }
                    if (last != null) Text("газов ден ${last.first} · ≈ ${fmt1(last.second / 10.55)} млн. м³", color = EColors.Muted, fontSize = 11.sp, fontFamily = Body)
                    TrendChart(f.points, if (f.direction == "entry") EColors.Lime else EColors.Sky, "ГВтч", 110)
                }
                facts.note?.let { BodyText(it, EColors.Muted, 11) }
                BodyText("1 млн. м³ природен газ ≈ 10,55 ГВтч (ориентировъчно, при топлина на изгаряне ~38 MJ/м³).", EColors.Muted, 10)
            }
        } else if (facts?.note != null) item { Notice("Данни", facts.note) }
        if (facility != null) item {
            Tile(padding = 12.dp) {
                SectionTitle("На картата", "OpenStreetMap")
                KeyValue("Вид", FACILITY_BG[facility.kind] ?: facility.kind)
                KeyValue("Име", facility.name ?: "не е въведено")
                KeyValue("Оператор", facility.operator ?: "не е въведен")
                KeyValue("Координати", "${fmt2(facility.lat)}° с.ш., ${fmt2(facility.lon)}° и.д.")
                LinkText("Google Maps ↗", "https://www.google.com/maps?q=${facility.lat},${facility.lon}")
            }
        }
        item {
            Tile(padding = 12.dp) {
                SectionTitle("Източници")
                facts?.sources?.forEach { (n, u) -> LinkText("$n ↗", u) }
                if (facts?.flows?.isNotEmpty() == true) LinkText("ENTSOG Transparency ↗", "https://transparency.entsog.eu")
                if (facility != null) BodyText("Местоположение: © OpenStreetMap contributors, ODbL.", EColors.Muted, 10)
            }
        }
    }
}

/** Any power object from OpenStreetMap (solar park, wind turbine, small hydro, city CHP, battery…). */
@Composable
fun OsmPlantSheet(p: OsmPlant, onClose: () -> Unit) {
    SheetFrame(p.name ?: (InfraLogic.KIND_BG[p.kind] ?: "Обект"), (if (p.turbine) "Вятърна турбина · " else "") + (InfraLogic.KIND_BG[p.kind] ?: p.kind),
        osmKindColor(p.kind), onClose) {
        item {
            Tile {
                Text("ИНСТАЛИРАНА МОЩНОСТ", color = EColors.Muted, fontSize = 10.sp, fontFamily = Body, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                Row(verticalAlignment = Alignment.Bottom) {
                    Num(p.mw?.let { if (it >= 10) fmt0(it) else fmt2(it) } ?: "—", 40.sp, EColors.Lime)
                    Text("  MW", color = EColors.Muted, fontSize = 15.sp, fontFamily = Body, modifier = Modifier.padding(bottom = 8.dp))
                }
                if (p.mw == null) Text("Мощността не е въведена в OpenStreetMap.", color = EColors.Muted, fontSize = 11.sp, fontFamily = Body)
                p.heatMw?.let { KeyValue("Топлинна мощност", "${fmt0(it)} MW") }
            }
        }
        item {
            Tile(padding = 12.dp) {
                SectionTitle("Техническа информация", "OpenStreetMap")
                KeyValue("Вид", InfraLogic.KIND_BG[p.kind] ?: p.kind)
                KeyValue("Оператор", p.operator ?: "не е въведен")
                p.method?.let { KeyValue("Технология", it) }
                p.manufacturer?.let { KeyValue("Производител", it) }
                p.model?.let { KeyValue("Модел", it) }
                p.start?.let { KeyValue("В експлоатация от", it) }
                p.eic?.let { KeyValue("Код ENTSO-E (EIC)", it) }
                KeyValue("Координати", "${fmt2(p.lat)}° с.ш., ${fmt2(p.lon)}° и.д.")
            }
        }
        item {
            Tile(padding = 12.dp) {
                SectionTitle("Производство", "в реално време")
                BodyText(if (p.kind in listOf("solar", "wind"))
                    "Производството на отделните ФЕЦ и вятърни паркове не се публикува поотделно. Общото слънчево и вятърно производство на България е в „Енергиен микс“ (ENTSO-E)."
                else "ENTSO-E публикува производство само на блоковете ≥ 100 MW; за този обект няма отделни данни в реално време.", EColors.Muted, 12)
            }
        }
        item {
            Tile(padding = 12.dp) {
                SectionTitle("Източници")
                LinkText("Обектът в OpenStreetMap ↗", p.osmUrl)
                LinkText("Open Infrastructure Map ↗", "https://openinframap.org/#14/${p.lat}/${p.lon}")
                p.wikidata?.let { LinkText("Wikidata ↗", "https://www.wikidata.org/wiki/$it") }
                LinkText("Google Maps ↗", "https://www.google.com/maps?q=${p.lat},${p.lon}")
                BodyText("© OpenStreetMap contributors, ODbL.", EColors.Muted, 10)
            }
        }
    }
}
