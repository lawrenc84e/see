package com.lawrencedepp.see

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNextPermissionIfNeeded()
        render()
    }

    override fun onResume() {
        super.onResume()
        if (allRequiredAccessGranted()) {
            ContextCompat.startForegroundService(this, Intent(this, UsageOverlayService::class.java))
        }
        render()
    }

    private fun hasUsageAccess(): Boolean {
        val ops = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        return ops.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            android.os.Process.myUid(),
            packageName
        ) == AppOpsManager.MODE_ALLOWED
    }

    private fun hasNotificationPermission(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun hasMediaAccess(): Boolean = MediaAccess.isGranted(this)

    private fun hasPhoneStatePermission(): Boolean =
        !packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY) ||
            Build.VERSION.SDK_INT < 23 ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED

    private fun allRequiredAccessGranted(): Boolean =
        hasNotificationPermission() && hasUsageAccess() &&
            (Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this)) && hasMediaAccess() &&
            hasPhoneStatePermission()

    private fun requestNextPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 && !hasNotificationPermission()) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 41)
        }
    }

    private fun render() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutDirection = SeeText.layoutDirection(this@MainActivity)
            setPadding(dp(22), dp(28), dp(22), dp(24))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(13, 10, 31), Color.rgb(38, 22, 75), Color.rgb(18, 15, 42))
            )
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        content.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_see)
            layoutParams = LinearLayout.LayoutParams(dp(76), dp(76)).apply {
                gravity = Gravity.CENTER
                bottomMargin = dp(8)
            }
        })
        content.addView(TextView(this).apply {
            text = "See"
            textSize = 34f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
        })
        content.addView(TextView(this).apply {
            text = SeeText.t(this@MainActivity, "متابعة استخدام تطبيقاتك في الوقت الفعلي", "Track your app usage in real time")
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(0xFFD4C9F5.toInt())
            setPadding(0, dp(6), 0, dp(22))
        })

        addPermissionCard(content, "🔔", SeeText.t(this, "إشعارات الخدمة", "Service notifications"), SeeText.t(this, "لإظهار حالة عمل See في الخلفية.", "Shows that See is running in the background."), hasNotificationPermission())
        addPermissionCard(content, "📊", SeeText.t(this, "إحصاءات الاستخدام", "Usage access"), SeeText.t(this, "لرصد التطبيقات النشطة وحساب مدة استخدامها.", "Detects active apps and measures their usage time."), hasUsageAccess())
        addPermissionCard(content, "◫", SeeText.t(this, "الظهور فوق التطبيقات", "Display over other apps"), SeeText.t(this, "لعرض الشريط العائم فوق التطبيقات والشاشة الرئيسية.", "Displays the floating bar over apps and the home screen."), Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this))
        addPermissionCard(content, "♫", SeeText.t(this, "رصد تشغيل الوسائط بالخلفية", "Background media detection"), SeeText.t(this, "لرصد تشغيل الموسيقى والوسائط فعلياً في الخلفية.", "Detects actual music and media playback in the background."), hasMediaAccess())
        addPermissionCard(content, "☎", SeeText.t(this, "حالة المكالمات", "Call-state access"), SeeText.t(this, "لإخفاء الشريط تلقائياً أثناء المكالمات.", "Automatically hides the overlay during phone calls."), hasPhoneStatePermission())

        when {
            !hasNotificationPermission() -> addActionButton(content, SeeText.t(this@MainActivity, "السماح بإشعار الخدمة", "Allow service notification")) { requestNextPermissionIfNeeded() }
            !hasUsageAccess() -> addActionButton(content, SeeText.t(this@MainActivity, "منح صلاحية إحصاءات الاستخدام", "Grant usage access")) {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
            Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this) ->
                addActionButton(content, SeeText.t(this@MainActivity, "السماح بالظهور فوق التطبيقات", "Allow display over other apps")) {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                }
            !hasMediaAccess() ->
                addActionButton(content, SeeText.t(this@MainActivity, "السماح برصد تشغيل الموسيقى والوسائط بالخلفية", "Allow background media playback detection")) {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
            !hasPhoneStatePermission() ->
                addActionButton(content, SeeText.t(this@MainActivity, "السماح بمعرفة حالة المكالمات", "Allow call-state access")) {
                    ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.READ_PHONE_STATE), 42)
                }
            else -> addActionButton(content, SeeText.t(this@MainActivity, "تشغيل See", "Start See")) {
                ContextCompat.startForegroundService(this, Intent(this, UsageOverlayService::class.java))
                render()
            }
        }

        addActionButton(content, SeeText.t(this@MainActivity, "الإعدادات", "Settings")) {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        addActionButton(content, SeeText.t(this@MainActivity, "سجل الاستخدام والإحصائيات", "Usage history and statistics")) {
            startActivity(Intent(this, UsageHistoryActivity::class.java))
        }
        setContentView(root)
    }


    private fun addPermissionCard(parent: LinearLayout, symbol: String, label: String, description: String, granted: Boolean) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.argb(51, 255, 255, 255))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), 0x55FFFFFF)
            }
        }
        card.addView(TextView(this).apply {
            text = symbol
            textSize = 23f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(dp(42), dp(42)))
        card.addView(TextView(this).apply {
            text = label + "\n" + SeeText.t(this@MainActivity, if (granted) "مفعّلة" else "مطلوبة", if (granted) "Granted" else "Required") + "\n" + description
            textSize = 14f
            setTextColor(Color.WHITE)
            setPadding(dp(12), 0, dp(8), 0)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        parent.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
    }

    private fun addActionButton(parent: LinearLayout, label: String, action: () -> Unit) {
        parent.addView(Button(this).apply {
            text = label
            isAllCaps = false
            setTextColor(Color.WHITE)
            backgroundTintList = android.content.res.ColorStateList.valueOf(Color.rgb(111, 72, 196))
            setOnClickListener { action() }
        }, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(9)
        })
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
