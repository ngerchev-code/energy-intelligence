package com.ngerchev.energy.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ngerchev.energy.MainActivity
import com.ngerchev.energy.R
import com.ngerchev.energy.logic.Alert
import com.ngerchev.energy.logic.AlertRules
import com.ngerchev.energy.logic.AlertSettings
import com.ngerchev.energy.logic.ArbLogic
import com.ngerchev.energy.logic.CarbonLogic
import com.ngerchev.energy.logic.CommodityLogic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/** Owner's alert settings and the keys already sent. Lives only on the phone. */
class AlertStore(context: Context) {
    private val p = context.getSharedPreferences("alerts", Context.MODE_PRIVATE)
    var enabled: Boolean get() = p.getBoolean("enabled", true); set(v) { p.edit().putBoolean("enabled", v).apply() }
    var asked: Boolean get() = p.getBoolean("asked", false); set(v) { p.edit().putBoolean("asked", v).apply() }
    var lastCheck: Long get() = p.getLong("last_check", 0); set(v) { p.edit().putLong("last_check", v).apply() }
    var lastSent: String get() = p.getString("last_sent", "") ?: ""; set(v) { p.edit().putString("last_sent", v).apply() }

    var settings: AlertSettings
        get() = AlertSettings(
            p.getBoolean("neg", true), p.getBoolean("bat", true), p.getFloat("bat_eur", 250f).toDouble(),
            p.getBoolean("peak", true), p.getFloat("peak_eur", 300f).toDouble(),
            p.getBoolean("co2", true), p.getFloat("co2_pct", 5f).toDouble(), p.getBoolean("gas", true), p.getFloat("gas_pct", 8f).toDouble(), p.getBoolean("weekly", true), p.getBoolean("stops", true))
        set(s) {
            p.edit().putBoolean("neg", s.negative).putBoolean("bat", s.battery).putFloat("bat_eur", s.batteryEur.toFloat())
                .putBoolean("peak", s.peak).putFloat("peak_eur", s.peakEur.toFloat()).putBoolean("co2", s.co2)
                .putFloat("co2_pct", s.co2Pct.toFloat()).putBoolean("gas", s.gas).putFloat("gas_pct", s.gasPct.toFloat()).putBoolean("weekly", s.weekly).putBoolean("stops", s.stops).apply()
        }

    /** key|epochDay, pruned after 60 days. */
    fun sent(): Set<String> = p.getStringSet("sent", emptySet()).orEmpty().map { it.substringBefore('|') }.toSet()
    fun markSent(keys: List<String>) {
        val today = System.currentTimeMillis() / 86_400_000
        val keep = p.getStringSet("sent", emptySet()).orEmpty().filter { (it.substringAfter('|').toLongOrNull() ?: 0) > today - 60 }
        p.edit().putStringSet("sent", (keep + keys.map { "$it|$today" }).toSet()).apply()
    }
}

/** Every ~2 hours: reads the public feed and notifies about events the owner asked for. */
class AlertWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val store = AlertStore(applicationContext)
        if (!store.enabled) return@withContext Result.success()
        fun get(name: String): String? = runCatching {
            val c = URL("${EnergyRepository.FEED}/$name").openConnection() as HttpURLConnection
            c.connectTimeout = 20_000; c.readTimeout = 40_000
            try { c.inputStream.bufferedReader().readText() } finally { c.disconnect() }
        }.getOrNull()?.takeIf { it.trimStart().startsWith("{") }
        val arb = get("bess.json")?.let { runCatching { ArbLogic.parse(it) }.getOrNull() }
        val carbon = get("carbon.json")?.let { runCatching { CarbonLogic.parse(it) }.getOrNull() }
        val gas = get("commodities.json")?.let { runCatching { CommodityLogic.parse(it).bgh["DA"] }.getOrNull() }
        val weekly = get("weekly.json")?.let { runCatching { com.ngerchev.energy.logic.WeeklyLogic.parse(it) }.getOrNull() }
        val units = get("feed.json")?.let { runCatching { FeedParser.parse(it).units }.getOrNull() }
        if (arb == null && carbon == null && gas == null && weekly == null && units == null) return@withContext Result.retry()
        val fresh = AlertRules.fresh(AlertRules.evaluate(store.settings, arb, carbon, gas, weekly, units), store.sent())
        store.lastCheck = System.currentTimeMillis()
        if (fresh.isNotEmpty() && notify(applicationContext, fresh.take(4))) {
            store.markSent(fresh.map { it.key })
            store.lastSent = fresh.first().title
        }
        Result.success()
    }

    companion object {
        const val CHANNEL = "market_alerts"
        private const val WORK = "market-alerts"

        /** Starts or stops the periodic check to match the owner's switch. */
        fun sync(ctx: Context) {
            val wm = WorkManager.getInstance(ctx)
            if (!AlertStore(ctx).enabled) { wm.cancelUniqueWork(WORK); return }
            val req = PeriodicWorkRequestBuilder<AlertWorker>(2, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
            wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun checkNow(ctx: Context) {
            WorkManager.getInstance(ctx).enqueue(OneTimeWorkRequestBuilder<AlertWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
        }

        fun canNotify(ctx: Context) = (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(ctx).areNotificationsEnabled()

        fun notify(ctx: Context, alerts: List<Alert>): Boolean {
            if (!canNotify(ctx)) return false
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Пазарни сигнали", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Отрицателна цена утре, пик, печалба за батерия, скок на CO₂ и газа, спрял блок, седмичен бюлетин"
            })
            alerts.forEach { a ->
                val open = Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_SCREEN, a.screen)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                val pi = PendingIntent.getActivity(ctx, a.key.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                val n = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_launcher_monochrome)
                    .setColor(0xFF1D5F86.toInt()).setContentTitle(a.title).setContentText(a.text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(a.text)).setContentIntent(pi).setAutoCancel(true).build()
                runCatching { NotificationManagerCompat.from(ctx).notify(a.key.hashCode(), n) }
            }
            return true
        }
    }
}
