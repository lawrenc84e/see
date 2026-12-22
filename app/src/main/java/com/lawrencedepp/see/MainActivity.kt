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

    private fun allRequiredAccessGranted(): Boolean =
        hasNotificationPermission() && hasUsageAccess() &&
            (Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this)) && hasMediaAccess()

    private fun requestNextPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 && !hasNotificationPermission()) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 41)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        render()
    }

    private fun render() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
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
            text = "متابعة استخدام تطبيقاتك في الوقت الفعلي"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(0xFFD4C9F5.toInt())
            setPadding(0, dp(6), 0, dp(22))
        })

        val status = TextView(this).apply {
            text = buildString {
                append("إشعارات الخدمة: ").append(if (hasNotificationPermission()) "مفعّلة" else "مطلوبة")
                append("\nإحصاءات الاستخدام: ").append(if (hasUsageAccess()) "مفعّلة" else "مطلوبة")
                append("\nالظهور فوق التطبيقات: ").append(if (Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this@MainActivity)) "مفعّلة" else "مطلوبة")
                append("\nرصد تشغيل الوسائط بالخلفية: ").append(if (hasMediaAccess()) "مفعّل" else "مطلوب")
            }
            textSize = 14f
            setTextColor(Color.WHITE)
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = GradientDrawable().apply {
                setColor(Color.argb(51, 255, 255, 255))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), 0x55FFFFFF)
            }
        }
        content.addView(status, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(18) })

        when {
            !hasNotificationPermission() -> addActionButton(content, "السماح بإشعار الخدمة") { requestNextPermissionIfNeeded() }
            !hasUsageAccess() -> addActionButton(content, "منح صلاحية إحصاءات الاستخدام") {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
            Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this) ->
                addActionButton(content, "السماح بالظهور فوق التطبيقات") {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                }
            !hasMediaAccess() ->
                addActionButton(content, "السماح برصد تشغيل الموسيقى والوسائط بالخلفية") {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
            else -> addActionButton(content, "تشغيل See") {
                ContextCompat.startForegroundService(this, Intent(this, UsageOverlayService::class.java))
                render()
            }
        }

        addActionButton(content, "الإعدادات") {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        addActionButton(content, "سجل الاستخدام والإحصائيات") {
            startActivity(Intent(this, UsageHistoryActivity::class.java))
        }
        setContentView(root)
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
