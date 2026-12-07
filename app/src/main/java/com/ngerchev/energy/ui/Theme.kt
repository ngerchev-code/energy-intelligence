package com.ngerchev.energy.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.ngerchev.energy.R

/** Theme switch, read by the colour getters so every screen follows it. */
object Palette {
    var light by mutableStateOf(false)
}

/** Terminal identity (from 1.0.29): near-black graphite with hairlines, lime signal, sand accent, tabular figures. */
object EColors {
    private val d get() = !Palette.light
    val Bg get() = if (d) Color(0xFF0A0F0D) else Color(0xFFF2F4F1)
    val Tile get() = if (d) Color(0xFF111915) else Color(0xFFFFFFFF)
    val Track get() = if (d) Color(0xFF1A2520) else Color(0xFFE4EAE6)
    val Line get() = if (d) Color(0xFF243530) else Color(0xFFD5DDD8)
    val BarIdle get() = if (d) Color(0xFF2E463A) else Color(0xFFC3D0C8)
    val Lime = Color(0xFFC6F432)
    val Sand get() = if (d) Color(0xFFF2E9DC) else Color(0xFFE9D9BF)
    val Mint get() = if (d) Color(0xFF7CC8A8) else Color(0xFF2E9C74)
    val Coral get() = if (d) Color(0xFFFF8A6B) else Color(0xFFD4512E)
    val Sky get() = if (d) Color(0xFF8EC5FF) else Color(0xFF2F74C8)
    val Text get() = if (d) Color(0xFFEAF2EC) else Color(0xFF0E1915)
    val Muted get() = if (d) Color(0xFF9FB3A8) else Color(0xFF4C5E55)
    val OnLime = Color(0xFF0E1915)
    val OnSand = Color(0xFF2A1A0A)

    // Aliases kept for older call sites.
    val Teal get() = Lime
    val Amber get() = Sand
    val Green get() = Mint
    val Red get() = Coral
    val Blue get() = Sky
    val Card get() = Tile
    val CardHigh get() = Track
    val Grid get() = Track
}

val Display = FontFamily(
    Font(R.font.unbounded_regular, FontWeight.Normal),
    Font(R.font.unbounded_semibold, FontWeight.SemiBold),
    Font(R.font.unbounded_extrabold, FontWeight.ExtraBold),
)

val Body = FontFamily(
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_bold, FontWeight.Bold),
)

private val base = Typography()
private fun TextStyle.body() = copy(fontFamily = Body)

@Composable
fun EnergyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = (if (Palette.light) lightColorScheme(
            primary = EColors.Lime, onPrimary = EColors.OnLime, background = EColors.Bg, surface = EColors.Bg,
            onBackground = EColors.Text, onSurface = EColors.Text, onSurfaceVariant = EColors.Muted,
        ) else darkColorScheme(
            primary = EColors.Lime,
            onPrimary = EColors.OnLime,
            secondary = EColors.Sand,
            background = EColors.Bg,
            surface = EColors.Bg,
            surfaceVariant = EColors.Tile,
            surfaceContainer = EColors.Tile,
            surfaceContainerHigh = EColors.Track,
            onBackground = EColors.Text,
            onSurface = EColors.Text,
            onSurfaceVariant = EColors.Muted,
            outline = EColors.Track,
            error = EColors.Coral,
        )),
        typography = Typography(
            displayLarge = base.displayLarge.copy(fontFamily = Display),
            headlineMedium = base.headlineMedium.copy(fontFamily = Display),
            titleLarge = base.titleLarge.body(),
            titleMedium = base.titleMedium.body(),
            bodyLarge = base.bodyLarge.body(),
            bodyMedium = base.bodyMedium.body(),
            bodySmall = base.bodySmall.body(),
            labelLarge = base.labelLarge.body(),
            labelMedium = base.labelMedium.body(),
            labelSmall = base.labelSmall.body(),
        ),
        content = content,
    )
}

/** Colour for a generation source, chosen by keywords in its id or name. */
fun sourceColor(key: String): Color {
    val k = key.lowercase()
    return when {
        "nuclear" in k -> EColors.Lime
        "lignite" in k || "brown" in k -> Color(0xFFB08968)
        "coal" in k -> Color(0xFF7D8A84)
        "gas" in k -> EColors.Coral
        "solar" in k -> Color(0xFFFFD166)
        "wind" in k -> EColors.Sky
        "hydro" in k || "water" in k -> EColors.Mint
        "biomass" in k || "bio" in k -> Color(0xFF9BD17A)
        "oil" in k -> Color(0xFF8A7F72)
        else -> EColors.Sand
    }
}

/** Bulgarian label for a generation source. */
fun sourceLabel(id: String, name: String): String {
    val k = "$id $name".lowercase()
    return when {
        "nuclear" in k -> "АЕЦ"
        "lignite" in k || "brown" in k -> "Лигнитни ТЕЦ"
        "hard coal" in k || "hard_coal" in k -> "Каменни въглища"
        "gas" in k -> "Природен газ"
        "solar" in k -> "Слънце"
        "wind" in k -> "Вятър"
        "pumped" in k -> "ПАВЕЦ"
        "reservoir" in k -> "ВЕЦ язовирни"
        "run" in k && "river" in k -> "ВЕЦ течащи"
        "hydro" in k -> "ВЕЦ"
        "biomass" in k -> "Биомаса"
        "oil" in k -> "Нефт"
        "waste" in k -> "Отпадъци"
        "geothermal" in k -> "Геотермална"
        "other" in k -> "Други"
        else -> name
    }
}

private val countryNames = mapOf(
    "ro" to "Румъния", "romania" to "Румъния",
    "gr" to "Гърция", "greece" to "Гърция",
    "tr" to "Турция", "turkey" to "Турция", "türkiye" to "Турция",
    "rs" to "Сърбия", "serbia" to "Сърбия",
    "mk" to "Сев. Македония", "north macedonia" to "Сев. Македония",
)

fun countryLabel(id: String, name: String): String =
    countryNames[id.lowercase()] ?: countryNames[name.lowercase()] ?: name
