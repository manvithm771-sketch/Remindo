package com.pixel.callreminderprototype

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.BitmapFactory
import android.content.res.ColorStateList
import android.util.Base64
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

class MainActivity : Activity() {
    private lateinit var telecom: TelecomManager
    private lateinit var accountHandle: PhoneAccountHandle
    private lateinit var root: LinearLayout
    private var editorItem: ReminderItem? = null
    private var editorDate = Calendar.getInstance()
    private var editorTime = Calendar.getInstance()
    private var titleInput: EditText? = null
    private var descriptionInput: EditText? = null
    private var dateButton: Button? = null
    private var timeButton: Button? = null
    private var repeatSpinner: Spinner? = null
    private var editorLanguage = "kn"
    private var selectedTab = "reminder"

    private val ink = Color.rgb(25, 25, 29)
    private val muted = Color.rgb(126, 126, 134)
    private val teal = Color.rgb(52, 120, 246)
    private val canvas = Color.rgb(243, 242, 248)
    private val reminderCanvas = Color.rgb(221, 198, 163) // #DDC6A3
    private val reminderSurface = Color.rgb(243, 233, 217) // warm cream cards and fields
    private val line = Color.rgb(229, 228, 234)
    private val white = Color.WHITE

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        telecom = getSystemService(TelecomManager::class.java)
        accountHandle = PhoneAccountHandle(
            ComponentName(this, ReminderConnectionService::class.java),
            "call_reminder_managed_account"
        )
        window.statusBarColor = canvas
        window.navigationBarColor = Color.TRANSPARENT
        hideSystemNavigationBar()
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(canvas)
        }
        setContentView(root)
        showHome()

        // First-launch setup: register the local Telecom account and open
        // Android's Calling Accounts settings. The user must enable it there.
        val setupPrefs = getSharedPreferences("call_reminder_first_launch", MODE_PRIVATE)
        if (!setupPrefs.getBoolean("calling_account_setup_opened", false)) {
            setupPrefs.edit().putBoolean("calling_account_setup_opened", true).apply()
            root.post {
                registerAccount()
            }
        }
    }

    // Keep the app's own bottom tabs visible while hiding Android's
    // system navigation buttons. A swipe up from the bottom edge reveals
    // the system navigation bar temporarily (immersive-sticky behavior).
    private fun hideSystemNavigationBar() {
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemNavigationBar()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun text(value: String, size: Float = 15f, color: Int = ink, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            includeFontPadding = true
        }

    private fun rounded(color: Int, radius: Int = 18, stroke: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (stroke != 0) setStroke(dp(1), stroke)
        }

    private fun button(label: String, primary: Boolean = false, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            textSize = 14f
            isAllCaps = false
            setTextColor(if (primary) white else ink)
            background = rounded(if (primary) teal else white, 14, if (primary) teal else line)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            minHeight = dp(48)
            setOnClickListener { action() }
        }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(16), dp(18), dp(16))
        background = rounded(if (selectedTab == "reminder") reminderSurface else white, 18, line)
        elevation = dp(1).toFloat()
    }

    private fun addGap(parent: LinearLayout, height: Int = 12) {
        parent.addView(View(this), LinearLayout.LayoutParams(1, dp(height)))
    }

    private fun addLabel(parent: LinearLayout, value: String, top: Int = 12) {
        val label = text(value, 13f, muted, true)
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.topMargin = dp(top)
        lp.bottomMargin = dp(6)
        parent.addView(label, lp)
    }

    private fun page(
        title: String,
        subtitle: String? = null,
        showBottom: Boolean = true,
        showAddButton: Boolean = false,
        showBackButton: Boolean = false,
        onBack: (() -> Unit)? = null
    ): LinearLayout {
        val pageCanvas = if (selectedTab == "reminder") reminderCanvas else canvas
        root.removeAllViews()
        root.setBackgroundColor(pageCanvas)
        window.statusBarColor = pageCanvas
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(12))
            setBackgroundColor(pageCanvas)
        }
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        if (showBackButton) {
            val back = TextView(this).apply {
                text = "‹"
                textSize = 38f
                setTextColor(ink)
                gravity = Gravity.CENTER
                contentDescription = "Back"
                isClickable = true
                isFocusable = true
                setOnClickListener { onBack?.invoke() }
            }
            val backLp = LinearLayout.LayoutParams(dp(42), dp(46))
            backLp.rightMargin = dp(8)
            titleRow.addView(back, backLp)
        }
        if (selectedTab == "reminder" && showAddButton && !showBackButton) {
            val logo = exactRemindoWordmark()
            titleRow.addView(logo, LinearLayout.LayoutParams(0, dp(52), 1f))
        } else {
            val heading = text(title, 27f, ink, true)
            titleRow.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
        }
        if (showAddButton) {
            val add = TextView(this).apply {
                text = "+"
                textSize = 30f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.rgb(185, 91, 31)) // #B95B1F dark orange
                }
                isClickable = true
                isFocusable = true
                contentDescription = "Add reminder"
                setOnClickListener { openEditor(null) }
            }
            titleRow.addView(add, LinearLayout.LayoutParams(dp(50), dp(50)))
        }
        header.addView(titleRow)
        if (subtitle != null) {
            val sub = text(subtitle, 14f, muted)
            val subLp = LinearLayout.LayoutParams(-1, -2)
            subLp.topMargin = dp(5)
            header.addView(sub, subLp)
        }
        root.addView(header)
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            setBackgroundColor(pageCanvas)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(22))
            setBackgroundColor(pageCanvas)
        }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        if (showBottom) addBottomNavigation()
        return content
    }

    private fun exactRemindoWordmark(): View {
        return try {
            val encoded = resources.openRawResource(R.raw.remindo_wordmark_base64)
                .bufferedReader().use { it.readText().trim() }
            val bytes = Base64.decode(encoded, Base64.DEFAULT)
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: throw IllegalStateException("ReminDO logo image could not be decoded")
            ImageView(this).apply {
                setImageBitmap(bitmap)
                scaleType = ImageView.ScaleType.FIT_CENTER
                background = null
                setBackgroundColor(Color.TRANSPARENT)
                contentDescription = "ReminDO"
            }
        } catch (error: Exception) {
            // A missing or malformed logo must never prevent the app opening.
            text("ReminDO", 27f, ink, true)
        }
    }

    private fun exactAutomationIcon(): ImageView {
        val encoded = resources.openRawResource(R.raw.automation_nodes_icon_base64)
            .bufferedReader().use { it.readText().trim() }
        val bytes = Base64.decode(encoded, Base64.DEFAULT)
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        return ImageView(this).apply {
            setImageBitmap(bitmap)
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = null
            setBackgroundColor(Color.TRANSPARENT)
            contentDescription = "Automation"
        }
    }

    private fun addBottomNavigation() {
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(if (selectedTab == "reminder") reminderCanvas else canvas)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        fun item(label: String, selected: Boolean, icon: View, action: () -> Unit) {
            val column = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                setPadding(dp(8), dp(3), dp(8), dp(3))
                setOnClickListener { action() }
            }
            val iconLp = LinearLayout.LayoutParams(dp(30), dp(28))
            column.addView(icon, iconLp)
            val caption = text(label, 12f, if (selected) teal else muted, selected)
            caption.gravity = Gravity.CENTER
            val labelLp = LinearLayout.LayoutParams(-1, -2)
            labelLp.topMargin = dp(4)
            column.addView(caption, labelLp)
            nav.addView(column, LinearLayout.LayoutParams(0, -2, 1f))
        }
        fun systemIcon(resource: Int, tint: Int): ImageView =
            ImageView(this).apply {
                setImageResource(resource)
                imageTintList = ColorStateList.valueOf(tint)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = null
            }
        item("Reminder", selectedTab == "reminder",
            systemIcon(android.R.drawable.ic_lock_idle_alarm, if (selectedTab == "reminder") teal else muted)
        ) { showHome() }
        item("Automation", selectedTab == "automation", exactAutomationIcon()) { showAutomation() }
        item("Settings", selectedTab == "settings",
            systemIcon(android.R.drawable.ic_menu_manage, if (selectedTab == "settings") teal else muted)
        ) { showSettings() }
        root.addView(nav)
    }

    private fun showHome() {
        selectedTab = "reminder"
        val content = page("", null, showAddButton = true)
        addGap(content, 10)
        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        heading.addView(text("Your Reminders", 19f, ink, true), LinearLayout.LayoutParams(0, -2, 1f))
        heading.addView(text("See all", 14f, Color.rgb(112, 148, 183), true).apply {
            setOnClickListener { showReminders() }
        })
        content.addView(heading)
        addGap(content, 12)
        val upcoming = ReminderStore.all(this).filter { it.enabled }
            .sortedBy { it.timeMillis }.take(4)
        val listCard = card()
        if (upcoming.isEmpty()) {
            listCard.addView(text("No upcoming reminders", 15f, ink, true))
            addGap(listCard, 5)
            listCard.addView(text("Your scheduled reminders will appear here.", 13f, muted))
        } else {
            upcoming.forEachIndexed { index, item ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val symbol = text(if (index % 2 == 0) "◉" else "▣", 23f,
                    if (index % 2 == 0) Color.rgb(112, 148, 183) else Color.rgb(150, 116, 181), true)
                row.addView(symbol, LinearLayout.LayoutParams(dp(42), -2))
                val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                info.addView(text(item.title, 16f, ink, true))
                info.addView(text(
                    SimpleDateFormat("EEE · h:mm a", Locale.getDefault()).format(Date(item.timeMillis)),
                    13f, muted
                ))
                row.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(text("›", 25f, muted))
                listCard.addView(row)
                if (index != upcoming.lastIndex) {
                    addGap(listCard, 12)
                    val separator = View(this).apply { setBackgroundColor(line) }
                    listCard.addView(separator, LinearLayout.LayoutParams(-1, dp(1)))
                    addGap(listCard, 12)
                }
            }
        }
        content.addView(listCard)
        addGap(content, 18)

    }

    private fun showAutomation() {
        selectedTab = "automation"
        val content = page("Automation", "Set it once. Get a reminder call every day.")

        content.addView(text("CREATE DAILY AUTOMATION", 12f, muted, true))
        addGap(content, 10)

        val weatherCard = card()
        weatherCard.addView(text("☀  Weather report", 19f, ink, true))
        addGap(weatherCard, 5)
        weatherCard.addView(text("Get your selected city's weather by reminder call every day.", 13f, muted))
        addGap(weatherCard, 12)
        weatherCard.addView(button("＋  Set weather time", true) {
            createDailyAutomation(AutomationStore.TYPE_WEATHER)
        })
        content.addView(weatherCard)

        addGap(content, 12)
        val reminderCard = card()
        reminderCard.addView(text("☎  Daily reminder", 19f, ink, true))
        addGap(reminderCard, 5)
        reminderCard.addView(text("Repeat a task such as taking a tablet every day at your chosen time.", 13f, muted))
        addGap(reminderCard, 12)
        reminderCard.addView(button("＋  Create daily reminder", true) {
            createDailyAutomation(AutomationStore.TYPE_REMINDER)
        })
        content.addView(reminderCard)

        addGap(content, 22)
        content.addView(text("YOUR AUTOMATIONS", 12f, muted, true))
        addGap(content, 10)

        val items = AutomationStore.all(this).sortedWith(compareBy<AutomationItem> { it.hour }.thenBy { it.minute })
        if (items.isEmpty()) {
            val empty = card()
            empty.addView(text("No automations yet", 17f, ink, true))
            addGap(empty, 5)
            empty.addView(text("Create a weather schedule or a daily reminder above.", 13f, muted))
            content.addView(empty)
            return
        }

        items.forEach { item ->
            val c = card()
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val name = if (item.type == AutomationStore.TYPE_WEATHER) "Weather · ${item.city}" else item.title
            info.addView(text(name, 16f, ink, true))
            val time = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, item.hour)
                set(Calendar.MINUTE, item.minute)
            }
            info.addView(text("Every day · " + SimpleDateFormat("h:mm a", Locale.getDefault()).format(time.time), 13f, muted))
            info.addView(text(if (item.type == AutomationStore.TYPE_WEATHER) "Weather call" else "Reminder call", 12f, teal))
            row.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
            val toggle = Switch(this).apply {
                isChecked = item.enabled
                setOnCheckedChangeListener { _, checked ->
                    AutomationStore.setEnabled(this@MainActivity, item.id, checked)
                    showAutomation()
                }
            }
            row.addView(toggle)
            c.addView(row)
            addGap(c, 10)
            c.addView(button("Delete", false) {
                AutomationStore.delete(this@MainActivity, item.id)
                showAutomation()
            })
            content.addView(c)
            addGap(content, 10)
        }
    }

    private fun createDailyAutomation(type: String) {
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        val detail = EditText(this).apply {
            setSingleLine(true)
            hint = if (type == AutomationStore.TYPE_WEATHER) "City (e.g. Bengaluru)" else "Reminder (e.g. Take tablet)"
            textSize = 16f
        }
        form.addView(detail, LinearLayout.LayoutParams(-1, dp(52)))
        val language = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf("Kannada", "English"))
        }
        form.addView(language)
        AlertDialog.Builder(this)
            .setTitle(if (type == AutomationStore.TYPE_WEATHER) "Daily weather automation" else "Daily reminder")
            .setMessage("Choose the city or reminder, language and daily time.")
            .setView(form)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Choose time", null)
            .create().also { dialog ->
                dialog.setOnShowListener {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val value = detail.text.toString().trim()
                        if (value.isBlank()) {
                            detail.error = if (type == AutomationStore.TYPE_WEATHER) "Enter a city" else "Enter a reminder"
                            return@setOnClickListener
                        }
                        val lang = if (language.selectedItemPosition == 0) "kn" else "en"
                        TimePickerDialog(this, { _, hour, minute ->
                            val item = AutomationItem(
                                id = UUID.randomUUID().toString(),
                                type = type,
                                title = if (type == AutomationStore.TYPE_REMINDER) value else "Weather",
                                city = if (type == AutomationStore.TYPE_WEATHER) value else "",
                                hour = hour,
                                minute = minute,
                                language = lang,
                                enabled = true
                            )
                            try {
                                AutomationStore.save(this, item)
                                Toast.makeText(this, "Daily automation saved.", Toast.LENGTH_SHORT).show()
                                showAutomation()
                            } catch (error: Exception) {
                                Toast.makeText(this, error.message ?: "Could not save automation.", Toast.LENGTH_LONG).show()
                            }
                        }, 8, 0, false).show()
                        dialog.dismiss()
                    }
                }
                dialog.show()
            }
    }

    private fun showReminders() {
        selectedTab = "reminder"
        val content = page("Reminders", "Manage every reminder in one place.")
        content.addView(button("＋  Create reminder", true) { openEditor(null) })
        addGap(content, 14)
        val items = ReminderStore.all(this).sortedBy { it.timeMillis }
        if (items.isEmpty()) {
            val empty = card()
            empty.addView(text("No reminders yet", 18f, ink, true))
            addGap(empty, 6)
            empty.addView(text("Add a reminder and choose when your call should arrive.", 13f, muted))
            content.addView(empty)
            return
        }
        items.forEach { item ->
            val c = card()
            val top = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            info.addView(text(item.title, 16f, ink, true))
            info.addView(text(SimpleDateFormat("EEE, d MMM  •  h:mm a", Locale.getDefault()).format(Date(item.timeMillis)), 12f, muted))
            info.addView(text(" ${item.repeat}  •  ${if (item.language == "kn") "Kannada" else "English"}", 11f, teal))
            top.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
            val toggle = Switch(this).apply {
                isChecked = item.enabled
                setOnCheckedChangeListener { _, checked -> ReminderStore.setEnabled(this@MainActivity, item.id, checked); showReminders() }
            }
            top.addView(toggle)
            c.addView(top)
            addGap(c, 12)
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            actions.addView(button("Edit", false) { openEditor(item) }, LinearLayout.LayoutParams(0, -2, 1f))
            val del = button("Delete", false) {
                ReminderStore.delete(this@MainActivity, item.id)
                showReminders()
            }
            val delLp = LinearLayout.LayoutParams(0, -2, 1f)
            delLp.leftMargin = dp(8)
            actions.addView(del, delLp)
            c.addView(actions)
            content.addView(c)
            addGap(content, 10)
        }
    }

    private fun openEditor(item: ReminderItem?) {
        editorItem = item
        editorDate = Calendar.getInstance().apply { timeInMillis = item?.timeMillis ?: System.currentTimeMillis() }
        editorTime = Calendar.getInstance().apply { timeInMillis = item?.timeMillis ?: System.currentTimeMillis() }
        editorLanguage = item?.language ?: currentLanguage()
        val content = page(
            if (item == null) "New reminder" else "Edit reminder",
            showBottom = false,
            showBackButton = true,
            onBack = { showHome() }
        )
        val form = card()
        addLabel(form, "REMINDER TITLE", 0)
        titleInput = EditText(this).apply {
            setSingleLine(true)
            hint = "e.g. Electricity bill"
            textSize = 15f
            setText(item?.title ?: "")
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(if (selectedTab == "reminder") reminderSurface else canvas, 12, line)
        }
        form.addView(titleInput, LinearLayout.LayoutParams(-1, dp(52)))
        addLabel(form, "DESCRIPTION")
        descriptionInput = EditText(this).apply {
            hint = "Write what you want to hear during the call"
            textSize = 15f
            minLines = 2
            maxLines = 4
            gravity = Gravity.TOP or Gravity.START
            setText(item?.description ?: "")
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(if (selectedTab == "reminder") reminderSurface else canvas, 12, line)
        }
        form.addView(descriptionInput, LinearLayout.LayoutParams(-1, dp(104)))
        addLabel(form, "DATE")
        dateButton = button(dateLabel(), false) { pickDate() }
        form.addView(dateButton)
        addLabel(form, "TIME")
        timeButton = button(timeLabel(), false) { pickTime() }
        form.addView(timeButton)
        content.addView(form)
        addGap(content, 16)
        content.addView(button("Save reminder", true) { saveEditor() })
    }

    private fun dateLabel(): String = SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault()).format(editorDate.time)
    private fun timeLabel(): String = SimpleDateFormat("h:mm a", Locale.getDefault()).format(editorTime.time)

    private fun pickDate() {
        DatePickerDialog(this, { _, year, month, day ->
            editorDate.set(year, month, day)
            dateButton?.text = dateLabel()
        }, editorDate.get(Calendar.YEAR), editorDate.get(Calendar.MONTH), editorDate.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun pickTime() {
        TimePickerDialog(this, { _, hour, minute ->
            editorTime.set(Calendar.HOUR_OF_DAY, hour)
            editorTime.set(Calendar.MINUTE, minute)
            editorTime.set(Calendar.SECOND, 0)
            timeButton?.text = timeLabel()
        }, editorTime.get(Calendar.HOUR_OF_DAY), editorTime.get(Calendar.MINUTE), false).show()
    }

    private fun saveEditor() {
        val title = titleInput?.text?.toString()?.trim().orEmpty()
        if (title.isBlank()) {
            Toast.makeText(this, "Enter a reminder title.", Toast.LENGTH_SHORT).show()
            return
        }
        val time = Calendar.getInstance().apply {
            set(Calendar.YEAR, editorDate.get(Calendar.YEAR))
            set(Calendar.MONTH, editorDate.get(Calendar.MONTH))
            set(Calendar.DAY_OF_MONTH, editorDate.get(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, editorTime.get(Calendar.HOUR_OF_DAY))
            set(Calendar.MINUTE, editorTime.get(Calendar.MINUTE))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val description = descriptionInput?.text?.toString()?.trim().orEmpty()
        if (description.isBlank()) {
            Toast.makeText(this, "Enter a reminder description.", Toast.LENGTH_SHORT).show()
            return
        }
        val repeat = editorItem?.repeat ?: "None"
        val language = currentLanguage()
        val id = editorItem?.id ?: UUID.randomUUID().toString()
        ReminderStore.save(this, ReminderItem(id, title, time.timeInMillis, language, repeat, true, description))
        Toast.makeText(this, "Reminder saved.", Toast.LENGTH_SHORT).show()
        showReminders()
    }

    private fun currentLanguage(): String =
        getSharedPreferences("call_reminder_settings", MODE_PRIVATE).getString("language", "kn") ?: "kn"

    private fun setLanguage(language: String) {
        getSharedPreferences("call_reminder_settings", MODE_PRIVATE).edit().putString("language", language).apply()
        getSharedPreferences(WeatherAlarmReceiver.PREFS, MODE_PRIVATE).edit()
            .putString(WeatherAlarmReceiver.KEY_LANGUAGE, language).apply()
    }

    private fun showSettings() {
        selectedTab = "settings"
        val content = page("Settings", "Manage your Call Reminder preferences.")
        val options = listOf(
            "Weather-call settings" to "City and daily 8:00 AM spoken report",
            "Language" to "Kannada or English",
            "Voice" to "Choose an installed offline English voice",
            "Calling account setup" to "Enable reminder calls on this device",
            "Privacy & permissions" to "What this app can and cannot access",
            "About Call Reminder" to "App information and help"
        )
        options.forEachIndexed { index, pair ->
            val c = card()
            c.addView(text(pair.first, 16f, ink, true))
            c.addView(text(pair.second, 12f, muted))
            c.setOnClickListener {
                when (index) {
                    0 -> showWeatherSettings()
                    1 -> showLanguageSettings()
                    2 -> showVoiceSettings()
                    3 -> showCallingSetup()
                    4 -> showPrivacy()
                    else -> showAbout()
                }
            }
            content.addView(c)
            addGap(content, 10)
        }
    }

    private fun showWeatherSettings() {
        val content = page("Weather-call settings", "Your weather report is spoken only during the incoming call.")
        val prefs = getSharedPreferences(WeatherAlarmReceiver.PREFS, MODE_PRIVATE)
        val city = EditText(this).apply {
            hint = "Enter city (e.g. Bengaluru)"
            setSingleLine(true)
            setText(prefs.getString(WeatherAlarmReceiver.KEY_CITY, ""))
            textSize = 15f
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(white, 12, line)
        }
        val c = card()
        addLabel(c, "CITY", 0)
        c.addView(city, LinearLayout.LayoutParams(-1, dp(52)))
        addLabel(c, "DAILY CALL TIME")
        c.addView(text("8:00 AM every day", 16f, ink, true))
        addLabel(c, "LANGUAGE")
        val language = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf("ಕನ್ನಡ (Kannada)", "English"))
            setSelection(if (currentLanguage() == "kn") 0 else 1)
        }
        c.addView(language)
        addGap(c, 12)
        val enabledSwitch = Switch(this).apply {
            text = "Enable daily weather call"
            textSize = 14f
            isChecked = prefs.getBoolean(WeatherAlarmReceiver.KEY_ENABLED, false)
        }
        c.addView(enabledSwitch)
        content.addView(c)
        addGap(content, 14)
        content.addView(button("Save weather-call settings", true) {
            val name = city.text.toString().trim()
            if (enabledSwitch.isChecked && name.isBlank()) {
                Toast.makeText(this, "Enter a city first.", Toast.LENGTH_SHORT).show()
                return@button
            }
            val languageCode = if (language.selectedItemPosition == 0) "kn" else "en"
            setLanguage(languageCode)
            prefs.edit().putString(WeatherAlarmReceiver.KEY_CITY, name)
                .putString(WeatherAlarmReceiver.KEY_LANGUAGE, languageCode)
                .putBoolean(WeatherAlarmReceiver.KEY_ENABLED, enabledSwitch.isChecked).apply()
            if (enabledSwitch.isChecked) WeatherAlarmReceiver.scheduleNext(this)
            Toast.makeText(this, if (enabledSwitch.isChecked) "Daily weather call scheduled." else "Weather call disabled.", Toast.LENGTH_LONG).show()
            showSettings()
        })
        addGap(content, 8)
        content.addView(button("Test weather call now", false) {
            val name = city.text.toString().trim()
            if (name.isBlank()) {
                Toast.makeText(this, "Enter a city first.", Toast.LENGTH_SHORT).show()
            } else {
                val languageCode = if (language.selectedItemPosition == 0) "kn" else "en"
                prefs.edit().putString(WeatherAlarmReceiver.KEY_CITY, name).putString(WeatherAlarmReceiver.KEY_LANGUAGE, languageCode).apply()
                WeatherAlarmReceiver.fetchAndCall(this, name, languageCode)
                Toast.makeText(this, "Fetching weather. The call will arrive when ready.", Toast.LENGTH_LONG).show()
            }
        })
        addGap(content, 8)
        content.addView(text("Weather information is never displayed in the app. The app fetches it online and speaks it during the call.", 12f, muted))
    }

    private fun showLanguageSettings() {
        val content = page("Language settings", "Choose the language used for spoken reminders and weather calls.")
        val selected = currentLanguage()
        listOf("kn" to "ಕನ್ನಡ  •  Kannada", "en" to "English").forEach { (code, label) ->
            val c = card()
            c.orientation = LinearLayout.HORIZONTAL
            c.gravity = Gravity.CENTER_VERTICAL
            c.addView(text(label, 16f, ink, true), LinearLayout.LayoutParams(0, -2, 1f))
            c.addView(text(if (selected == code) "✓ Selected" else "Select", 13f, teal, true))
            c.setOnClickListener {
                setLanguage(code)
                showLanguageSettings()
            }
            content.addView(c)
            addGap(content, 10)
        }
    }

    private fun showVoiceSettings() {
        val content = page(
            "Voice settings",
            "Choose a voice, listen to a preview, then save the one you prefer."
        )
        val prefs = getSharedPreferences("call_reminder_settings", MODE_PRIVATE)
        val selectedLabel = text(
            prefs.getString("english_voice_label", null) ?: "Automatic device voice",
            14f, ink, true
        )
        val c = card()
        addLabel(c, "CURRENT ENGLISH VOICE", 0)
        c.addView(selectedLabel)
        addGap(c, 12)
        c.addView(button("Choose and preview voices", true) {
            lateinit var engine: TextToSpeech
            engine = TextToSpeech(this) { status ->
                runOnUiThread {
                    if (status != TextToSpeech.SUCCESS) {
                        Toast.makeText(this, "Could not open the phone's speech engine.", Toast.LENGTH_LONG).show()
                        engine.shutdown()
                        return@runOnUiThread
                    }

                    val voices = engine.voices
                        ?.filter { it.locale.language == "en" && !it.isNetworkConnectionRequired }
                        ?.sortedWith(compareBy<android.speech.tts.Voice> { it.locale.country }.thenBy { it.name })
                        .orEmpty()

                    if (voices.isEmpty()) {
                        Toast.makeText(this, "No offline English voices are installed. Install one in Android Text-to-speech settings.", Toast.LENGTH_LONG).show()
                        engine.shutdown()
                        return@runOnUiThread
                    }

                    val labels = voices.mapIndexed { index, voice ->
                        val country = voice.locale.getDisplayCountry(Locale.ENGLISH)
                            .ifBlank { voice.locale.toLanguageTag() }
                        val sameCountryBefore = voices.take(index).count {
                            it.locale.country == voice.locale.country
                        }
                        "English ($country) · Voice ${sameCountryBefore + 1}"
                    }.toTypedArray()

                    var selectedIndex = voices.indexOfFirst {
                        it.name == prefs.getString("english_voice_name", null)
                    }.let { if (it >= 0) it else 0 }

                    val dialog = AlertDialog.Builder(this)
                        .setTitle("Choose an English voice")
                        .setSingleChoiceItems(labels, selectedIndex) { _, which ->
                            selectedIndex = which
                        }
                        .setNeutralButton("Preview", null)
                        .setPositiveButton("Use selected voice", null)
                        .setNegativeButton("Cancel", null)
                        .create()

                    dialog.setOnShowListener {
                        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                            val voice = voices[selectedIndex]
                            val languageResult = engine.setLanguage(voice.locale)
                            if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
                                languageResult == TextToSpeech.LANG_NOT_SUPPORTED
                            ) {
                                Toast.makeText(this, "This voice is not available for playback.", Toast.LENGTH_SHORT).show()
                            } else {
                                engine.voice = voice
                                engine.setSpeechRate(0.92f)
                                engine.setPitch(1.0f)
                                engine.speak(
                                    "Hello boss. This is a preview of this English voice. Your reminders will be spoken using this voice.",
                                    TextToSpeech.QUEUE_FLUSH,
                                    null,
                                    "voice-picker-preview"
                                )
                            }
                        }
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                            val chosen = voices[selectedIndex]
                            val label = labels[selectedIndex]
                            prefs.edit()
                                .putString("english_voice_name", chosen.name)
                                .putString("english_voice_label", label)
                                .apply()
                            selectedLabel.text = label
                            engine.stop()
                            dialog.dismiss()
                        }
                    }

                    dialog.setOnDismissListener {
                        engine.stop()
                        engine.shutdown()
                    }
                    dialog.show()
                }
            }
        })
        addGap(c, 10)
        c.addView(text(
            "Tap a voice, press Preview to hear it, then press Use selected voice to save it. These are voices supplied by your phone. This does not clone the Adam MP3.",
            12f, muted
        ))
        content.addView(c)
    }

    private fun showCallingSetup() {
        val content = page("Enable Call Reminder", "Android controls the incoming-call interface. You must enable this account manually.")
        val steps = listOf(
            "1. Register the reminder account",
            "2. Open Android Calling Accounts",
            "3. Find “Call Reminder – Reminder Alerts”",
            "4. Turn the account on"
        )
        val c = card()
        steps.forEachIndexed { index, step ->
            c.addView(text(step, 15f, ink, true))
            c.addView(text(listOf("Register this app's local call provider.", "Your phone opens its system call-account settings.", "The account is listed by Android.", "Return to the app after enabling it.")[index], 12f, muted))
            if (index != steps.lastIndex) addGap(c, 14)
        }
        content.addView(c)
        addGap(content, 14)
        content.addView(button("Register account and open settings", true) { registerAccount() })
        addGap(content, 8)
        content.addView(button("Open Calling Accounts", false) { openCallingAccountsSettings() })
    }

    private fun showPrivacy() {
        val content = page("Privacy & permissions", "Call Reminder is designed to use only what its features need.")
        val c = card()
        listOf(
            "No access to Contacts",
            "No access to SMS",
            "No access to Camera",
            "No access to Microphone",
            "No access to Location / GPS",
            "Weather uses your manually entered city",
            "Reminder data is stored locally on this device"
        ).forEach {
            c.addView(text("✓  $it", 14f, ink))
            addGap(c, 12)
        }
        c.addView(text("The app uses internet access to retrieve weather information. It does not place real telephone calls; it requests a local reminder-call interface from Android.", 12f, muted))
        content.addView(c)
    }

    private fun showAbout() {
        val content = page("Settings & About", "Call Reminder by Pixel")
        val c = card()
        c.addView(text("Call Reminder", 21f, ink, true))
        c.addView(text("Version 0.1", 12f, muted))
        addGap(c, 12)
        c.addView(text("Call Reminder helps you stay organised with scheduled reminder calls and spoken alerts after you answer.", 14f, ink))
        content.addView(c)
        addGap(content, 12)
        content.addView(button("Privacy & permissions", false) { showPrivacy() })
        addGap(content, 8)
        content.addView(button("Calling account setup", false) { showCallingSetup() })
    }

    private fun registerAccount() {
        try {
            val account = PhoneAccount.builder(accountHandle, "Call Reminder - Reminder Alerts")
                .setCapabilities(PhoneAccount.CAPABILITY_CALL_PROVIDER)
                .build()
            telecom.registerPhoneAccount(account)
            Toast.makeText(this, "Account registered. Enable it in Calling Accounts.", Toast.LENGTH_LONG).show()
            openCallingAccountsSettings()
        } catch (error: Exception) {
            Toast.makeText(this, "Registration error: ${error.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun openCallingAccountsSettings() {
        try {
            startActivity(Intent(TelecomManager.ACTION_CHANGE_PHONE_ACCOUNTS))
        } catch (_: Exception) {
            Toast.makeText(this, "Open Phone settings and find Calling Accounts.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onResume() {
        super.onResume()
        if (::telecom.isInitialized) {
            ReminderStore.scheduleAll(this)
            AutomationStore.scheduleAll(this)
        }
    }
}