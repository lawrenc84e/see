package com.lawrencedepp.see

import android.content.Context
import org.json.JSONObject

class OverlayProfileStore(context: Context) {
    private val appContext = context.applicationContext
    private val meta = appContext.getSharedPreferences("overlay_profiles", Context.MODE_PRIVATE)
    private val settings = appContext.getSharedPreferences("overlay_settings", Context.MODE_PRIVATE)

    fun names(): List<String> {
        initialize()
        return meta.getStringSet("names", emptySet())?.toList()?.sorted() ?: listOf("الافتراضي")
    }

    fun active(): String {
        initialize()
        return meta.getString("active", "الافتراضي") ?: "الافتراضي"
    }

    fun switchTo(name: String): Boolean {
        initialize()
        if (name !in names()) return false
        saveCurrent()
        meta.edit().putString("active", name).apply()
        load(name)
        return true
    }

    fun create(nameInput: String): Boolean {
        val name = clean(nameInput)
        initialize()
        if (name.isBlank() || name in names()) return false
        saveCurrent()
        val current = meta.getString("profile:${active()}", "{}") ?: "{}"
        meta.edit()
            .putString("profile:$name", current)
            .putStringSet("names", (names() + name).toSet())
            .putString("active", name)
            .apply()
        load(name)
        return true
    }

    fun rename(nameInput: String): Boolean {
        val newName = clean(nameInput)
        initialize()
        val oldName = active()
        if (newName.isBlank() || newName == oldName || newName in names()) return false
        saveCurrent()
        val snapshot = meta.getString("profile:$oldName", "{}") ?: "{}"
        val updated = names().filterNot { it == oldName }.toSet() + newName
        meta.edit()
            .remove("profile:$oldName")
            .putString("profile:$newName", snapshot)
            .putStringSet("names", updated)
            .putString("active", newName)
            .apply()
        return true
    }

    fun deleteActive(): Boolean {
        initialize()
        val all = names()
        if (all.size <= 1) return false
        val old = active()
        val next = all.first { it != old }
        meta.edit().remove("profile:$old").putStringSet("names", all.filterNot { it == old }.toSet())
            .putString("active", next).apply()
        load(next)
        return true
    }

    private fun initialize() {
        val names = meta.getStringSet("names", emptySet())?.toSet().orEmpty()
        if (names.isEmpty()) {
            meta.edit().putStringSet("names", setOf("الافتراضي")).putString("active", "الافتراضي")
                .putString("profile:الافتراضي", snapshotCurrent()).apply()
            return
        }
        val activeName = meta.getString("active", "الافتراضي") ?: "الافتراضي"
        if (meta.getString("profile:$activeName", null) == null) {
            meta.edit().putString("profile:$activeName", snapshotCurrent()).apply()
        }
    }

    private fun snapshotCurrent(): String {
        val json = JSONObject()
        settings.all.forEach { (key, value) ->
            when (value) {
                is String, is Boolean, is Int, is Long, is Float -> json.put(key, value)
            }
        }
        return json.toString()
    }

    private fun saveCurrent() {
        val activeName = meta.getString("active", "الافتراضي") ?: "الافتراضي"
        meta.edit().putString("profile:$activeName", snapshotCurrent()).apply()
    }

    private fun load(name: String) {
        val json = JSONObject(meta.getString("profile:$name", "{}") ?: "{}")
        val editor = settings.edit().clear()
        val keys = json.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = json.get(key)
            when {
                key.endsWith("_x") || key.endsWith("_y") -> editor.putFloat(key, (value as Number).toFloat())
                value is Boolean -> editor.putBoolean(key, value)
                value is Number -> editor.putInt(key, value.toInt())
                value is String -> editor.putString(key, value)
            }
        }
        editor.apply()
    }

    private fun clean(value: String): String = value.trim().replace(",", " ").take(32)
}
