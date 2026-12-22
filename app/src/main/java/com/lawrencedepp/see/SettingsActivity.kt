package com.lawrencedepp.see

import android.app.AlertDialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.graphics.Color
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.SeekBar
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
    private lateinit var profiles: OverlayProfileStore
    private lateinit var appList: LinearLayout
    private lateinit var appSearch: EditText
    private var installedApps = emptyList<Pair<String, String>>()
    private var previewFrame: FrameLayout? = null
    private var previewBar: LinearLayout? = null
    private var previewX = 0.5f
    private var previewY = 0.10f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        database = UsageDatabase(this)
        profiles = OverlayProfileStore(this)
        buildScreen()
    }

    private fun buildScreen() {
        val prefs = getSharedPreferences("see_settings", MODE_PRIVATE)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(24), dp(18), dp(20))
            setBackgroundColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_background))
            layoutDirection = SeeText.layoutDirection(this@SettingsActivity)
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

        addSection(body, SeeText.t(this, "لغة التطبيق", "App language"))
        val language = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        language.addView(RadioButton(this).apply { id = 1; text = "العربية"; setTextColor(Color.WHITE) })
        language.addView(RadioButton(this).apply { id = 2; text = "English"; setTextColor(Color.WHITE) })
        language.check(if (prefs.getString("language", "ar") == "en") 2 else 1)
        language.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putString("language", if (checked == 2) "en" else "ar").apply()
            recreate()
        }
        body.addView(language)

        addSection(body, SeeText.t(this, "التشغيل", "Startup"))
        body.addView(Switch(this).apply {
            text = "التشغيل التلقائي بعد إعادة تشغيل الهاتف"
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_text))
            isChecked = prefs.getBoolean("auto_start", true)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean("auto_start", checked).apply()
            }
        })

        addSection(body, "مظهر الشريط العائم")
        addSlider(body, "شفافية الأيقونات", "icon_alpha", 100, 100, "٪")
        addSlider(body, "شفافية نص المدد", "text_alpha", 100, 100, "٪")
        addSlider(body, "المسافة بين الأيقونات", "item_gap", 48, 16, "dp")
        addSlider(body, "ظل نص المدد", "text_shadow", 10, 2, "")
        val textColors = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        textColors.addView(RadioButton(this).apply { id = 0; text = "تلقائي (أبيض مع ظل)"; setTextColor(Color.WHITE) })
        textColors.addView(RadioButton(this).apply { id = 1; text = "أبيض"; setTextColor(Color.WHITE) })
        textColors.addView(RadioButton(this).apply { id = 2; text = "أسود"; setTextColor(Color.WHITE) })
        textColors.addView(RadioButton(this).apply { id = 3; text = "بنفسجي"; setTextColor(Color.WHITE) })
        textColors.check(prefs.getInt("text_color_choice", 0))
        textColors.setOnCheckedChangeListener { _, choice ->
            val color = when (choice) {
                2 -> Color.BLACK
                3 -> Color.rgb(174, 132, 255)
                else -> Color.WHITE
            }
            getSharedPreferences("overlay_settings", MODE_PRIVATE).edit()
                .putInt("text_color", color).putInt("text_color_choice", choice).apply()
        }
        body.addView(textColors)

        addSection(body, "موضع الشريط")
        val preview = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(38, 34, 57))
            layoutParams = LinearLayout.LayoutParams(-1, dp(280))
        }
        previewFrame = preview
        val guides = intArrayOf(10, 50, 90)
        guides.forEach { percent ->
            val vertical = View(this).apply { setBackgroundColor(0x55FFFFFF) }
            preview.addView(vertical, FrameLayout.LayoutParams(dp(1), -1).apply {
                gravity = Gravity.TOP or Gravity.START
                leftMargin = dp(280) * percent / 100
            })
            val horizontal = View(this).apply { setBackgroundColor(0x33FFFFFF) }
            preview.addView(horizontal, FrameLayout.LayoutParams(-1, dp(1)).apply {
                gravity = Gravity.TOP
                topMargin = dp(280) * percent / 100
            })
        }
        val sample = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(6), dp(8), dp(6))
            addView(TextView(this@SettingsActivity).apply { text = "◉\\n12د"; gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 12f })
            addView(TextView(this@SettingsActivity).apply { text = "◉\\n35د"; gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 12f; setPadding(dp(10), 0, dp(10), 0) })
            addView(TextView(this@SettingsActivity).apply { text = "◉\\n1س 20د"; gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 12f })
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.argb(68, 255, 255, 255))
                cornerRadius = dp(12).toFloat()
            }
        }
        previewBar = sample
        preview.addView(sample, FrameLayout.LayoutParams(-2, -2))
        preview.post { placePreviewBar() }
        var touchOffsetX = 0f
        var touchOffsetY = 0f
        sample.setOnTouchListener { view, event ->
            val location = IntArray(2)
            preview.getLocationOnScreen(location)
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    touchOffsetX = event.rawX - location[0] - view.x
                    touchOffsetY = event.rawY - location[1] - view.y
                    true
                }
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                    val maxX = (preview.width - view.width).coerceAtLeast(0)
                    val maxY = (preview.height - view.height).coerceAtLeast(0)
                    view.x = (event.rawX - location[0] - touchOffsetX).coerceIn(0f, maxX.toFloat())
                    view.y = (event.rawY - location[1] - touchOffsetY).coerceIn(0f, maxY.toFloat())
                    previewX = ((view.x + view.width / 2f) / preview.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    previewY = ((view.y + view.height / 2f) / preview.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    true
                }
                else -> false
            }
        }
        body.addView(preview)
        body.addView(android.widget.Button(this).apply {
            text = "معاينة الموضع المحفوظ"
            setOnClickListener {
                val landscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                previewX = prefs.getFloat(if (landscape) "landscape_x" else "portrait_x", 0.5f)
                previewY = prefs.getFloat(if (landscape) "landscape_y" else "portrait_y", 0.10f)
                placePreviewBar()
            }
        })
        body.addView(android.widget.Button(this).apply {
            text = "حفظ موضع الشريط"
            setOnClickListener {
                val landscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                prefs.edit()
                    .putFloat(if (landscape) "landscape_x" else "portrait_x", previewX)
                    .putFloat(if (landscape) "landscape_y" else "portrait_y", previewY)
                    .apply()
            }
        })
        body.addView(TextView(this).apply {
            text = "يمكن حفظ موضع مستقل للوضع العمودي وآخر للأفقي. اسحب الشريط داخل المعاينة ثم احفظه."
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_secondary_text))
        })

        addSection(body, "تتبّع تشغيل الوسائط في الخلفية")
        body.addView(TextView(this).apply {
            text = if (MediaAccess.isGranted(this@SettingsActivity)) "إذن رصد الوسائط مفعّل" else "إذن رصد الوسائط غير مفعّل"
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_text))
            textSize = 14f
        })
        body.addView(android.widget.Button(this).apply {
            text = "إدارة إذن رصد الوسائط"
            setOnClickListener { startActivity(android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        })

        addSection(body, "ملفات إعدادات الشريط")
        body.addView(TextView(this).apply {
            text = "الملف النشط: ${profiles.active()}"
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_text))
            textSize = 14f
        })
        body.addView(android.widget.Button(this).apply {
            text = "التبديل بين الملفات"
            setOnClickListener {
                val names = profiles.names()
                AlertDialog.Builder(this@SettingsActivity)
                    .setTitle("اختر ملف الإعدادات")
                    .setItems(names.toTypedArray()) { _, which ->
                        profiles.switchTo(names[which])
                        recreate()
                    }.show()
            }
        })
        body.addView(android.widget.Button(this).apply {
            text = "إنشاء ملف جديد"
            setOnClickListener { showProfileNameDialog("إنشاء ملف إعدادات") { name ->
                if (profiles.create(name)) recreate()
                else AlertDialog.Builder(this@SettingsActivity).setMessage("الاسم مستخدم أو غير صالح").setPositiveButton("حسناً", null).show()
            } }
        })
        body.addView(android.widget.Button(this).apply {
            text = "إعادة تسمية الملف النشط"
            setOnClickListener { showProfileNameDialog("إعادة تسمية الملف") { name ->
                if (profiles.rename(name)) recreate()
                else AlertDialog.Builder(this@SettingsActivity).setMessage("الاسم مستخدم أو غير صالح").setPositiveButton("حسناً", null).show()
            } }
        })
        body.addView(android.widget.Button(this).apply {
            text = "حذف الملف النشط"
            setOnClickListener {
                AlertDialog.Builder(this@SettingsActivity)
                    .setMessage("هل تريد حذف ملف الإعدادات النشط؟")
                    .setNegativeButton("إلغاء", null)
                    .setPositiveButton("حذف") { _, _ ->
                        if (profiles.deleteActive()) recreate()
                    }.show()
            }
        })

        addSection(body, "تصميم الإحصائيات")
        val design = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        design.addView(RadioButton(this).apply { id = 1; text = "Minimal — هادئ وبسيط"; setTextColor(Color.WHITE) })
        design.addView(RadioButton(this).apply { id = 2; text = "لوحة تحكم احترافية"; setTextColor(Color.WHITE) })
        design.check(prefs.getInt("stats_design", 1))
        design.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putInt("stats_design", checked).apply()
        }
        body.addView(design)

        addSection(body, "ترتيب التطبيقات")
        val sorting = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        sorting.addView(RadioButton(this).apply { id = 1; text = "حسب آخر استخدام"; setTextColor(Color.WHITE) })
        sorting.addView(RadioButton(this).apply { id = 2; text = "حسب الأكثر استخداماً"; setTextColor(Color.WHITE) })
        sorting.check(prefs.getInt("sort_order", 2))
        sorting.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putInt("sort_order", checked).apply()
        }
        body.addView(sorting)

        addSection(body, "الاحتفاظ بالسجلات")
        val retention = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        retention.addView(RadioButton(this).apply { id = 0; text = "الاحتفاظ بلا حد زمني"; setTextColor(Color.WHITE) })
        retention.addView(RadioButton(this).apply { id = 30; text = "آخر 30 يوماً"; setTextColor(Color.WHITE) })
        retention.addView(RadioButton(this).apply { id = 90; text = "آخر 90 يوماً"; setTextColor(Color.WHITE) })
        retention.addView(RadioButton(this).apply { id = 365; text = "آخر 365 يوماً"; setTextColor(Color.WHITE) })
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



    private fun showProfileNameDialog(title: String, onSave: (String) -> Unit) {
        val field = EditText(this).apply { hint = "اسم الملف" }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(field)
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("حفظ") { _, _ -> onSave(field.text?.toString().orEmpty()) }
            .show()
    }

    private fun addSlider(parent: LinearLayout, title: String, key: String, max: Int, default: Int, suffix: String) {
        val prefs = getSharedPreferences("overlay_settings", MODE_PRIVATE)
        val label = TextView(this).apply {
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_text))
            textSize = 14f
        }
        val seek = SeekBar(this).apply {
            this.max = max
            progress = prefs.getInt(key, default).coerceIn(0, max)
        }
        fun updateLabel(value: Int) { label.text = "$title: $value$suffix" }
        updateLabel(seek.progress)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                updateLabel(value)
                prefs.edit().putInt(key, value).apply()
            }
            override fun onStartTrackingTouch(bar: SeekBar?) = Unit
            override fun onStopTrackingTouch(bar: SeekBar?) = Unit
        })
        parent.addView(label)
        parent.addView(seek)
    }

    private fun placePreviewBar() {
        val frame = previewFrame ?: return
        val bar = previewBar ?: return
        if (frame.width <= 0 || frame.height <= 0) {
            frame.post { placePreviewBar() }
            return
        }
        bar.x = (previewX * frame.width - bar.width / 2f).coerceIn(0f, (frame.width - bar.width).coerceAtLeast(0).toFloat())
        bar.y = (previewY * frame.height - bar.height / 2f).coerceIn(0f, (frame.height - bar.height).coerceAtLeast(0).toFloat())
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
