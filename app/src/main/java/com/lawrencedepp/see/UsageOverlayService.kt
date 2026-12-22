package com.lawrencedepp.see

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class UsageOverlayService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var overlay: LinearLayout? = null
    private var windowManager: WindowManager? = null
    private var foregroundPackage: String? = null
    private var foregroundSince = 0L
    private var lastEventQuery = 0L
    private val totals = linkedMapOf<String, Long>()
    private val recency = mutableListOf<String>()
    private val excluded = setOf("com.lawrencedepp.see")
    private val tick = object : Runnable {
        override fun run() {
            pollUsage()
            renderOverlay()
            handler.postDelayed(this, 1500L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotification()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        loadToday()
        handler.post(tick)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    private fun createNotification() {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel("see_service", "See", NotificationManager.IMPORTANCE_MIN).apply {
                setSound(null, null)
                enableVibration(false)
            })
        }
        val notification: Notification = NotificationCompat.Builder(this, "see_service")
            .setSmallIcon(R.drawable.ic_see)
            .setContentTitle("See")
            .setContentText("الخدمة تعمل في الخلفية")
            .setOngoing(true)
            .setSilent(true)
            .build()
        startForeground(7001, notification)
    }

    private fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun loadToday() {
        val p = getSharedPreferences("usage_data", Context.MODE_PRIVATE)
        if (p.getString("day", null) != todayKey()) {
            p.edit().clear().putString("day", todayKey()).apply()
            return
        }
        p.getString("recency", "")?.split("|")?.filter { it.isNotBlank() }?.let { recency.addAll(it) }
        p.all.forEach { (key, value) ->
            if (key.startsWith("total:") && value is Long) totals[key.removePrefix("total:")] = value
        }
    }

    private fun saveToday() {
        val p = getSharedPreferences("usage_data", Context.MODE_PRIVATE)
        val edit = p.edit().putString("day", todayKey()).putString("recency", recency.joinToString("|"))
        totals.forEach { (pkg, ms) -> edit.putLong("total:" + pkg, ms) }
        edit.apply()
    }

    private fun pollUsage() {
        val now = System.currentTimeMillis()
        if (lastEventQuery == 0L || now - lastEventQuery > 24 * 60 * 60 * 1000L) lastEventQuery = now - 60_000L
        val manager = getSystemService(USAGE_STATS_SERVICE) as UsageStatsManager
        val events = manager.queryEvents(lastEventQuery, now)
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            if (pkg in excluded) continue
            when (event.eventType) {
                UsageEvents.Event.MOVE_TO_FOREGROUND,
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    foregroundPackage = pkg
                    foregroundSince = event.timeStamp
                    recency.remove(pkg)
                    recency.add(0, pkg)
                    while (recency.size > 5) recency.removeAt(recency.lastIndex)
                }
                UsageEvents.Event.MOVE_TO_BACKGROUND,
                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.ACTIVITY_STOPPED -> {
                    if (foregroundPackage == pkg && foregroundSince > 0L) {
                        val duration = (event.timeStamp - foregroundSince).coerceAtLeast(0L)
                        totals[pkg] = (totals[pkg] ?: 0L) + duration
                        foregroundPackage = null
                        foregroundSince = 0L
                    }
                }
            }
        }
        lastEventQuery = now
        saveToday()
    }

    private fun renderOverlay() {
        val wm = windowManager ?: return
        if (Build.VERSION.SDK_INT >= 23 && !android.provider.Settings.canDrawOverlays(this)) return
        val view = overlay ?: LinearLayout(this).also {
            overlay = it
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = 100
            }
            try { wm.addView(it, params) } catch (_: Exception) { overlay = null; return }
        }
        view.removeAllViews()
        view.orientation = LinearLayout.HORIZONTAL
        view.gravity = Gravity.CENTER
        view.setPadding(12, 8, 12, 8)
        view.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        recency.take(5).forEach { pkg ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(8, 0, 8, 0)
            }
            val icon = try { packageManager.getApplicationIcon(pkg) } catch (_: Exception) { null }
            if (icon != null) {
                item.addView(android.widget.ImageView(this).apply {
                    setImageDrawable(icon)
                    layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
                })
            }
            val elapsed = (totals[pkg] ?: 0L) + if (foregroundPackage == pkg && foregroundSince > 0L) (System.currentTimeMillis() - foregroundSince).coerceAtLeast(0L) else 0L
            val minutes = elapsed / 60_000L
            val label = if (minutes < 60) minutes.toString() + "د" else (minutes / 60).toString() + "س " + (minutes % 60).toString() + "د"
            item.addView(TextView(this).apply {
                text = label
                textSize = 11f
                setTextColor(android.graphics.Color.WHITE)
                setShadowLayer(2f, 0f, 1f, android.graphics.Color.BLACK)
            })
            view.addView(item)
        }
        view.visibility = if (recency.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        overlay?.let { try { windowManager?.removeView(it) } catch (_: Exception) {} }
        overlay = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}