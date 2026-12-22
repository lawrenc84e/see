package com.lawrencedepp.see

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class PackageRemovedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_PACKAGE_FULLY_REMOVED &&
            intent?.action != Intent.ACTION_PACKAGE_REMOVED) return
        if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
        val packageName = intent.data?.schemeSpecificPart ?: return
        if (packageName == context.packageName) return
        UsageDatabase(context).use { database ->
            database.deletePackage(packageName)
        }
    }
}
