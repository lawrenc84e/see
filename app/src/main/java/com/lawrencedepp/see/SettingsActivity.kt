package com.lawrencedepp.see

import android.app.AlertDialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.content.ComponentName
import android.graphics.drawable.Icon
import android.os.Build
import android.app.StatusBarManager
import android.net.Uri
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
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class SettingsActivity : ComponentActivity() {
    private lateinit var database: UsageDatabase
    private lateinit var profiles: OverlayProfileStore
    private lateinit var appList: LinearLayout
    private lateinit var appSearch: EditText
    private lateinit var hiddenAppList: LinearLayout
    private lateinit var hiddenAppSearch: EditText
    private lateinit var fontList: LinearLayout
    private val fontPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importFont(uri)
    }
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
            text = SeeText.t(this@SettingsActivity, "إعدادات See", "See settings")
            textSize = 25f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_text))
        })
        val scroll = ScrollView(this)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        addSection(body, SeeText.t(this, "لغة التطبيق", "App language"))
        val language = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        val arabicLanguageId = View.generateViewId()
        val englishLanguageId = View.generateViewId()
        language.addView(RadioButton(this).apply { id = arabicLanguageId; text = "العربية"; setTextColor(Color.WHITE) })
        language.addView(RadioButton(this).apply { id = englishLanguageId; text = "English"; setTextColor(Color.WHITE) })
        language.check(if (prefs.getString("language", "ar") == "en") englishLanguageId else arabicLanguageId)
        language.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putString("language", if (checked == englishLanguageId) "en" else "ar").apply()
            recreate()
        }
        body.addView(language)

        addSection(body, SeeText.t(this, "التشغيل", "Startup"))
        body.addView(Switch(this).apply {
            text = SeeText.t(this@SettingsActivity, "التشغيل التلقائي بعد إعادة تشغيل الهاتف", "Start automatically after reboot")
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_text))
            isChecked = prefs.getBoolean("auto_start", true)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean("auto_start", checked).apply()
            }
        })

        addSection(body, SeeText.t(this, "مظهر الشريط العائم", "Overlay appearance"))
        addSlider(body, SeeText.t(this, "شفافية الأيقونات", "Icon opacity"), "icon_alpha", 100, 100, "٪")
        addSlider(body, SeeText.t(this, "شفافية نص المدد", "Duration text opacity"), "text_alpha", 100, 100, "٪")
        addSlider(body, SeeText.t(this, "المسافة بين الأيقونات", "Icon spacing"), "item_gap", 48, 16, "dp")
        addSlider(body, SeeText.t(this, "المسافة بين الأيقونة والنص", "Icon-to-text spacing"), "icon_text_gap", 24, 0, "dp")
        addSlider(body, SeeText.t(this, "ظل نص المدد", "Duration text shadow"), "text_shadow", 10, 2, "")
        body.addView(TextView(this).apply {
            text = SeeText.t(this@SettingsActivity, "يحافظ See على تمرير اللمس إلى التطبيقات خلف الشريط؛ وقد يحد Android من العتامة القصوى لهذا الغرض.", "See preserves touch pass-through to apps beneath the overlay; Android may limit maximum opacity to enforce this.")
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_secondary_text))
        })
        val overlayPrefs = getSharedPreferences("overlay_settings", MODE_PRIVATE)
        val textColors = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        val autoColorId = View.generateViewId()
        val whiteColorId = View.generateViewId()
        val blackColorId = View.generateViewId()
        val purpleColorId = View.generateViewId()
        textColors.addView(RadioButton(this).apply { id = autoColorId; text = SeeText.t(this@SettingsActivity, "تلقائي حسب خلفية الهاتف", "Automatic based on wallpaper"); setTextColor(Color.WHITE) })
        textColors.addView(RadioButton(this).apply { id = whiteColorId; text = SeeText.t(this@SettingsActivity, "أبيض", "White"); setTextColor(Color.WHITE) })
        textColors.addView(RadioButton(this).apply { id = blackColorId; text = SeeText.t(this@SettingsActivity, "أسود", "Black"); setTextColor(Color.WHITE) })
        textColors.addView(RadioButton(this).apply { id = purpleColorId; text = SeeText.t(this@SettingsActivity, "بنفسجي", "Purple"); setTextColor(Color.WHITE) })
        textColors.check(when (overlayPrefs.getInt("text_color_choice", 0)) {
            1 -> whiteColorId
            2 -> blackColorId
            3 -> purpleColorId
            else -> autoColorId
        })
        textColors.setOnCheckedChangeListener { _, choiceId ->
            val choice = when (choiceId) {
                whiteColorId -> 1
                blackColorId -> 2
                purpleColorId -> 3
                else -> 0
            }
            val color = when (choice) {
                2 -> Color.BLACK
                3 -> Color.rgb(174, 132, 255)
                else -> Color.WHITE
            }
            overlayPrefs.edit().putInt("text_color", color).putInt("text_color_choice", choice).apply()
        }
        body.addView(textColors)

        addSection(body, SeeText.t(this, "موضع الشريط", "Overlay position"))
        val preview = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(38, 34, 57))
            layoutParams = LinearLayout.LayoutParams(-1, dp(280))
        }
        previewFrame = preview
        preview.addView(object : View(this) {
            private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x55FFFFFF
                strokeWidth = dp(1).toFloat()
            }
            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                for (fraction in listOf(0.1f, 0.5f, 0.9f)) {
                    val x = width * fraction
                    val y = height * fraction
                    canvas.drawLine(x, 0f, x, height.toFloat(), guidePaint)
                    canvas.drawLine(0f, y, width.toFloat(), y, guidePaint)
                }
            }
        }, FrameLayout.LayoutParams(-1, -1))
        val sample = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(6), dp(8), dp(6))
            addView(TextView(this@SettingsActivity).apply { text = "◉\\n12د"; gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 12f })
            addView(TextView(this@SettingsActivity).apply { text = "◉\\n35د"; gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 12f; setPadding(dp(10), 0, dp(10), 0) })
            addView(TextView(this@SettingsActivity).apply { text = "◉\\n1س 20د"; gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 12f })
        }
        previewBar = sample
        applyPreviewFont()
        preview.addView(sample, FrameLayout.LayoutParams(-2, -2))
        val isLandscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        previewX = getSharedPreferences("overlay_settings", MODE_PRIVATE).getFloat(if (isLandscape) "landscape_x" else "portrait_x", 0.5f)
        previewY = getSharedPreferences("overlay_settings", MODE_PRIVATE).getFloat(if (isLandscape) "landscape_y" else "portrait_y", 0.10f)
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
            text = SeeText.t(this@SettingsActivity, "معاينة الموضع المحفوظ", "Preview saved position")
            setOnClickListener {
                val landscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                previewX = prefs.getFloat(if (landscape) "landscape_x" else "portrait_x", 0.5f)
                previewY = prefs.getFloat(if (landscape) "landscape_y" else "portrait_y", 0.10f)
                placePreviewBar()
            }
        })
        body.addView(android.widget.Button(this).apply {
            text = SeeText.t(this@SettingsActivity, "حفظ موضع الشريط", "Save overlay position")
            setOnClickListener {
                val landscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                prefs.edit()
                    .putFloat(if (landscape) "landscape_x" else "portrait_x", previewX)
                    .putFloat(if (landscape) "landscape_y" else "portrait_y", previewY)
                    .apply()
            }
        })
        body.addView(TextView(this).apply {
            text = SeeText.t(this@SettingsActivity, "يمكن حفظ موضع مستقل للوضع العمودي وآخر للأفقي. اسحب الشريط داخل المعاينة ثم احفظه.", "Separate positions can be saved for portrait and landscape. Drag the sample in the preview and save it.")
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_secondary_text))
        })

        addSection(body, SeeText.t(this, "اختصار لوحة الإعدادات السريعة", "Quick Settings shortcut"))
        body.addView(android.widget.Button(this).apply {
            text = SeeText.t(this@SettingsActivity, "إضافة See إلى لوحة الإعدادات السريعة", "Add See to Quick Settings")
            setOnClickListener {
                if (Build.VERSION.SDK_INT >= 33) {
                    getSystemService(StatusBarManager::class.java).requestAddTileService(
                        ComponentName(this@SettingsActivity, SeeOverlayTileService::class.java),
                        "See",
                        Icon.createWithResource(this@SettingsActivity, R.drawable.ic_see),
                        mainExecutor
                    ) { }
                } else {
                    AlertDialog.Builder(this@SettingsActivity)
                        .setMessage(SeeText.t(this@SettingsActivity, "أضف See يدوياً من زر تعديل لوحة الإعدادات السريعة.", "Add See manually from the Quick Settings edit button."))
                        .setPositiveButton(SeeText.t(this@SettingsActivity, "حسناً", "OK"), null).show()
                }
            }
        })

        addSection(body, SeeText.t(this, "مكتبة الخطوط", "Font library"))
        body.addView(android.widget.Button(this).apply {
            text = SeeText.t(this@SettingsActivity, "استيراد خط من الهاتف", "Import a font from this device")
            setOnClickListener { fontPicker.launch(arrayOf("font/ttf", "font/otf", "application/octet-stream")) }
        })
        fontList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(fontList)
        renderFonts()

        addSection(body, SeeText.t(this, "تتبّع تشغيل الوسائط في الخلفية", "Background media playback tracking"))
        body.addView(TextView(this).apply {
            text = if (MediaAccess.isGranted(this@SettingsActivity)) SeeText.t(this@SettingsActivity, "إذن رصد الوسائط مفعّل", "Media access is enabled") else SeeText.t(this@SettingsActivity, "إذن رصد الوسائط غير مفعّل", "Media access is not enabled")
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_text))
            textSize = 14f
        })
        body.addView(android.widget.Button(this).apply {
            text = SeeText.t(this@SettingsActivity, "إدارة إذن رصد الوسائط", "Manage media access")
            setOnClickListener { startActivity(android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        })
        body.addView(TextView(this).apply {
            text = SeeText.t(this@SettingsActivity, "يُستخدم هذا الإذن لمعرفة حالة تشغيل الوسائط فقط، ولا يحفظ See محتوى الإشعارات.", "This access is used only to detect media playback state. See does not store notification contents.")
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_secondary_text))
        })

        addSection(body, SeeText.t(this, "ملفات إعدادات الشريط", "Overlay profiles"))
        body.addView(TextView(this).apply {
            text = SeeText.t(this@SettingsActivity, "الملف النشط: ${profiles.active()}", "Active profile: ${profiles.active()}")
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_text))
            textSize = 14f
        })
        body.addView(android.widget.Button(this).apply {
            text = SeeText.t(this@SettingsActivity, "التبديل بين الملفات", "Switch profile")
            setOnClickListener {
                val names = profiles.names()
                AlertDialog.Builder(this@SettingsActivity)
                    .setTitle(SeeText.t(this@SettingsActivity, "اختر ملف الإعدادات", "Choose a profile"))
                    .setItems(names.toTypedArray()) { _, which ->
                        profiles.switchTo(names[which])
                        recreate()
                    }.show()
            }
        })
        body.addView(android.widget.Button(this).apply {
            text = SeeText.t(this@SettingsActivity, "إنشاء ملف جديد", "Create profile")
            setOnClickListener { showProfileNameDialog(SeeText.t(this@SettingsActivity, "إنشاء ملف إعدادات", "Create profile")) { name ->
                if (profiles.create(name)) recreate()
                else AlertDialog.Builder(this@SettingsActivity).setMessage(SeeText.t(this@SettingsActivity, "الاسم مستخدم أو غير صالح", "Name is already used or invalid")).setPositiveButton("حسناً", null).show()
            } }
        })
        body.addView(android.widget.Button(this).apply {
            text = SeeText.t(this@SettingsActivity, "إعادة تسمية الملف النشط", "Rename active profile")
            setOnClickListener { showProfileNameDialog(SeeText.t(this@SettingsActivity, "إعادة تسمية الملف", "Rename profile")) { name ->
                if (profiles.rename(name)) recreate()
                else AlertDialog.Builder(this@SettingsActivity).setMessage(SeeText.t(this@SettingsActivity, "الاسم مستخدم أو غير صالح", "Name is already used or invalid")).setPositiveButton("حسناً", null).show()
            } }
        })
        body.addView(android.widget.Button(this).apply {
            text = SeeText.t(this@SettingsActivity, "حذف الملف النشط", "Delete active profile")
            setOnClickListener {
                AlertDialog.Builder(this@SettingsActivity)
                    .setMessage(SeeText.t(this@SettingsActivity, "هل تريد حذف ملف الإعدادات النشط؟", "Delete the active profile?"))
                    .setNegativeButton(SeeText.t(this@SettingsActivity, "إلغاء", "Cancel"), null)
                    .setPositiveButton(SeeText.t(this@SettingsActivity, "حذف", "Delete")) { _, _ ->
                        if (profiles.deleteActive()) recreate()
                    }.show()
            }
        })

        addSection(body, SeeText.t(this, "تصميم الإحصائيات", "Statistics design"))
        val design = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        val minimalDesignId = View.generateViewId()
        val dashboardDesignId = View.generateViewId()
        design.addView(RadioButton(this).apply { id = minimalDesignId; text = SeeText.t(this@SettingsActivity, "Minimal — هادئ وبسيط", "Minimal — calm and simple"); setTextColor(Color.WHITE) })
        design.addView(RadioButton(this).apply { id = dashboardDesignId; text = SeeText.t(this@SettingsActivity, "لوحة تحكم احترافية", "Professional dashboard"); setTextColor(Color.WHITE) })
        design.check(if (prefs.getInt("stats_design", 1) == 1) minimalDesignId else dashboardDesignId)
        design.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putInt("stats_design", if (checked == minimalDesignId) 1 else 2).apply()
        }
        body.addView(design)

        addSection(body, SeeText.t(this, "ترتيب التطبيقات", "App sorting"))
        val sorting = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        val recentSortId = View.generateViewId()
        val mostUsedSortId = View.generateViewId()
        sorting.addView(RadioButton(this).apply { id = recentSortId; text = SeeText.t(this@SettingsActivity, "حسب آخر استخدام", "Most recently used"); setTextColor(Color.WHITE) })
        sorting.addView(RadioButton(this).apply { id = mostUsedSortId; text = SeeText.t(this@SettingsActivity, "حسب الأكثر استخداماً", "Most used"); setTextColor(Color.WHITE) })
        sorting.check(if (prefs.getInt("sort_order", 2) == 1) recentSortId else mostUsedSortId)
        sorting.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putInt("sort_order", if (checked == recentSortId) 1 else 2).apply()
        }
        body.addView(sorting)

        addSection(body, SeeText.t(this, "الاحتفاظ بالسجلات", "History retention"))
        val retention = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        val retentionIds = mapOf(0 to View.generateViewId(), 30 to View.generateViewId(), 90 to View.generateViewId(), 365 to View.generateViewId())
        retention.addView(RadioButton(this).apply { id = retentionIds.getValue(0); text = SeeText.t(this@SettingsActivity, "الاحتفاظ بلا حد زمني", "Keep indefinitely"); setTextColor(Color.WHITE) })
        retention.addView(RadioButton(this).apply { id = retentionIds.getValue(30); text = SeeText.t(this@SettingsActivity, "آخر 30 يوماً", "Last 30 days"); setTextColor(Color.WHITE) })
        retention.addView(RadioButton(this).apply { id = retentionIds.getValue(90); text = SeeText.t(this@SettingsActivity, "آخر 90 يوماً", "Last 90 days"); setTextColor(Color.WHITE) })
        retention.addView(RadioButton(this).apply { id = retentionIds.getValue(365); text = SeeText.t(this@SettingsActivity, "آخر 365 يوماً", "Last 365 days"); setTextColor(Color.WHITE) })
        retention.check(retentionIds[prefs.getInt("retention_days", 0)] ?: -1)
        retention.setOnCheckedChangeListener { _, checkedId ->
            val days = retentionIds.entries.firstOrNull { it.value == checkedId }?.key ?: return@setOnCheckedChangeListener
            prefs.edit().putInt("retention_days", days).apply()
            if (days > 0) {
                val cutoff = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -days) }
                database.deleteBefore(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cutoff.time))
            }
        }
        body.addView(retention)
        val customRetention = EditText(this).apply {
            hint = SeeText.t(this@SettingsActivity, "أو حدّد مدة الاحتفاظ بالأيام", "Or set retention in days")
            val currentRetention = prefs.getInt("retention_days", 0)
            if (currentRetention !in listOf(0, 30, 90, 365)) setText(currentRetention.toString())
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_text))
            setHintTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_secondary_text))
        }
        body.addView(customRetention)
        body.addView(android.widget.Button(this).apply {
            text = SeeText.t(this@SettingsActivity, "تطبيق مدة الاحتفاظ", "Apply retention period")
            setOnClickListener {
                val days = customRetention.text?.toString()?.toIntOrNull()
                if (days != null && days > 0) {
                    prefs.edit().putInt("retention_days", days).apply()
                    val cutoff = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -days) }
                    database.deleteBefore(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cutoff.time))
                    retention.clearCheck()
                }
            }
        })

        body.addView(android.widget.Button(this).apply {
            text = SeeText.t(this@SettingsActivity, "حذف جميع سجلات الاستخدام", "Delete all usage records")
            setOnClickListener {
                AlertDialog.Builder(this@SettingsActivity)
                    .setTitle(SeeText.t(this@SettingsActivity, "حذف جميع السجلات؟", "Delete all records?"))
                    .setMessage(SeeText.t(this@SettingsActivity, "سيتم حذف بيانات الاستخدام فقط، ولن تتأثر إعدادات See.", "Only usage data will be deleted. See settings will remain unchanged."))
                    .setNegativeButton(SeeText.t(this@SettingsActivity, "إلغاء", "Cancel"), null)
                    .setPositiveButton(SeeText.t(this@SettingsActivity, "حذف", "Delete")) { _, _ -> database.deleteAll() }
                    .show()
            }
        })

        addSection(body, SeeText.t(this, "استثناء تطبيقات من التسجيل والشريط", "Exclude apps from tracking and overlay"))
        appSearch = EditText(this).apply {
            hint = SeeText.t(this@SettingsActivity, "ابحث عن تطبيق", "Search apps")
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

        addSection(body, SeeText.t(this, "الإخفاء التلقائي", "Automatic hiding"))
        listOf(
            Triple("auto_hide_keyboard", "إخفاء الشريط عند ظهور لوحة المفاتيح", "Hide while the keyboard is visible"),
            Triple("auto_hide_calls", "إخفاء الشريط أثناء المكالمات", "Hide during phone calls"),
            Triple("auto_hide_camera", "إخفاء الشريط عند تشغيل الكاميرا", "Hide while the camera is active"),
            Triple("auto_hide_games", "إخفاء الشريط عند تشغيل الألعاب", "Hide while games are active"),
            Triple("auto_hide_navigation", "إخفاء الشريط عند استخدام تطبيقات الخرائط والملاحة", "Hide while maps and navigation apps are active")
        ).forEach { (key, arabic, english) ->
            body.addView(Switch(this).apply {
                text = SeeText.t(this@SettingsActivity, arabic, english)
                setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_text))
                isChecked = prefs.getBoolean(key, true)
                setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean(key, checked).apply() }
            })
        }

        addSection(body, SeeText.t(this, "إخفاء الشريط عند فتح تطبيقات محددة", "Hide overlay while selected apps are open"))
        body.addView(TextView(this).apply {
            text = SeeText.t(this@SettingsActivity, "يظل تسجيل الاستخدام مستمراً حتى عند إخفاء الشريط.", "Usage tracking continues while the overlay is hidden.")
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_secondary_text))
        })
        hiddenAppSearch = EditText(this).apply {
            hint = SeeText.t(this@SettingsActivity, "ابحث عن تطبيق", "Search apps")
            isSingleLine = true
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_text))
            setHintTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_secondary_text))
        }
        body.addView(hiddenAppSearch)
        hiddenAppList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(hiddenAppList)
        renderHiddenApps()
        hiddenAppSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = renderHiddenApps()
            override fun afterTextChanged(s: Editable?) = Unit
        })
        setContentView(root)
    }




    private fun importFont(uri: Uri) {
        try {
            val directory = File(filesDir, "fonts").apply { mkdirs() }
            val extension = when (contentResolver.getType(uri)) {
                "font/otf" -> "otf"
                else -> "ttf"
            }
            val target = File(directory, "custom_${System.currentTimeMillis()}.$extension")
            contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output) }
            } ?: return
            if (target.length() > 20L * 1024L * 1024L) {
                target.delete()
                throw IllegalArgumentException("Font file is too large")
            }
            try {
                Typeface.createFromFile(target)
            } catch (error: Exception) {
                target.delete()
                throw error
            }
            val prefs = getSharedPreferences("see_settings", MODE_PRIVATE)
            val fonts = prefs.getStringSet("custom_fonts", emptySet())?.toMutableSet() ?: mutableSetOf()
            fonts.add(target.name)
            prefs.edit().putStringSet("custom_fonts", fonts).apply()
            renderFonts()
        } catch (_: Exception) {
            AlertDialog.Builder(this)
                .setMessage(SeeText.t(this, "تعذّر استيراد الخط", "Could not import this font"))
                .setPositiveButton(SeeText.t(this, "حسناً", "OK"), null).show()
        }
    }

    private fun renderFonts() {
        if (!::fontList.isInitialized) return
        fontList.removeAllViews()
        val overlayPrefs = getSharedPreferences("overlay_settings", MODE_PRIVATE)
        val selected = overlayPrefs.getString("font_name", "sans-serif") ?: "sans-serif"
        val fonts = mutableListOf("sans-serif", "serif", "monospace")
        fonts += getSharedPreferences("see_settings", MODE_PRIVATE)
            .getStringSet("custom_fonts", emptySet())?.toList().orEmpty()
        fonts.forEach { name ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(TextView(this).apply {
                text = if (name.startsWith("custom_")) name else name
                typeface = fontTypeface(name)
                setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_text))
                textSize = 16f
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
            row.addView(android.widget.Button(this).apply {
                text = if (selected == name) SeeText.t(this@SettingsActivity, "محدد", "Selected")
                    else SeeText.t(this@SettingsActivity, "استخدام", "Use")
                setOnClickListener {
                    overlayPrefs.edit().putString("font_name", name).apply()
                    applyPreviewFont()
                    renderFonts()
                }
            })
            if (name.startsWith("custom_")) {
                row.addView(android.widget.Button(this).apply {
                    text = SeeText.t(this@SettingsActivity, "حذف", "Delete")
                    setOnClickListener {
                        File(File(filesDir, "fonts"), name).delete()
                        val prefs = getSharedPreferences("see_settings", MODE_PRIVATE)
                        val updated = prefs.getStringSet("custom_fonts", emptySet())?.toMutableSet() ?: mutableSetOf()
                        updated.remove(name)
                        prefs.edit().putStringSet("custom_fonts", updated).apply()
                        if (selected == name) overlayPrefs.edit().putString("font_name", "sans-serif").apply()
                        applyPreviewFont()
                        renderFonts()
                    }
                })
            }
            fontList.addView(row)
        }
    }

    private fun fontTypeface(name: String): Typeface {
        val file = File(File(filesDir, "fonts"), name)
        return try {
            if (name.startsWith("custom_") && file.exists()) Typeface.createFromFile(file)
            else Typeface.create(name, Typeface.NORMAL)
        } catch (_: Exception) {
            Typeface.DEFAULT
        }
    }

    private fun applyPreviewFont() {
        val name = getSharedPreferences("overlay_settings", MODE_PRIVATE).getString("font_name", "sans-serif") ?: "sans-serif"
        previewBar?.let { bar ->
            for (index in 0 until bar.childCount) {
                (bar.getChildAt(index) as? TextView)?.typeface = fontTypeface(name)
            }
        }
    }

    private fun showProfileNameDialog(title: String, onSave: (String) -> Unit) {
        val field = EditText(this).apply { hint = SeeText.t(this@SettingsActivity, "اسم الملف", "Profile name") }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(field)
            .setNegativeButton(SeeText.t(this@SettingsActivity, "إلغاء", "Cancel"), null)
            .setPositiveButton(SeeText.t(this@SettingsActivity, "حفظ", "Save")) { _, _ -> onSave(field.text?.toString().orEmpty()) }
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
        fun updateLabel(value: Int) { label.text = "${SeeText.t(this@SettingsActivity, title, title)}: $value$suffix" }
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


    private fun renderHiddenApps() {
        hiddenAppList.removeAllViews()
        val query = hiddenAppSearch.text?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val hidden = getSharedPreferences("see_settings", MODE_PRIVATE)
            .getStringSet("hidden_overlay_apps", emptySet())?.toMutableSet() ?: mutableSetOf()
        installedApps.filter { (pkg, label) ->
            query.isEmpty() || label.lowercase(Locale.ROOT).contains(query) || pkg.lowercase(Locale.ROOT).contains(query)
        }.forEach { (pkg, label) ->
            hiddenAppList.addView(Switch(this).apply {
                text = label
                textSize = 14f
                setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.see_text))
                isChecked = pkg in hidden
                setOnCheckedChangeListener { _, checked ->
                    if (checked) hidden.add(pkg) else hidden.remove(pkg)
                    getSharedPreferences("see_settings", MODE_PRIVATE).edit()
                        .putStringSet("hidden_overlay_apps", hidden.toSet()).apply()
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
