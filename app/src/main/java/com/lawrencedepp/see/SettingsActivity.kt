package com.lawrencedepp.see

import android.app.AlertDialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class SettingsActivity : ComponentActivity() {
    private lateinit var database: UsageDatabase
    private lateinit var appList: LinearLayout
    private lateinit var appSearch: EditText
    private var installedApps = emptyList<Pair<String, String>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        database = UsageDatabase(this)
        buildScreen()
    }

    private fun buildScreen() {
        val prefs = getSharedPreferences("see_settings", MODE_PRIVATE)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(24), dp(18), dp(20))
            setBackgroundColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_background))
            layoutDirection = android.view.View.LAYOUT_DIRECTION_LOCALE
        }
        root.addView(TextView(this).apply {
            text = "إعدادات See"
            textSize = 25f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_text))
        })
        val scroll = ScrollView(this)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        addSection(body, "التشغيل")
        body.addView(Switch(this).apply {
            text = "التشغيل التلقائي بعد إعادة تشغيل الهاتف"
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_text))
            isChecked = prefs.getBoolean("auto_start", true)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean("auto_start", checked).apply()
            }
        })

        addSection(body, "تصميم الإحصائيات")
        val design = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        design.addView(RadioButton(this).apply { id = 1; text = "Minimal — هادئ وبسيط" })
        design.addView(RadioButton(this).apply { id = 2; text = "لوحة تحكم احترافية" })
        design.check(prefs.getInt("stats_design", 1))
        design.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putInt("stats_design", checked).apply()
        }
        body.addView(design)

        addSection(body, "ترتيب التطبيقات")
        val sorting = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        sorting.addView(RadioButton(this).apply { id = 1; text = "حسب آخر استخدام" })
        sorting.addView(RadioButton(this).apply { id = 2; text = "حسب الأكثر استخداماً" })
        sorting.check(prefs.getInt("sort_order", 2))
        sorting.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putInt("sort_order", checked).apply()
        }
        body.addView(sorting)

        addSection(body, "الاحتفاظ بالسجلات")
        val retention = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        retention.addView(RadioButton(this).apply { id = 0; text = "الاحتفاظ بلا حد زمني" })
        retention.addView(RadioButton(this).apply { id = 30; text = "آخر 30 يوماً" })
        retention.addView(RadioButton(this).apply { id = 90; text = "آخر 90 يوماً" })
        retention.addView(RadioButton(this).apply { id = 365; text = "آخر 365 يوماً" })
        retention.check(prefs.getInt("retention_days", 0))
        retention.setOnCheckedChangeListener { _, days ->
            prefs.edit().putInt("retention_days", days).apply()
            if (days > 0) {
                val cutoff = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -days) }
                database.deleteBefore(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cutoff.time))
            }
        }
        body.addView(retention)

        body.addView(android.widget.Button(this).apply {
            text = "حذف جميع سجلات الاستخدام"
            setOnClickListener {
                AlertDialog.Builder(this@SettingsActivity)
                    .setTitle("حذف جميع السجلات؟")
                    .setMessage("سيتم حذف بيانات الاستخدام فقط، ولن تتأثر إعدادات See.")
                    .setNegativeButton("إلغاء", null)
                    .setPositiveButton("حذف") { _, _ -> database.deleteAll() }
                    .show()
            }
        })

        addSection(body, "استثناء تطبيقات من التسجيل والشريط")
        appSearch = EditText(this).apply {
            hint = "ابحث عن تطبيق"
            isSingleLine = true
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_text))
            setHintTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_secondary_text))
        }
        body.addView(appSearch)
        appList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(appList)
        installedApps = packageManager.getInstalledApplications(0)
            .filter { it.packageName != packageName }
            .map { info ->
                val label = try { packageManager.getApplicationLabel(info).toString() } catch (_: Exception) { info.packageName }
                info.packageName to label
            }
            .sortedBy { it.second.lowercase(Locale.ROOT) }
        renderApps()
        appSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = renderApps()
            override fun afterTextChanged(s: Editable?) = Unit
        })
        setContentView(root)
    }

    private fun renderApps() {
        appList.removeAllViews()
        val query = appSearch.text?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val excluded = getSharedPreferences("see_settings", MODE_PRIVATE)
            .getStringSet("excluded_apps", emptySet())?.toMutableSet() ?: mutableSetOf()
        installedApps.filter { (pkg, label) ->
            query.isEmpty() || label.lowercase(Locale.ROOT).contains(query) || pkg.lowercase(Locale.ROOT).contains(query)
        }.forEach { (pkg, label) ->
            appList.addView(Switch(this).apply {
                text = label
                textSize = 14f
                setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_text))
                isChecked = pkg in excluded
                setOnCheckedChangeListener { _, checked ->
                    if (checked) excluded.add(pkg) else excluded.remove(pkg)
                    getSharedPreferences("see_settings", MODE_PRIVATE).edit()
                        .putStringSet("excluded_apps", excluded.toSet()).apply()
                }
            })
        }
    }

    private fun addSection(parent: LinearLayout, title: String) {
        parent.addView(TextView(this).apply {
            text = title
            textSize = 18f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_accent))
            setPadding(0, dp(22), 0, dp(8))
        })
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        database.closeDatabase()
        super.onDestroy()
    }
}
