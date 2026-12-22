package com.lawrencedepp.see

import android.app.Notification
import android.app.WallpaperManager
import android.content.ComponentName
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.view.inputmethod.InputMethodManager
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.os.PowerManager
import android.telephony.TelephonyManager
import android.content.pm.PackageManager
import android.content.pm.ApplicationInfo
import android.hardware.input.InputManager
import android.provider.Settings
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class UsageOverlayService : Service() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var workerThread: HandlerThread
    private lateinit var workerHandler: Handler
    private var overlay: LinearLayout? = null
    private var windowManager: WindowManager? = null
    private var touchPassThroughOpacity = 1f
    private var foregroundPackage: String? = null
    private var foregroundSince = 0L
    private var foregroundSinceElapsed = 0L
    private var lastEventQuery = 0L
    private var storedDay = ""
    private var lastInstalledRefresh = 0L
    private var clearGeneration = 0L
    private val totals = linkedMapOf<String, Long>()
    private val lastUsed = linkedMapOf<String, Long>()
    private val firstUsed = linkedMapOf<String, Long>()
    private val mediaCheckpoints = linkedMapOf<String, Long>()
    private val overlayItemContainers = linkedMapOf<String, LinearLayout>()
    private val overlayItemLabels = linkedMapOf<String, TextView>()
    private val overlayItemIcons = linkedMapOf<String, ImageView?>()
    private var lastIconRefreshElapsed = 0L
    private var loadedTypefaceName = ""
    private var loadedTypeface = Typeface.DEFAULT
    private var cachedAutoTextColor = android.graphics.Color.WHITE
    private var lastAutoTextColorRefresh = 0L
    private lateinit var database: UsageDatabase
    private val recency = mutableListOf<String>()
    private fun excludedPackages(): Set<String> =
        getSharedPreferences("see_settings", Context.MODE_PRIVATE)
            .getStringSet("excluded_apps", emptySet())?.toSet().orEmpty() + packageName

    private fun isGamePackage(pkg: String?): Boolean {
        if (pkg.isNullOrBlank()) return false
        return try {
            packageManager.getApplicationInfo(pkg, 0).category == ApplicationInfo.CATEGORY_GAME
        } catch (_: Exception) {
            false
        }
    }

    private fun isNavigationPackage(pkg: String?): Boolean {
        if (pkg.isNullOrBlank()) return false
        return try {
            packageManager.getApplicationInfo(pkg, 0).category == ApplicationInfo.CATEGORY_MAPS
        } catch (_: Exception) {
            false
        }
    }

    private fun hiddenOverlayPackages(): Set<String> =
        getSharedPreferences("see_settings", Context.MODE_PRIVATE)
            .getStringSet("hidden_overlay_apps", emptySet())?.toSet().orEmpty()
    private data class OverlayItem(val packageName: String, val durationMs: Long)
    @Volatile private var overlayItems: List<OverlayItem> = emptyList()
    @Volatile private var overlayForegroundPackage: String? = null
    @Volatile private var keyboardVisible = false
    @Volatile private var callActive = false
    private var screenInteractive = true
    private val keyboardPackages: Set<String> by lazy {
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).enabledInputMethodList.map { it.packageName }.toSet()
    }
    private val homePackages: Set<String> by lazy {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        packageManager.queryIntentActivities(homeIntent, 0).mapNotNull { it.activityInfo?.packageName }.toSet()
    }
    private val cameraPackages: Set<String> by lazy {
        listOf(MediaStore.ACTION_IMAGE_CAPTURE, MediaStore.ACTION_VIDEO_CAPTURE)
            .flatMap { action -> packageManager.queryIntentActivities(Intent(action), 0) }
            .mapNotNull { it.activityInfo?.packageName }.toSet()
    }

    private val tick = object : Runnable {
        override fun run() {
            try {
                pollUsage()
                publishOverlaySnapshot()
                mainHandler.post { renderOverlay() }
            } catch (_: Exception) {
            } finally {
                if (::workerHandler.isInitialized) workerHandler.postDelayed(this, 1500L)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotification()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        touchPassThroughOpacity = maximumTouchPassThroughOpacity()
        screenInteractive = (getSystemService(POWER_SERVICE) as PowerManager).isInteractive
        database = UsageDatabase(this)
        loadToday()
        workerThread = HandlerThread("SeeUsageTracker").apply { start() }
        workerHandler = Handler(workerThread.looper)
        workerHandler.post(tick)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    private fun createNotification() {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel("see_service", "See", NotificationManager.IMPORTANCE_MIN).apply {
                    setSound(null, null)
                    enableVibration(false)
                }
            )
        }
        val notification: Notification = NotificationCompat.Builder(this, "see_service")
            .setSmallIcon(R.drawable.ic_see)
            .setContentTitle("See")
            .setContentText(SeeText.t(this, "الخدمة تعمل في الخلفية", "Running in the background"))
            .setOngoing(true)
            .setSilent(true)
            .build()
        startForeground(7001, notification)
    }

    private fun todayKey(time: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(time))

    private fun startOfToday(time: Long = System.currentTimeMillis()): Long {
        return Calendar.getInstance().apply {
            timeInMillis = time
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun loadToday() {
        val prefs = getSharedPreferences("usage_data", Context.MODE_PRIVATE)
        storedDay = prefs.getString("day", "") ?: ""
        lastEventQuery = prefs.getLong("last_event_query", 0L)
        clearGeneration = prefs.getLong("clear_generation", 0L)
        val pendingClear = clearGeneration != prefs.getLong("applied_clear_generation", 0L)
        if (pendingClear) {
            totals.clear()
            lastUsed.clear()
            firstUsed.clear()
            recency.clear()
            mediaCheckpoints.clear()
            foregroundPackage = null
            foregroundSince = 0L
            foregroundSinceElapsed = 0L
            storedDay = todayKey()
            lastEventQuery = maxOf(startOfToday(), System.currentTimeMillis() - 2_000L)
        } else if (storedDay != todayKey()) {
            totals.clear()
            lastUsed.clear()
            firstUsed.clear()
            recency.clear()
            storedDay = todayKey()
            foregroundPackage = prefs.getString("foreground_package", null)
            val elapsedNow = SystemClock.elapsedRealtime()
            val nowWall = System.currentTimeMillis()
            val midnight = startOfToday(nowWall)
            val savedElapsed = prefs.getLong("foreground_since_elapsed", 0L)
            if (foregroundPackage != null && savedElapsed in 1L..elapsedNow) {
                foregroundSince = midnight
                foregroundSinceElapsed = (elapsedNow - (nowWall - midnight)).coerceAtLeast(0L)
            } else {
                foregroundPackage = null
                foregroundSince = 0L
                foregroundSinceElapsed = 0L
            }
            lastEventQuery = midnight
            restoreMediaCheckpoints(prefs, (SystemClock.elapsedRealtime() - (nowWall - midnight)).coerceAtLeast(0L))
            foregroundPackage?.let { pkg ->
                addToRecency(pkg)
                lastUsed[pkg] = midnight
                firstUsed[pkg] = midnight
            }
        } else {
            prefs.getString("recency", "")?.split("|")
                ?.filter { it.isNotBlank() }
                ?.let { recency.addAll(it.take(5)) }
            database.readDay(storedDay).forEach { row ->
                totals[row.packageName] = row.durationMs
                lastUsed[row.packageName] = row.lastUsedMs
                firstUsed[row.packageName] = row.firstUsedMs
            }
            foregroundPackage = prefs.getString("foreground_package", null)
            foregroundSince = prefs.getLong("foreground_since", 0L)
            foregroundSinceElapsed = prefs.getLong("foreground_since_elapsed", 0L)
            if (foregroundPackage != null && foregroundSinceElapsed > SystemClock.elapsedRealtime()) {
                foregroundSince = System.currentTimeMillis()
                foregroundSinceElapsed = SystemClock.elapsedRealtime()
            }
            restoreMediaCheckpoints(prefs)
        }
        if (lastEventQuery <= 0L) lastEventQuery = maxOf(startOfToday(), System.currentTimeMillis() - 60_000L)
        if (pendingClear) saveToday()
        applyRetentionPolicy()
    }


    private fun restoreMediaCheckpoints(prefs: android.content.SharedPreferences, notBefore: Long = 0L) {
        mediaCheckpoints.clear()
        val elapsedNow = SystemClock.elapsedRealtime()
        prefs.getStringSet("media_packages", emptySet()).orEmpty().forEach { pkg ->
            val saved = prefs.getLong("media_since:$pkg", 0L)
            if (saved > 0L && saved <= elapsedNow) mediaCheckpoints[pkg] = maxOf(saved, notBefore)
        }
    }

    private fun applyRetentionPolicy() {
        val days = getSharedPreferences("see_settings", Context.MODE_PRIVATE).getInt("retention_days", 0)
        if (days > 0) {
            val cutoff = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -days) }
            database.deleteBefore(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cutoff.time))
        }
    }

    private fun saveToday() {
        val prefs = getSharedPreferences("usage_data", Context.MODE_PRIVATE)
        database.saveDay(storedDay, totals, lastUsed, firstUsed)
        val edit = prefs.edit()
            .putString("day", storedDay)
            .putString("recency", recency.joinToString("|"))
            .putLong("last_event_query", lastEventQuery)
            .putString("foreground_package", foregroundPackage)
            .putLong("foreground_since", foregroundSince)
            .putLong("foreground_since_elapsed", foregroundSinceElapsed)
            .putLong("applied_clear_generation", clearGeneration)
        edit.putStringSet("media_packages", mediaCheckpoints.keys.toSet())
        mediaCheckpoints.forEach { (pkg, checkpoint) -> edit.putLong("media_since:$pkg", checkpoint) }
        edit.commit()
    }

    private fun rollDayIfNeeded(now: Long) {
        val key = todayKey(now)
        if (storedDay == key) return
        val midnight = startOfToday(now)
        val activePackage = foregroundPackage
        val elapsedNow = SystemClock.elapsedRealtime()
        val midnightElapsed = (elapsedNow - (now - midnight)).coerceAtLeast(0L)
        if (activePackage != null && foregroundSinceElapsed > 0L && midnightElapsed > foregroundSinceElapsed) {
            totals[activePackage] = (totals[activePackage] ?: 0L) + (midnightElapsed - foregroundSinceElapsed)
        }
        mediaCheckpoints.toMap().forEach { (pkg, checkpoint) ->
            if (midnightElapsed > checkpoint) {
                totals[pkg] = (totals[pkg] ?: 0L) + (midnightElapsed - checkpoint)
                mediaCheckpoints[pkg] = midnightElapsed
            }
        }
        database.saveDay(storedDay, totals, lastUsed, firstUsed)
        totals.clear()
        lastUsed.clear()
        firstUsed.clear()
        recency.clear()
        if (activePackage != null) {
            addToRecency(activePackage)
            lastUsed[activePackage] = midnight
            firstUsed[activePackage] = midnight
        }
        mediaCheckpoints.keys.toList().forEach { pkg ->
            addToRecency(pkg)
            lastUsed[pkg] = midnight
            firstUsed[pkg] = midnight
        }
        foregroundSince = if (activePackage != null) midnight else 0L
        foregroundSinceElapsed = if (activePackage != null) midnightElapsed else 0L
        storedDay = key
        lastEventQuery = maxOf(lastEventQuery, midnight)
        applyRetentionPolicy()
    }


    private fun updateMediaUsage() {
        val playingPackages = try {
            if (!MediaAccess.isGranted(this)) emptySet()
            else {
                val manager = getSystemService("media_session") ?: throw IllegalStateException("Media session service unavailable")
                @Suppress("UNCHECKED_CAST")
                val controllers = manager.javaClass
                    .getMethod("getActiveSessions", ComponentName::class.java)
                    .invoke(manager, ComponentName(this, SeeMediaNotificationListener::class.java)) as? List<Any>
                    ?: emptyList()
                controllers.mapNotNull { controller ->
                    val state = controller.javaClass.getMethod("getPlaybackState").invoke(controller)
                    val stateValue = state?.javaClass?.getMethod("getState")?.invoke(state) as? Int
                    if (stateValue == 3) {
                        controller.javaClass.getMethod("getPackageName").invoke(controller) as? String
                    } else null
                }.filter { it != foregroundPackage && it !in excludedPackages() && it !in homePackages }.toSet()
            }
        } catch (_: SecurityException) {
            emptySet()
        } catch (_: Exception) {
            emptySet()
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        mediaCheckpoints.toMap().forEach { (pkg, checkpoint) ->
            if (pkg in playingPackages) {
                val delta = (nowElapsed - checkpoint).coerceAtLeast(0L)
                if (delta > 0L) totals[pkg] = (totals[pkg] ?: 0L) + delta
                if (pkg !in recency) addToRecency(pkg)
                if (pkg !in lastUsed) lastUsed[pkg] = nowWall
                if (pkg !in firstUsed) firstUsed[pkg] = nowWall
                mediaCheckpoints[pkg] = nowElapsed
            } else {
                mediaCheckpoints.remove(pkg)
            }
        }
        playingPackages.filterNot { it in mediaCheckpoints }.forEach { pkg ->
            mediaCheckpoints[pkg] = nowElapsed
            addToRecency(pkg)
            lastUsed[pkg] = nowWall
            firstUsed.putIfAbsent(pkg, nowWall)
        }
    }

    private fun flushActiveUsage() {
        val pkg = foregroundPackage ?: return
        if (foregroundSinceElapsed <= 0L) return
        val nowElapsed = SystemClock.elapsedRealtime()
        val delta = (nowElapsed - foregroundSinceElapsed).coerceAtLeast(0L)
        if (delta > 0L) totals[pkg] = (totals[pkg] ?: 0L) + delta
        foregroundSinceElapsed = nowElapsed
        foregroundSince = System.currentTimeMillis()
        lastUsed[pkg] = foregroundSince
        firstUsed.putIfAbsent(pkg, foregroundSince)
    }

    private fun addToRecency(pkg: String) {
        recency.remove(pkg)
        recency.add(0, pkg)
        while (recency.size > 5) recency.removeAt(recency.lastIndex)
    }

    private fun closeForeground(at: Long, atElapsed: Long = SystemClock.elapsedRealtime()) {
        val pkg = foregroundPackage ?: return
        if (foregroundSinceElapsed > 0L) {
            val duration = (atElapsed - foregroundSinceElapsed).coerceAtLeast(0L)
            if (duration > 0L) totals[pkg] = (totals[pkg] ?: 0L) + duration
        }
        lastUsed[pkg] = maxOf(lastUsed[pkg] ?: 0L, at)
        foregroundPackage = null
        foregroundSince = 0L
        foregroundSinceElapsed = 0L
    }


    private fun updateCallState() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY) ||
            checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            callActive = false
            return
        }
        callActive = try {
            (getSystemService(TELEPHONY_SERVICE) as TelephonyManager).callState != TelephonyManager.CALL_STATE_IDLE
        } catch (_: Exception) {
            false
        }
    }

    private fun isForegroundStartEvent(type: Int): Boolean =
        type == UsageEvents.Event.MOVE_TO_FOREGROUND ||
            (Build.VERSION.SDK_INT >= 29 && type == UsageEvents.Event.ACTIVITY_RESUMED)

    private fun isForegroundEndEvent(type: Int): Boolean =
        type == UsageEvents.Event.MOVE_TO_BACKGROUND ||
            (Build.VERSION.SDK_INT >= 29 && type == UsageEvents.Event.ACTIVITY_PAUSED)

    private fun pollUsage() {
        val now = System.currentTimeMillis()
        updateCallState()
        rollDayIfNeeded(now)
        val currentGeneration = getSharedPreferences("usage_data", Context.MODE_PRIVATE).getLong("clear_generation", 0L)
        if (currentGeneration != clearGeneration) {
            totals.clear()
            lastUsed.clear()
            firstUsed.clear()
            recency.clear()
            mediaCheckpoints.clear()
            foregroundPackage?.let { pkg ->
                foregroundSince = now
                foregroundSinceElapsed = SystemClock.elapsedRealtime()
                addToRecency(pkg)
                lastUsed[pkg] = now
                firstUsed[pkg] = now
            }
            clearGeneration = currentGeneration
        }
        val usagePrefs = getSharedPreferences("usage_data", Context.MODE_PRIVATE)
        val removedPackages = usagePrefs.getStringSet("removed_packages", emptySet())?.toSet().orEmpty()
        if (removedPackages.isNotEmpty()) {
            removedPackages.forEach { pkg ->
                totals.remove(pkg)
                lastUsed.remove(pkg)
                firstUsed.remove(pkg)
                recency.remove(pkg)
                mediaCheckpoints.remove(pkg)
            }
            usagePrefs.edit().remove("removed_packages").apply()
        }
        if (now - lastInstalledRefresh >= 30_000L) {
            val installed = packageManager.getInstalledApplications(0).map { it.packageName }.toSet()
            val removed = totals.keys.filter { it !in installed }
            removed.forEach { pkg ->
                totals.remove(pkg)
                lastUsed.remove(pkg)
                firstUsed.remove(pkg)
                recency.remove(pkg)
            }
            lastInstalledRefresh = now
        }
        val manager = getSystemService(USAGE_STATS_SERVICE) as UsageStatsManager
        val from = if (lastEventQuery > 0L && lastEventQuery <= now) lastEventQuery
            else maxOf(startOfToday(now), now - 60_000L)
        val events = manager.queryEvents(from, now)
        val event = UsageEvents.Event()
        val todayStart = startOfToday(now)

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val timestamp = event.timeStamp
            val elapsedNow = SystemClock.elapsedRealtime()
            val eventElapsed = (elapsedNow - (now - timestamp)).coerceIn(0L, elapsedNow)
            if (Build.VERSION.SDK_INT >= 29) {
                when (event.eventType) {
                    UsageEvents.Event.SCREEN_NON_INTERACTIVE -> {
                        screenInteractive = false
                        closeForeground(timestamp, eventElapsed)
                        continue
                    }
                    UsageEvents.Event.SCREEN_INTERACTIVE -> {
                        screenInteractive = true
                        continue
                    }
                }
            }
            val pkg = event.packageName ?: continue
            if (pkg in keyboardPackages) {
                if (isForegroundStartEvent(event.eventType)) keyboardVisible = true
                else if (isForegroundEndEvent(event.eventType)) keyboardVisible = false
                continue
            }
            if (pkg in homePackages) {
                closeForeground(timestamp, eventElapsed)
                continue
            }
            if (pkg in excludedPackages()) continue
            if (isForegroundStartEvent(event.eventType)) {
                if (foregroundPackage != pkg) {
                    closeForeground(timestamp, eventElapsed)
                    foregroundPackage = pkg
                    foregroundSince = maxOf(timestamp, todayStart)
                    foregroundSinceElapsed = if (timestamp < todayStart) {
                        (eventElapsed - (todayStart - timestamp)).coerceAtLeast(0L)
                    } else eventElapsed
                } else if (foregroundSinceElapsed <= 0L) {
                    foregroundSince = maxOf(timestamp, todayStart)
                    foregroundSinceElapsed = eventElapsed
                }
                addToRecency(pkg)
                lastUsed[pkg] = timestamp
                firstUsed.putIfAbsent(pkg, timestamp)
            } else if (isForegroundEndEvent(event.eventType)) {
                if (foregroundPackage == pkg) closeForeground(timestamp, eventElapsed)
            }
        }

        updateMediaUsage()
        if (foregroundPackage in excludedPackages()) closeForeground(now)
        val excludedNow = excludedPackages()
        recency.removeAll { it in excludedNow }
        flushActiveUsage()
        lastEventQuery = now
        saveToday()
    }


    private fun publishOverlaySnapshot() {
        val nowElapsed = SystemClock.elapsedRealtime()
        overlayForegroundPackage = foregroundPackage
        overlayItems = recency.take(5).map { pkg ->
            val active = if (foregroundPackage == pkg && foregroundSinceElapsed > 0L) {
                (nowElapsed - foregroundSinceElapsed).coerceAtLeast(0L)
            } else 0L
            OverlayItem(pkg, (totals[pkg] ?: 0L) + active)
        }
    }

    private fun maximumTouchPassThroughOpacity(): Float {
        if (Build.VERSION.SDK_INT < 31) return 1f
        return try {
            (getSystemService(Context.INPUT_SERVICE) as InputManager)
                .maximumObscuringOpacityForTouch.coerceIn(0f, 1f)
        } catch (_: Exception) {
            0.8f
        }
    }

    private fun hasUsageAccess(): Boolean {
        val ops = getSystemService(Context.APP_OPS_SERVICE) as android.app.AppOpsManager
        @Suppress("DEPRECATION")
        return ops.checkOpNoThrow(
            android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
            android.os.Process.myUid(),
            packageName
        ) == android.app.AppOpsManager.MODE_ALLOWED
    }

    private fun renderOverlay() {
        val wm = windowManager ?: return
        if (!hasUsageAccess()) {
            overlay?.visibility = View.GONE
            return
        }
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            overlay?.let { try { wm.removeView(it) } catch (_: Exception) { } }
            overlay = null
            overlayItemContainers.clear()
            overlayItemLabels.clear()
            overlayItemIcons.clear()
            return
        }

        val view = overlay ?: LinearLayout(this).also { container ->
            overlay = container
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    (if (Build.VERSION.SDK_INT >= 27) WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED else 0),
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                alpha = touchPassThroughOpacity
                val prefs = getSharedPreferences("overlay_settings", Context.MODE_PRIVATE)
                val landscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                val xFraction = prefs.getFloat(if (landscape) "landscape_x" else "portrait_x", 0.5f)
                val yFraction = prefs.getFloat(if (landscape) "landscape_y" else "portrait_y", 0.10f)
                x = ((xFraction.coerceIn(0f, 1f) - 0.5f) * resources.displayMetrics.widthPixels).toInt()
                y = (yFraction.coerceIn(0f, 1f) * resources.displayMetrics.heightPixels - dp(28)).toInt().coerceAtLeast(0)
            }
            try {
                wm.addView(container, params)
            } catch (_: Exception) {
                overlay = null
                return
            }
        }

        view.removeAllViews()
        view.orientation = LinearLayout.HORIZONTAL
        view.layoutDirection = View.LAYOUT_DIRECTION_LTR
        view.gravity = Gravity.CENTER
        view.setPadding(dp(12), dp(8), dp(12), dp(8))
        view.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        val overlayPrefs = getSharedPreferences("overlay_settings", Context.MODE_PRIVATE)
        val iconAlpha = overlayPrefs.getInt("icon_alpha", 100).coerceIn(0, 100) / 100f
        val textAlpha = overlayPrefs.getInt("text_alpha", 100).coerceIn(0, 100) / 100f
        val itemGap = overlayPrefs.getInt("item_gap", 16).coerceIn(0, 48)
        val iconTextGap = overlayPrefs.getInt("icon_text_gap", 0).coerceIn(0, 24)
        val textColor = when (overlayPrefs.getInt("text_color_choice", 0)) {
            1 -> android.graphics.Color.WHITE
            2 -> android.graphics.Color.BLACK
            3 -> android.graphics.Color.rgb(174, 132, 255)
            else -> automaticTextColor()
        }
        val shadow = overlayPrefs.getInt("text_shadow", 2).coerceIn(0, 10).toFloat()
        val fontName = overlayPrefs.getString("font_name", "sans-serif") ?: "sans-serif"
        val refreshIcons = SystemClock.elapsedRealtime() - lastIconRefreshElapsed >= 60_000L
        val visiblePackages = overlayItems.map { it.packageName }.toSet()
        (overlayItemContainers.keys - visiblePackages).forEach { pkg ->
            overlayItemContainers.remove(pkg)
            overlayItemLabels.remove(pkg)
            overlayItemIcons.remove(pkg)
        }
        overlayItems.forEach { overlayItem ->
            val pkg = overlayItem.packageName
            var container = overlayItemContainers[pkg]
            if (container == null) {
                container = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                }
                val icon = ImageView(this).apply {
                    val drawable = try { packageManager.getApplicationIcon(pkg) }
                    catch (_: Exception) { packageManager.defaultActivityIcon }
                    setImageDrawable(drawable)
                    layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
                }
                if (icon != null) {
                    container.addView(icon)
                }
                val label = TextView(this).apply { textSize = 11f }
                container.addView(label)
                overlayItemContainers[pkg] = container
                overlayItemLabels[pkg] = label
                overlayItemIcons[pkg] = icon
            } else if (refreshIcons) {
                try { overlayItemIcons[pkg]?.setImageDrawable(packageManager.getApplicationIcon(pkg)) } catch (_: Exception) { }
            }
            container.setPadding(dp(itemGap / 2), 0, dp(itemGap / 2), 0)
            overlayItemIcons[pkg]?.alpha = iconAlpha
            val minutes = overlayItem.durationMs / 60_000L
            val labelText = if (minutes < 60L) {
                SeeText.t(this, minutes.toString() + "د", minutes.toString() + "m")
            } else {
                SeeText.t(this,
                    (minutes / 60).toString() + "س " + (minutes % 60).toString() + "د",
                    (minutes / 60).toString() + "h " + (minutes % 60).toString() + "m")
            }
            val label = overlayItemLabels[pkg] ?: return@forEach
            label.text = labelText
            label.typeface = overlayTypeface(fontName)
            label.setTextColor(textColor)
            label.alpha = textAlpha
            label.setShadowLayer(shadow, 0f, 1f, if (shadow > 0f) android.graphics.Color.BLACK else android.graphics.Color.TRANSPARENT)
            label.layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(iconTextGap) }
            view.addView(container)
        }
        if (refreshIcons) lastIconRefreshElapsed = SystemClock.elapsedRealtime()
        val autoHidePrefs = getSharedPreferences("see_settings", Context.MODE_PRIVATE)
        val hideForCurrentApp = overlayForegroundPackage in hiddenOverlayPackages() ||
            (autoHidePrefs.getBoolean("auto_hide_camera", true) && overlayForegroundPackage in cameraPackages) ||
            (autoHidePrefs.getBoolean("auto_hide_games", true) && isGamePackage(overlayForegroundPackage)) ||
            (autoHidePrefs.getBoolean("auto_hide_navigation", true) && isNavigationPackage(overlayForegroundPackage))
        val hideForKeyboard = keyboardVisible && autoHidePrefs.getBoolean("auto_hide_keyboard", true)
        val hideForCall = callActive && autoHidePrefs.getBoolean("auto_hide_calls", true)
        view.visibility = if (overlayItems.isEmpty() || !overlayPrefs.getBoolean("overlay_enabled", true) ||
            hideForCurrentApp || hideForKeyboard || hideForCall) View.GONE else View.VISIBLE
        val params = view.layoutParams as? WindowManager.LayoutParams
        if (params != null) {
            val landscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            val xFraction = overlayPrefs.getFloat(if (landscape) "landscape_x" else "portrait_x", 0.5f)
            val yFraction = overlayPrefs.getFloat(if (landscape) "landscape_y" else "portrait_y", 0.10f)
            params.width = WindowManager.LayoutParams.WRAP_CONTENT
            params.alpha = touchPassThroughOpacity
            params.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            val screenWidth = resources.displayMetrics.widthPixels
            val centerX = (xFraction.coerceIn(0f, 1f) * screenWidth)
                .coerceIn(view.width / 2f, (screenWidth - view.width / 2f).coerceAtLeast(view.width / 2f))
            params.x = (centerX - screenWidth / 2f).toInt()
            params.y = (yFraction.coerceIn(0f, 1f) * resources.displayMetrics.heightPixels - view.height / 2f).toInt().coerceIn(0, (resources.displayMetrics.heightPixels - view.height).coerceAtLeast(0))
            try { wm.updateViewLayout(view, params) } catch (_: Exception) { }
        }
    }


    private fun automaticTextColor(): Int {
        val now = SystemClock.elapsedRealtime()
        if (now - lastAutoTextColorRefresh < 60_000L) return cachedAutoTextColor
        lastAutoTextColorRefresh = now
        cachedAutoTextColor = try {
            if (Build.VERSION.SDK_INT >= 27) {
                val wallpaperColors = (getSystemService(WALLPAPER_SERVICE) as WallpaperManager).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
                val primary = wallpaperColors?.primaryColor?.toArgb()
                if (primary != null && android.graphics.Color.luminance(primary) > 0.5f) android.graphics.Color.BLACK else android.graphics.Color.WHITE
            } else android.graphics.Color.WHITE
        } catch (_: Exception) {
            android.graphics.Color.WHITE
        }
        return cachedAutoTextColor
    }
    private fun overlayTypeface(name: String): Typeface {
        if (name == loadedTypefaceName) return loadedTypeface
        loadedTypefaceName = name
        loadedTypeface = try {
            val file = File(File(filesDir, "fonts"), name)
            if (name.startsWith("custom_") && file.exists()) Typeface.createFromFile(file)
            else Typeface.create(name, Typeface.NORMAL)
        } catch (_: Exception) {
            Typeface.DEFAULT
        }
        return loadedTypeface
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        if (::workerHandler.isInitialized) workerHandler.removeCallbacks(tick)
        if (::workerThread.isInitialized) {
            workerThread.quitSafely()
            try { workerThread.join(2000L) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
        }
        mainHandler.removeCallbacksAndMessages(null)
        overlay?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {
            }
        }
        overlay = null
        if (::database.isInitialized) database.closeDatabase()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
