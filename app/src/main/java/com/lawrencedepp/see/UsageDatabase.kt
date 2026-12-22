package com.lawrencedepp.see

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class DailyUsageRow(
    val packageName: String,
    val durationMs: Long,
    val lastUsedMs: Long,
    val firstUsedMs: Long = lastUsedMs
)

class UsageDatabase(context: Context) : SQLiteOpenHelper(context, "see_usage.db", null, 2) {
    private val appContext = context.applicationContext

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE daily_usage (
                day_key TEXT NOT NULL,
                package_name TEXT NOT NULL,
                duration_ms INTEGER NOT NULL DEFAULT 0,
                last_used_ms INTEGER NOT NULL DEFAULT 0,
                first_used_ms INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY(day_key, package_name)
            )""".trimIndent()
        )
        db.execSQL("CREATE INDEX daily_usage_day_idx ON daily_usage(day_key)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE daily_usage ADD COLUMN first_used_ms INTEGER NOT NULL DEFAULT 0")
            db.execSQL("UPDATE daily_usage SET first_used_ms = last_used_ms WHERE first_used_ms = 0")
        }
    }

    fun saveDay(
        dayKey: String,
        totals: Map<String, Long>,
        lastUsed: Map<String, Long>,
        firstUsed: Map<String, Long> = emptyMap()
    ) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            totals.forEach { (pkg, duration) ->
                val values = ContentValues().apply {
                    put("day_key", dayKey)
                    put("package_name", pkg)
                    put("duration_ms", duration.coerceAtLeast(0L))
                    put("last_used_ms", lastUsed[pkg] ?: 0L)
                    put("first_used_ms", firstUsed[pkg] ?: lastUsed[pkg] ?: 0L)
                }
                db.insertWithOnConflict("daily_usage", null, values, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun readDay(dayKey: String): List<DailyUsageRow> {
        val rows = mutableListOf<DailyUsageRow>()
        readableDatabase.query(
            "daily_usage",
            arrayOf("package_name", "duration_ms", "last_used_ms", "first_used_ms"),
            "day_key = ?",
            arrayOf(dayKey),
            null, null,
            "last_used_ms DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                rows += DailyUsageRow(
                    cursor.getString(0),
                    cursor.getLong(1),
                    cursor.getLong(2),
                    cursor.getLong(3)
                )
            }
        }
        return rows
    }

    fun readRange(startDay: String, endDay: String): List<DailyUsageRow> {
        val rows = mutableListOf<DailyUsageRow>()
        readableDatabase.rawQuery(
            """SELECT package_name, SUM(duration_ms), MAX(last_used_ms), MIN(first_used_ms)
               FROM daily_usage
               WHERE day_key BETWEEN ? AND ?
               GROUP BY package_name
               ORDER BY SUM(duration_ms) DESC""".trimIndent(),
            arrayOf(startDay, endDay)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                rows += DailyUsageRow(cursor.getString(0), cursor.getLong(1), cursor.getLong(2), cursor.getLong(3))
            }
        }
        return rows
    }

    fun deletePackage(packageName: String) {
        writableDatabase.delete("daily_usage", "package_name = ?", arrayOf(packageName))
        val prefs = appContext.getSharedPreferences("usage_data", Context.MODE_PRIVATE)
        val removed = prefs.getStringSet("removed_packages", emptySet())?.toMutableSet() ?: mutableSetOf()
        removed.add(packageName)
        prefs.edit().putStringSet("removed_packages", removed).commit()
    }

    fun deleteRange(startDay: String, endDay: String) {
        writableDatabase.delete("daily_usage", "day_key BETWEEN ? AND ?", arrayOf(startDay, endDay))
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        if (today >= startDay && today <= endDay) requestCurrentDayReset()
    }

    fun deleteBefore(dayKey: String) {
        writableDatabase.delete("daily_usage", "day_key < ?", arrayOf(dayKey))
    }

    fun deleteAll() {
        writableDatabase.delete("daily_usage", null, null)
        requestCurrentDayReset()
    }

    private fun requestCurrentDayReset() {
        val prefs = appContext.getSharedPreferences("usage_data", Context.MODE_PRIVATE)
        prefs.edit().putLong("clear_generation", prefs.getLong("clear_generation", 0L) + 1L).commit()
    }

    fun closeDatabase() = close()
}
