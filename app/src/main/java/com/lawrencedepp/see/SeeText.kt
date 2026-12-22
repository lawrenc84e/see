package com.lawrencedepp.see

import android.content.Context
import android.view.View

object SeeText {
    fun isArabic(context: Context): Boolean =
        context.getSharedPreferences("see_settings", Context.MODE_PRIVATE)
            .getString("language", "ar") != "en"

    fun t(context: Context, arabic: String, english: String): String =
        if (isArabic(context)) arabic else english

    fun layoutDirection(context: Context): Int =
        if (isArabic(context)) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
}
