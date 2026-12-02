package com.ngerchev.energy.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Shared building blocks of the strategic screens (same "dispatch board" look as the rest). */

private val dmy = DateTimeFormatter.ofPattern("d.MM.yyyy")
private val dm = DateTimeFormatter.ofPattern("d.MM")

fun fmtDate(d: LocalDate?): String = d?.format(dmy) ?: "—"
fun fmtDayMonth(d: LocalDate?): String = d?.format(dm) ?: "—"

fun fmtRange(a: LocalDate?, b: LocalDate?): String = when {
    a == null -> "дата не е обявена"
    b == null || b == a -> fmtDate(a)
    a.year == b.year && a.month == b.month -> "${a.dayOfMonth}–${fmtDate(b)}"
    else -> "${fmtDayMonth(a)} – ${fmtDate(b)}"
}

fun pct(v: Double) = "${fmt0(v * 100)}%"

/** Days left, in Bulgarian. */
fun daysWord(n: Long): String = when {
    n == 0L -> "днес"
    n == 1L -> "утре"
    n > 1 -> "след $n дни"
    n == -1L -> "вчера"
    else -> "преди ${-n} дни"
}

@Composable
fun TickBox(checked: Boolean, label: String, sub: String? = null, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(role = Role.Checkbox, onClick = onToggle)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier.size(22.dp).clip(RoundedCornerShape(7.dp))
                .background(if (checked) EColors.Lime else Color.Transparent)
                .border(2.dp, if (checked) EColors.Lime else EColors.Muted, RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) Text("✓", color = EColors.OnLime, fontWeight = FontWeight.Bold, fontSize = 13.sp, fontFamily = Body)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, color = if (checked) EColors.Muted else EColors.Text, fontFamily = Body,
                fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            if (!sub.isNullOrBlank()) Text(sub, color = EColors.Muted, fontFamily = Body, fontSize = 12.sp, lineHeight = 17.sp)
        }
    }
}

/** Progress bar on the track colour. */
@Composable
fun Progress(value: Double, color: Color = EColors.Lime, track: Color = EColors.Track) {
    Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)).background(track)) {
        Box(Modifier.fillMaxWidth(value.toFloat().coerceIn(0f, 1f)).height(8.dp).clip(RoundedCornerShape(50)).background(color))
    }
}

@Composable
fun RowScope.HubTile(label: String, value: String, note: String, bg: Color = EColors.Tile, fg: Color = EColors.Text,
                     onClick: () -> Unit) {
    Column(Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).background(bg)
        .clickable(role = Role.Button, onClick = onClick).padding(14.dp)) {
        Label(label, if (bg == EColors.Tile) EColors.Muted else fg)
        Spacer(Modifier.height(4.dp))
        Num(value, 20.sp, fg)
        Text(note, color = if (bg == EColors.Tile) EColors.Muted else fg, fontSize = 11.sp, fontFamily = Body,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Text input styled like a tile row. */
@Composable
fun FieldInput(label: String, value: String, hint: String, multiline: Boolean, onChange: (String) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Label(label)
        Spacer(Modifier.height(6.dp))
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = !multiline,
            textStyle = TextStyle(color = EColors.Text, fontFamily = Body, fontSize = 14.sp, lineHeight = 20.sp),
            cursorBrush = SolidColor(EColors.Lime),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(EColors.Track)
                    .padding(horizontal = 14.dp, vertical = 12.dp)) {
                    if (value.isEmpty()) Text(hint, color = EColors.Muted, fontFamily = Body, fontSize = 14.sp)
                    inner()
                }
            },
        )
    }
}

/** Small action button (lime pill). */
@Composable
fun ActionPill(text: String, filled: Boolean = true, onClick: () -> Unit) {
    Text(text, color = if (filled) EColors.OnLime else EColors.Text, fontFamily = Body, fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (filled) EColors.Lime else EColors.Track)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp))
}

/** "−  value  +" stepper for a number input. */
@Composable
fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = EColors.Muted, fontFamily = Body, fontSize = 14.sp, modifier = Modifier.weight(1f))
        ActionPill("−", filled = false, onClick = onMinus)
        Text(value, color = EColors.Text, fontFamily = Body, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.padding(horizontal = 12.dp))
        ActionPill("+", filled = false, onClick = onPlus)
    }
}
