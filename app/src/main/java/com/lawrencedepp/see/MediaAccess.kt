package com.lawrencedepp.see

import android.content.ComponentName
import android.content.Context
import android.provider.Settings

object MediaAccess {
    fun isGranted(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        val target = ComponentName(context, SeeMediaNotificationListener::class.java)
        return enabled.split(":").any { ComponentName.unflattenFromString(it) == target }
    }
}
