package com.lawrencedepp.see

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            val prefs = context.getSharedPreferences("see_settings", Context.MODE_PRIVATE)
            if (prefs.getBoolean("auto_start", true)) {
                try { ContextCompat.startForegroundService(context, Intent(context, UsageOverlayService::class.java)) }
                catch (_: Exception) { }
            }
        }
    }
}