package dev.yzewe.rynet

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import dev.yzewe.rynet.vpn.RynetService
import dev.yzewe.rynet.vpn.islandDuration

// Debug source set only. No listener access, notification contents or network transport.
class IslandProbeActivity : Activity() {
    private val nm by lazy { getSystemService(NotificationManager::class.java)!! }
    // Only check method visibility. No third-party package or unapproved scene is queried.
    private val vendorMethods by lazy {
        listOf("getSceneStatus", "isSupportCustomFun").joinToString(" ") { name ->
            val visible = runCatching {
                NotificationManager::class.java.getDeclaredMethod(name, String::class.java, String::class.java)
            }.isSuccess
            name + "Visible=" + visible
        }
    }
    private val probeId = 13021
    private val main = Handler(Looper.getMainLooper())
    private lateinit var output: TextView
    private val rows = ArrayDeque<String>()
    private var mode = "idle"
    private var generation = 0
    private var started = SystemClock.elapsedRealtime()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 3, pad, pad * 3)
        }
        setContentView(ScrollView(this).apply { addView(box) })
        fun label(s: String) = TextView(this).apply { text = s; box.addView(this) }
        fun action(s: String, runAction: () -> Unit) {
            box.addView(Button(this).apply {
                text = s
                isAllCaps = false
                setOnClickListener { runAction() }
            })
        }
        label("ryNet · Origin Island").textSize = 23f
        label("Android " + Build.VERSION.RELEASE + " · API " + Build.VERSION.SDK_INT + " · " + Build.MODEL)
        if (Build.VERSION.SDK_INT < 36) {
            label("Android Live Updates недоступны до API 36. Запусти контрольный тест D для обычных уведомлений.")
        }
        state?.getStringArrayList("rows")?.let { rows.addAll(it) }
        mode = state?.getString("mode") ?: "idle"
        started = state?.getLong("start") ?: started
        label("Разреши уведомления. После каждого теста выйди на главный экран на 10 с, вернись и отметь результат. Тест исчезнет через минуту. VPN не нужен.")
        action("Открыть ryNet v3") {
            generation++
            nm.cancel(probeId)
            mode = "service"
            startActivity(Intent(this, dev.yzewe.rynet.ui.HomeActivity::class.java))
        }
        action("Разрешить уведомления") {
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            } else openSettings(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        }
        if (Build.VERSION.SDK_INT >= 36) {
            action("Настройки Live Updates") { openSettings(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS) }
            action("E · Время в островке · 60 секунд") { probe("E", true, true) }
            action("A · Таймер, обычный приоритет") { probe("A", true, false) }
            action("B · Текст, обычный приоритет") { probe("B", false, false) }
            action("C · Текст, низкий приоритет ryNet") { probe("C", false, true) }
        }
        action("D · Обычное уведомление без Live Updates") { probe("D", true, false) }
        action("Островок виден") { snapshot("visible") }
        action("Только в шторке") { snapshot("drawer_only") }
        action("Нигде не видно") { snapshot("absent") }
        action("Убрать тест и проверить ryNet") {
            generation++
            nm.cancel(probeId)
            mode = "service"
            snapshot("check")
        }
        action("Скопировать отчёт без содержимого уведомлений") {
            val header = "Island v3 / " + Build.MANUFACTURER + " " + Build.MODEL + " / Android " + Build.VERSION.RELEASE + " / API " + Build.VERSION.SDK_INT + " / " + packageName + " / " + vendorMethods
            getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("ryNet", header + "\n" + rows.joinToString("\n")))
            Toast.makeText(this, "Отчёт скопирован", Toast.LENGTH_SHORT).show()
        }
        output = label("").apply { setTextIsSelectable(true); textSize = 13f }
    }

    override fun onResume() {
        super.onResume()
        if (::output.isInitialized) snapshot("resume")
    }

    override fun onSaveInstanceState(out: Bundle) {
        out.putStringArrayList("rows", ArrayList(rows))
        out.putString("mode", mode)
        out.putLong("start", started)
        super.onSaveInstanceState(out)
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun record(s: String) {
        if (rows.size >= 64) rows.removeFirst()
        rows.addLast(((SystemClock.elapsedRealtime() - started) / 1000).toString() + "s " + mode + " " + s)
        output.text = rows.reversed().joinToString("\n\n")
    }

    private fun openSettings(action: String) {
        for (target in listOf(action, Settings.ACTION_APP_NOTIFICATION_SETTINGS).distinct()) {
            if (runCatching { startActivity(Intent(target).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)) }.isSuccess) return
        }
        record("settings_unavailable")
    }

    private fun probe(name: String, timer: Boolean, low: Boolean) {
        mode = name
        val token = ++generation
        runCatching {
            nm.cancel(probeId)
            if (!nm.areNotificationsEnabled()) {
                record("notifications_disabled")
                return
            }
            val channel = if (low) "island_low" else "island_normal"
            val importance = if (low) NotificationManager.IMPORTANCE_LOW else NotificationManager.IMPORTANCE_DEFAULT
            nm.createNotificationChannel(NotificationChannel(channel, "Island " + channel, importance).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            })
            val intent = Intent(this, IslandProbeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val builder = Notification.Builder(this, channel)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("ryNet · Тест островка")
                .setContentText("Проверка уведомления, 60 секунд")
                .setContentIntent(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
                .setOnlyAlertOnce(true).setOngoing(true).setTimeoutAfter(60000L)
                .setWhen(System.currentTimeMillis()).setShowWhen(timer).setUsesChronometer(timer)
            if (Build.VERSION.SDK_INT >= 36 && name != "D") {
                if (!timer) builder.setShortCriticalText("TEST")
                try {
                    builder.setRequestPromotedOngoing(true)
                } catch (_: NoSuchMethodError) {
                    builder.addExtras(Bundle().apply { putBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING, true) })
                }
            }
            if (name == "E" && Build.VERSION.SDK_INT >= 36) {
                val start = SystemClock.elapsedRealtime()
                builder.setShortCriticalText(islandDuration(0L))
                val refresh = object : Runnable {
                    override fun run() {
                        val elapsed = SystemClock.elapsedRealtime() - start
                        if (token != generation || elapsed >= 60_000L) return
                        runCatching {
                            if (nm.activeNotifications.none { it.id == probeId && it.tag == null }) return
                            builder.setShortCriticalText(islandDuration(elapsed))
                            builder.setTimeoutAfter(60_000L - elapsed)
                            nm.notify(probeId, builder.build())
                            main.postDelayed(this, 2000L)
                        }.onFailure { record("update_error=" + it.javaClass.simpleName) }
                    }
                }
                main.postDelayed(refresh, 2000L)
            }
            nm.notify(probeId, builder.build())
            record("posted_request " + channel)
            for (ms in listOf(1000L, 8000L)) main.postDelayed({ if (token == generation) snapshot("auto") }, ms)
        }.onFailure { record("post_error=" + it.javaClass.simpleName) }
    }

    private fun snapshot(event: String) {
        runCatching {
            val active = nm.activeNotifications
            val allowed = if (Build.VERSION.SDK_INT < 36) "n/a" else runCatching { nm.canPostPromotedNotifications().toString() }.getOrDefault("unknown")
            record(event + " notifications=" + nm.areNotificationsEnabled() + " allowed=" + allowed +
                " saver=" + getSystemService(PowerManager::class.java)?.isPowerSaveMode)
            for (id in listOf(probeId, RynetService.NOTIFICATION_ID, RynetService.PAUSE_ID)) {
                val n = active.firstOrNull { it.id == id && it.tag == null }?.notification
                if (n == null) {
                    if (id == probeId && mode in listOf("A", "B", "C", "D", "E") || id == RynetService.NOTIFICATION_ID && mode == "service") record("missing id=" + id)
                    continue
                }
                val eligible = if (Build.VERSION.SDK_INT < 36) "n/a" else runCatching { n.hasPromotableCharacteristics().toString() }.getOrDefault("unknown")
                record("id=" + id + " importance=" + nm.getNotificationChannel(n.channelId)?.importance +
                    " requested=" + (if (Build.VERSION.SDK_INT < 36) "n/a" else n.extras.getBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING).toString()) +
                    " eligible=" + eligible + " promoted=" + (if (Build.VERSION.SDK_INT < 36) "n/a" else ((n.flags and Notification.FLAG_PROMOTED_ONGOING) != 0).toString()) +
                    " ongoing=" + ((n.flags and Notification.FLAG_ONGOING_EVENT) != 0) +
                    " timer=" + n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) +
                    " grouped=" + (n.group != null) + " flags=" + n.flags.toString(16))
            }
        }.onFailure { record("read_error=" + it.javaClass.simpleName) }
    }
}
