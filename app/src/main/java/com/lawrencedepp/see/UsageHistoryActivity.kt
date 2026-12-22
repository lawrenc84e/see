package com.lawrencedepp.see

import android.app.DatePickerDialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class UsageHistoryActivity : ComponentActivity() {
    private lateinit var database: UsageDatabase
    private lateinit var content: LinearLayout
    private lateinit var dateButton: TextView
    private lateinit var search: EditText
    private var selectedDay = Calendar.getInstance()
    private var rows: List<DailyUsageRow> = emptyList()
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val displayDate = SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        database = UsageDatabase(this)
        buildScreen()
        loadDay()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(24), dp(18), dp(18))
            setBackgroundColor(ContextCompat.getColor(this@UsageHistoryActivity, R.color.see_background))
            layoutDirection = android.view.View.LAYOUT_DIRECTION_LOCALE
        }
        root.addView(TextView(this).apply {
            text = "سجل الاستخدام"
            textSize = 25f
            setTextColor(ContextCompat.getColor(this@UsageHistoryActivity, R.color.see_text))
        })
        dateButton = TextView(this).apply {
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(this@UsageHistoryActivity, R.color.see_text))
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setOnClickListener { chooseDate() }
        }
        root.addView(dateButton)
        search = EditText(this).apply {
            hint = "ابحث عن تطبيق"
            textSize = 15f
            singleLine = true
            setTextColor(ContextCompat.getColor(this@UsageHistoryActivity, R.color.see_text))
            setHintTextColor(ContextCompat.getColor(this@UsageHistoryActivity, R.color.see_secondary_text))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = renderRows()
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        root.addView(search)
        val scroll = ScrollView(this)
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun chooseDate() {
        DatePickerDialog(
            this,
            { _, year, month, day ->
                selectedDay = Calendar.getInstance().apply { set(year, month, day) }
                loadDay()
            },
            selectedDay.get(Calendar.YEAR),
            selectedDay.get(Calendar.MONTH),
            selectedDay.get(Calendar.DAY_OF_MONTH)
        ).apply {
            datePicker.maxDate = System.currentTimeMillis()
        }.show()
    }

    private fun loadDay() {
        val key = dateFormat.format(selectedDay.time)
        dateButton.text = displayDate.format(selectedDay.time)
        rows = database.readDay(key).sortedByDescending { it.durationMs }
        renderRows()
    }

    private fun renderRows() {
        content.removeAllViews()
        val query = search.text?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val visible = rows.filter { row ->
            if (query.isEmpty()) true else {
                val label = try {
                    packageManager.getApplicationLabel(packageManager.getApplicationInfo(row.packageName, 0)).toString()
                } catch (_: Exception) { row.packageName }
                label.lowercase(Locale.ROOT).contains(query) || row.packageName.lowercase(Locale.ROOT).contains(query)
            }
        }
        val total = rows.sumOf { it.durationMs }
        content.addView(TextView(this).apply {
            text = "إجمالي الاستخدام: ${formatDuration(total)}"
            textSize = 18f
            setTextColor(ContextCompat.getColor(this@UsageHistoryActivity, R.color.see_text))
            setPadding(0, dp(18), 0, dp(12))
        })
        if (visible.isEmpty()) {
            content.addView(TextView(this).apply {
                text = if (rows.isEmpty()) "لا توجد بيانات لهذا اليوم" else "لا توجد نتائج"
                textSize = 15f
                setTextColor(ContextCompat.getColor(this@UsageHistoryActivity, R.color.see_secondary_text))
                setPadding(0, dp(24), 0, dp(24))
            })
            return
        }
        visible.forEach { row ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(10), 0, dp(10))
            }
            val icon = try { packageManager.getApplicationIcon(row.packageName) } catch (_: Exception) { null }
            if (icon != null) item.addView(ImageView(this).apply {
                setImageDrawable(icon)
                layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
            })
            val label = try {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(row.packageName, 0)).toString()
            } catch (_: Exception) { row.packageName }
            item.addView(TextView(this).apply {
                text = label
                textSize = 15f
                setTextColor(ContextCompat.getColor(this@UsageHistoryActivity, R.color.see_text))
                setPadding(dp(12), 0, dp(12), 0)
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
            item.addView(TextView(this).apply {
                text = formatDuration(row.durationMs)
                textSize = 14f
                setTextColor(ContextCompat.getColor(this@UsageHistoryActivity, R.color.see_secondary_text))
            })
            content.addView(item)
            val divider = android.view.View(this).apply {
                setBackgroundColor(0x33FFFFFF)
            }
            content.addView(divider, LinearLayout.LayoutParams(-1, dp(1)))
        }
    }

    private fun formatDuration(ms: Long): String {
        val minutes = ms.coerceAtLeast(0L) / 60_000L
        return if (minutes < 60L) "${minutes}د" else "${minutes / 60}س ${minutes % 60}د"
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        database.closeDatabase()
        super.onDestroy()
    }
}
