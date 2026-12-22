package com.lawrencedepp.see

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 41)
        render()
    }
    override fun onResume() {
        super.onResume()
        if (hasUsageAccess() && Settings.canDrawOverlays(this)) {
            ContextCompat.startForegroundService(this, Intent(this, UsageOverlayService::class.java))
        }
        render()
    }
    private fun hasUsageAccess(): Boolean {
        val ops = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        return ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), packageName) == AppOpsManager.MODE_ALLOWED
    }
    private fun render() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 36, 28, 36)
            setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.see_background))
        }
        root.addView(TextView(this).apply {
            text = "See"
            textSize = 36f
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.see_text))
        })
        root.addView(TextView(this).apply {
            text = "صلاحية الوصول للاستخدام: " + if (hasUsageAccess()) "مفعّلة" else "مطلوبة" +
                "\nصلاحية الظهور فوق التطبيقات: " + if (Settings.canDrawOverlays(this@MainActivity)) "مفعّلة" else "مطلوبة"
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.see_secondary_text))
            setPadding(0, 20, 0, 24)
        })
        root.addView(Button(this).apply {
            text = "منح صلاحية إحصاءات الاستخدام"
            setOnClickListener { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
        })
        root.addView(Button(this).apply {
            text = "السماح بالظهور فوق التطبيقات"
            setOnClickListener { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
        })
        root.addView(Button(this).apply {
            text = "الإعدادات"
            setOnClickListener { startActivity(Intent(this@MainActivity, SettingsActivity::class.java)) }
        })
        root.addView(Button(this).apply {
            text = "سجل الاستخدام"
            setOnClickListener { startActivity(Intent(this@MainActivity, UsageHistoryActivity::class.java)) }
        })
        root.addView(Button(this).apply {
            text = "تشغيل See"
            setOnClickListener {
                if (hasUsageAccess() && Settings.canDrawOverlays(this@MainActivity)) {
                    ContextCompat.startForegroundService(this@MainActivity, Intent(this@MainActivity, UsageOverlayService::class.java))
                    finish()
                } else render()
            }
        })
        setContentView(root)
    }
}