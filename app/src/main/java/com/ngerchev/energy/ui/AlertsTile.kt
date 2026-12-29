package com.ngerchev.energy.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ngerchev.energy.data.AlertStore
import com.ngerchev.energy.data.AlertWorker
import com.ngerchev.energy.logic.AlertSettings

/** Settings → „Известия“: which market events the phone should signal, with the owner's thresholds. */
@Composable
fun AlertsTile() {
    val ctx = LocalContext.current
    val store = remember { AlertStore(ctx) }
    var on by remember { mutableStateOf(store.enabled) }
    var s by remember { mutableStateOf(store.settings) }
    var allowed by remember { mutableStateOf(AlertWorker.canNotify(ctx)) }
    var tick by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = AlertWorker.canNotify(ctx); AlertWorker.sync(ctx)
    }
    fun save(n: AlertSettings) { s = n; store.settings = n }

    Tile {
        SectionTitle("Известия", "проверка на ~2 ч. от сървърните данни")
        SwitchRow("Пазарни сигнали", "известие на телефона, само по веднъж за всяко събитие", on) {
            on = it; store.enabled = it; AlertWorker.sync(ctx)
            if (it && !allowed && Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (on && !allowed) {
            Text("Известията са спрени за приложението. Разреши ги.", color = EColors.Coral, fontSize = 12.sp, fontFamily = Body,
                modifier = Modifier.padding(vertical = 4.dp))
            Chip("Разреши известия", false) {
                if (Build.VERSION.SDK_INT >= 33 && !store.asked.also { store.asked = true }) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                else ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        if (on) {
            Spacer(Modifier.height(6.dp))
            SwitchRow("Отрицателна цена утре", "щом излязат цените ден напред (~14 ч.)", s.negative) { save(s.copy(negative = it)) }
            SwitchRow("Пик на цената утре", "при максимум над прага", s.peak) { save(s.copy(peak = it)) }
            if (s.peak) Choices(listOf(200.0, 300.0, 400.0, 500.0), s.peakEur, "€/MWh") { save(s.copy(peakEur = it)) }
            SwitchRow("Печалба за батерия утре", "1 MW / 2 MWh, 1 цикъл, сценарий", s.battery) { save(s.copy(battery = it)) }
            if (s.battery) Choices(listOf(150.0, 250.0, 400.0, 600.0), s.batteryEur, "€") { save(s.copy(batteryEur = it)) }
            SwitchRow("Скок на CO₂", "между два търга на EEX", s.co2) { save(s.copy(co2 = it)) }
            if (s.co2) Choices(listOf(3.0, 5.0, 8.0), s.co2Pct, "%") { save(s.copy(co2Pct = it)) }
            SwitchRow("Скок на газа", "Balkan Gas Hub, ден напред спрямо предния ден", s.gas) { save(s.copy(gas = it)) }
            if (s.gas) Choices(listOf(5.0, 8.0, 12.0), s.gasPct, "%") { save(s.copy(gasPct = it)) }
            SwitchRow("Спрял голям блок", "АЕЦ, ТЕЦ на лигнит, въглища и газ ≥ 100 MW", s.stops) { save(s.copy(stops = it)) }
            SwitchRow("Седмичен бюлетин", "в понеделник, когато е готов", s.weekly) { save(s.copy(weekly = it)) }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Chip("Провери сега", false) { AlertWorker.checkNow(ctx); tick++ }
                Spacer(Modifier.weight(1f))
                val last = remember(tick) { store.lastCheck }
                Text(if (last == 0L) "още не е проверявано" else "последна проверка: " +
                    java.text.SimpleDateFormat("dd.MM HH:mm", java.util.Locale.ROOT).format(java.util.Date(last)),
                    color = EColors.Muted, fontSize = 11.sp, fontFamily = Body)
            }
            remember(tick) { store.lastSent }.takeIf { it.isNotBlank() }?.let {
                Text("Последно известие: $it", color = EColors.Muted, fontSize = 11.sp, fontFamily = Body, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, sub: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = EColors.Text, fontSize = 14.sp, fontFamily = Body, fontWeight = FontWeight.SemiBold)
            Text(sub, color = EColors.Muted, fontSize = 11.sp, fontFamily = Body)
        }
        Switch(value, onChange, colors = SwitchDefaults.colors(checkedTrackColor = EColors.Lime, checkedThumbColor = EColors.OnLime))
    }
}

@Composable
private fun Choices(options: List<Double>, value: Double, unit: String, onPick: (Double) -> Unit) {
    val labels = options.map { "${fmt0(it)} $unit" }
    Row(Modifier.padding(start = 4.dp, bottom = 6.dp)) {
        ChipRow(labels, labels.getOrNull(options.indexOfFirst { kotlin.math.abs(it - value) < 1e-6 }),
            { l -> if (l != null) onPick(options[labels.indexOf(l)]) }, allLabel = null)
    }
}
