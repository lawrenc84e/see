package com.lawrencedepp.see

import android.app.AlertDialog
import android.graphics.Color
import android.app.DatePickerDialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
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
    private var previousTotal = 0L
    private var periodStartKey = ""
    private var periodEndKey = ""
    private var periodMode = 0
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private fun displayDate(date: Date): String = SimpleDateFormat("d MMM yyyy", if (SeeText.isArabic(this)) Locale("ar") else Locale.ENGLISH).format(date)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        database = UsageDatabase(this)
        buildScreen()
        loadPeriod()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(24), dp(18), dp(18))
            setBackgroundColor(if (isMinimalDesign()) Color.WHITE else ContextCompat.getColor(this@UsageHistoryActivity, R.color.see_background))
            layoutDirection = SeeText.layoutDirection(this@UsageHistoryActivity)
        }
        root.addView(TextView(this).apply {
            text = SeeText.t(this@UsageHistoryActivity, "إحصائيات الاستخدام", "Usage statistics")
            textSize = 25f
            setTextColor(statTextColor())
        })
        val modes = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        listOf(SeeText.t(this@UsageHistoryActivity, "يومي", "Day"), SeeText.t(this@UsageHistoryActivity, "أسبوعي", "Week"), SeeText.t(this@UsageHistoryActivity, "شهري", "Month")).forEachIndexed { index, label ->
            modes.addView(Button(this).apply {
                text = label
                setOnClickListener {
                    periodMode = index
                    loadPeriod()
                }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        root.addView(modes)
        dateButton = TextView(this).apply {
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(statTextColor())
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setOnClickListener { chooseDate() }
        }
        root.addView(dateButton)
        root.addView(Button(this).apply {
            text = SeeText.t(this@UsageHistoryActivity, "حذف سجل هذه الفترة", "Delete this period")
            setOnClickListener {
                AlertDialog.Builder(this@UsageHistoryActivity)
                    .setTitle(SeeText.t(this@UsageHistoryActivity, "حذف السجل؟", "Delete records?"))
                    .setMessage(SeeText.t(this@UsageHistoryActivity, "سيتم حذف بيانات الفترة المعروضة فقط.", "Only the displayed period will be deleted."))
                    .setNegativeButton(SeeText.t(this@UsageHistoryActivity, "إلغاء", "Cancel"), null)
                    .setPositiveButton(SeeText.t(this@UsageHistoryActivity, "حذف", "Delete")) { _, _ ->
                        database.deleteRange(periodStartKey, periodEndKey)
                        loadPeriod()
                    }.show()
            }
        })
        search = EditText(this).apply {
            hint = SeeText.t(this@UsageHistoryActivity, "ابحث عن تطبيق", "Search apps")
            textSize = 15f
            isSingleLine = true
            setTextColor(statTextColor())
            setHintTextColor(statSecondaryColor())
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
                loadPeriod()
            },
            selectedDay.get(Calendar.YEAR),
            selectedDay.get(Calendar.MONTH),
            selectedDay.get(Calendar.DAY_OF_MONTH)
        ).apply {
            datePicker.maxDate = System.currentTimeMillis()
        }.show()
    }

    private fun loadPeriod() {
        val start = selectedDay.clone() as Calendar
        val end = selectedDay.clone() as Calendar
        val previousStart = selectedDay.clone() as Calendar
        val previousEnd = selectedDay.clone() as Calendar
        when (periodMode) {
            1 -> {
                val offset = (start.get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY + 7) % 7
                start.add(Calendar.DAY_OF_MONTH, -offset)
                end.timeInMillis = start.timeInMillis
                end.add(Calendar.DAY_OF_MONTH, 6)
                previousStart.timeInMillis = start.timeInMillis
                previousStart.add(Calendar.DAY_OF_MONTH, -7)
                previousEnd.timeInMillis = end.timeInMillis
                previousEnd.add(Calendar.DAY_OF_MONTH, -7)
                dateButton.text = SeeText.t(this@UsageHistoryActivity, "الأسبوع: ${displayDate(start.time)} – ${displayDate(end.time)}", "Week: ${displayDate(start.time)} – ${displayDate(end.time)}")
            }
            2 -> {
                start.set(Calendar.DAY_OF_MONTH, 1)
                end.set(Calendar.DAY_OF_MONTH, end.getActualMaximum(Calendar.DAY_OF_MONTH))
                previousStart.timeInMillis = start.timeInMillis
                previousStart.add(Calendar.MONTH, -1)
                previousStart.set(Calendar.DAY_OF_MONTH, 1)
                previousEnd.timeInMillis = previousStart.timeInMillis
                previousEnd.set(Calendar.DAY_OF_MONTH, previousEnd.getActualMaximum(Calendar.DAY_OF_MONTH))
                dateButton.text = SeeText.t(this@UsageHistoryActivity, "الشهر: ${SimpleDateFormat("MMMM yyyy", if (SeeText.isArabic(this)) Locale("ar") else Locale.ENGLISH).format(start.time)}", "Month: ${SimpleDateFormat("MMMM yyyy", Locale.ENGLISH).format(start.time)}")
            }
            else -> {
                dateButton.text = displayDate(selectedDay.time)
                previousStart.add(Calendar.DAY_OF_MONTH, -1)
                previousEnd.timeInMillis = previousStart.timeInMillis
            }
        }
        periodStartKey = dateFormat.format(start.time)
        periodEndKey = dateFormat.format(end.time)
        rows = database.readRange(periodStartKey, periodEndKey)
        previousTotal = database.readRange(
            dateFormat.format(previousStart.time),
            dateFormat.format(previousEnd.time)
        ).sumOf { it.durationMs }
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
        val change = if (previousTotal > 0L) ((total - previousTotal).toDouble() / previousTotal * 100.0) else null
        content.addView(TextView(this).apply {
            text = SeeText.t(this@UsageHistoryActivity, "إجمالي الاستخدام: ${formatDuration(total)}", "Total usage: ${formatDuration(total)}")
            textSize = 18f
            setTextColor(statTextColor())
            setPadding(0, dp(18), 0, dp(4))
        })
        content.addView(TextView(this).apply {
            text = SeeText.t(this@UsageHistoryActivity, "عدد التطبيقات المستخدمة: ${rows.size}", "Apps used: ${rows.size}")
            textSize = 13f
            setTextColor(statSecondaryColor())
            setPadding(0, 0, 0, dp(8))
        })
        content.addView(TextView(this).apply {
            text = if (change == null) SeeText.t(this@UsageHistoryActivity, "لا تتوفر بيانات للفترة السابقة", "No data for the previous period") else {
                val direction = if (change > 0) SeeText.t(this@UsageHistoryActivity, "ارتفاع", "Increase") else if (change < 0) SeeText.t(this@UsageHistoryActivity, "انخفاض", "Decrease") else SeeText.t(this@UsageHistoryActivity, "دون تغيير", "No change")
                SeeText.t(this@UsageHistoryActivity, "$direction ${kotlin.math.abs(change).toInt()}٪ مقارنة بالفترة السابقة", "$direction ${kotlin.math.abs(change).toInt()}% compared with the previous period")
            }
            textSize = 13f
            setTextColor(statSecondaryColor())
            setPadding(0, 0, 0, dp(14))
        })
        if (visible.isEmpty()) {
            content.addView(TextView(this).apply {
                text = if (rows.isEmpty()) SeeText.t(this@UsageHistoryActivity, "لا توجد بيانات لهذه الفترة", "No data for this period") else SeeText.t(this@UsageHistoryActivity, "لا توجد نتائج", "No results")
                textSize = 15f
                setTextColor(statSecondaryColor())
                setPadding(0, dp(24), 0, dp(24))
            })
            return
        }
        val sortOrder = getSharedPreferences("see_settings", MODE_PRIVATE).getInt("sort_order", 2)
        val sortedRows = if (sortOrder == 1) visible.sortedByDescending { it.lastUsedMs }
            else visible.sortedByDescending { it.durationMs }
        sortedRows.forEach { row ->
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
                text = label + "\n" + SeeText.t(
                    this@UsageHistoryActivity,
                    "من ${formatDateTime(row.firstUsedMs)} إلى ${formatDateTime(row.lastUsedMs)}",
                    "From ${formatDateTime(row.firstUsedMs)} to ${formatDateTime(row.lastUsedMs)}"
                )
                textSize = 15f
                setTextColor(statTextColor())
                setPadding(dp(12), 0, dp(12), 0)
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
            item.addView(TextView(this).apply {
                text = formatDuration(row.durationMs)
                textSize = 14f
                setTextColor(statSecondaryColor())
            })
            content.addView(item)
            val dashboard = getSharedPreferences("see_settings", MODE_PRIVATE).getInt("stats_design", 1) == 2
            if (dashboard) {
                val share = if (total > 0L) (row.durationMs * 100L / total).toInt().coerceIn(0, 100) else 0
                content.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100
                    progress = share
                    progressTintList = android.content.res.ColorStateList.valueOf(
                        ContextCompat.getColor(this@UsageHistoryActivity, R.color.see_accent)
                    )
                }, LinearLayout.LayoutParams(-1, dp(5)).apply {
                    bottomMargin = dp(8)
                })
            }
            content.addView(android.view.View(this).apply {
                setBackgroundColor(if (isMinimalDesign()) 0x22000000 else 0x33FFFFFF)
            }, LinearLayout.LayoutParams(-1, dp(1)))
        }
    }


    private fun isMinimalDesign(): Boolean =
        getSharedPreferences("see_settings", MODE_PRIVATE).getInt("stats_design", 1) == 1

    private fun statTextColor(): Int =
        if (isMinimalDesign()) Color.rgb(35, 31, 48)
        else ContextCompat.getColor(this, R.color.see_text)

    private fun statSecondaryColor(): Int =
        if (isMinimalDesign()) Color.rgb(105, 99, 118)
        else ContextCompat.getColor(this, R.color.see_secondary_text)

    private fun formatDateTime(time: Long): String =
        SimpleDateFormat("d MMM HH:mm", if (SeeText.isArabic(this)) Locale("ar") else Locale.ENGLISH).format(Date(time))

    private fun formatDuration(ms: Long): String {
        val minutes = ms.coerceAtLeast(0L) / 60_000L
        return if (minutes < 60L) SeeText.t(this, "${minutes}د", "${minutes}m") else SeeText.t(this, "${minutes / 60}س ${minutes % 60}د", "${minutes / 60}h ${minutes % 60}m")
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        database.closeDatabase()
        super.onDestroy()
    }
}
