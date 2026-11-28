package com.pixel.callreminderprototype

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.content.res.ColorStateList
import android.util.Base64
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.provider.MediaStore
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.SoundEffectConstants
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.io.File
import java.io.FileOutputStream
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
    private var repeatSpinner: Spinner? = null
    private var selectedTab = "reminder"

    private val reqProfileCamera = 2101
    private val reqProfilePhotos = 2102
    @Volatile
    private var lastWheelTickMs = 0L

    private val ink = Color.rgb(25, 25, 29)
    private val muted = Color.rgb(126, 126, 134)
    private val teal = Color.rgb(52, 120, 246)
    private val canvas = Color.rgb(243, 242, 248)
    private val reminderCanvas = Color.rgb(250, 223, 182) // #FADFB6
    private val automationCanvas = Color.rgb(250, 223, 182) // #FADFB6
    private val settingsCanvas = Color.rgb(15, 15, 16) // #0F0F10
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
        val pageCanvas = when (selectedTab) {
            "reminder" -> reminderCanvas
            "automation" -> automationCanvas
            "settings" -> settingsCanvas
            else -> canvas
        }
        val headerInk = if (selectedTab == "settings") Color.WHITE else ink
        val headerMuted = if (selectedTab == "settings") Color.rgb(142, 142, 147) else muted
        root.removeAllViews()
        root.setBackgroundColor(pageCanvas)
        window.statusBarColor = pageCanvas
        if (!((selectedTab == "automation" || selectedTab == "settings") && title.isEmpty())) {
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
                    setTextColor(headerInk)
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
                val heading = text(title, 27f, headerInk, true)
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
                val sub = text(subtitle, 14f, headerMuted)
                val subLp = LinearLayout.LayoutParams(-1, -2)
                subLp.topMargin = dp(5)
                header.addView(sub, subLp)
            }
            root.addView(header)
        }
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
                adjustViewBounds = true
                scaleType = ImageView.ScaleType.FIT_START
                background = null
                setBackgroundColor(Color.TRANSPARENT)
                contentDescription = "ReminDO"
            }
        } catch (error: Exception) {
            // A missing or malformed logo must never prevent the app opening.
            text("ReminDO", 27f, ink, true)
        }
    }

    private fun exactAutomationIcon(tint: Int): ImageView {
        val encoded = resources.openRawResource(R.raw.automation_nodes_icon_base64)
            .bufferedReader().use { it.readText().trim() }
        val bytes = Base64.decode(encoded, Base64.DEFAULT)
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        return ImageView(this).apply {
            setImageBitmap(bitmap)
            imageTintList = ColorStateList.valueOf(tint)
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = null
            setBackgroundColor(Color.TRANSPARENT)
            contentDescription = "Automation"
        }
    }

    private fun addBottomNavigation() {
        val espresso = Color.rgb(54, 32, 19)
        val espressoBorder = Color.rgb(36, 20, 11)
        val creamActive = Color.rgb(227, 206, 174)
        val creamMuted = Color.rgb(223, 202, 175)

        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(
                when (selectedTab) {
                    "reminder" -> reminderCanvas
                    "automation" -> automationCanvas
                    "settings" -> settingsCanvas
                    else -> canvas
                }
            )
            setPadding(dp(20), dp(4), dp(20), dp(14))
        }

        val pillBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(espresso, 34, espressoBorder)
            elevation = dp(4).toFloat()
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }

        fun item(tabKey: String, label: String, selected: Boolean, icon: View, action: () -> Unit) {
            val column = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                setPadding(dp(8), dp(6), dp(8), dp(6))
                background = if (selected) rounded(creamActive, 30) else null
                setOnClickListener { clickedView ->
                    clickedView.playSoundEffect(SoundEffectConstants.CLICK)
                    playNavSound(tabKey)
                    action()
                }
            }
            val iconLp = LinearLayout.LayoutParams(dp(24), dp(22))
            column.addView(icon, iconLp)
            val caption = text(label, 11.5f, if (selected) espresso else creamMuted, selected)
            caption.gravity = Gravity.CENTER
            val labelLp = LinearLayout.LayoutParams(-1, -2)
            labelLp.topMargin = dp(2)
            column.addView(caption, labelLp)
            pillBar.addView(column, LinearLayout.LayoutParams(0, dp(54), 1f))
        }

        fun systemIcon(resource: Int, tint: Int): ImageView =
            ImageView(this).apply {
                setImageResource(resource)
                imageTintList = ColorStateList.valueOf(tint)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = null
            }

        item(
            "reminder",
            "Reminder",
            selectedTab == "reminder",
            systemIcon(
                android.R.drawable.ic_lock_idle_alarm,
                if (selectedTab == "reminder") espresso else creamMuted
            )
        ) { showHome() }

        item(
            "automation",
            "Automation",
            selectedTab == "automation",
            exactAutomationIcon(if (selectedTab == "automation") espresso else creamMuted)
        ) { showAutomation() }

        item(
            "settings",
            "Settings",
            selectedTab == "settings",
            systemIcon(
                android.R.drawable.ic_menu_manage,
                if (selectedTab == "settings") espresso else creamMuted
            )
        ) { showSettings() }

        outer.addView(pillBar, LinearLayout.LayoutParams(-1, -2))
        root.addView(outer)
    }

    private fun playNavSound(tabKey: String) {
        Thread {
            var track: AudioTrack? = null
            try {
                val sampleRate = 22050
                val durationMs = 65
                val numSamples = (sampleRate * durationMs) / 1000
                val buffer = ShortArray(numSamples)
                val (startFreq, endFreq) = when (tabKey) {
                    "automation" -> 660.0 to 460.0
                    "settings" -> 520.0 to 370.0
                    else -> 580.0 to 410.0
                }
                var phase = 0.0
                for (i in 0 until numSamples) {
                    val t = i.toDouble() / numSamples
                    val freq = startFreq + (endFreq - startFreq) * t
                    phase += 2.0 * Math.PI * freq / sampleRate
                    val env = if (t < 0.08) (t / 0.08) else Math.exp(-5.5 * (t - 0.08))
                    val sample = (Math.sin(phase) * 0.28 * env * Short.MAX_VALUE).toInt()
                    buffer[i] = sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(buffer.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(buffer, 0, buffer.size)
                track.play()
                Thread.sleep(90L)
            } catch (_: Exception) {
                // Ignore audio playback errors gracefully
            } finally {
                try {
                    track?.stop()
                    track?.release()
                } catch (_: Exception) {
                }
            }
        }.start()
    }

    private fun playWheelTickSound(isUpward: Boolean = false) {
        val nowMs = android.os.SystemClock.elapsedRealtime()
        if (nowMs - lastWheelTickMs < 22L) return
        lastWheelTickMs = nowMs

        Thread {
            var track: AudioTrack? = null
            try {
                val sampleRate = 22050
                val durationMs = 20
                val numSamples = (sampleRate * durationMs) / 1000
                val buffer = ShortArray(numSamples)
                val startFreq = if (isUpward) 1180.0 else 960.0
                val endFreq = 420.0
                var phase = 0.0
                for (i in 0 until numSamples) {
                    val t = i.toDouble() / numSamples
                    val freq = startFreq + (endFreq - startFreq) * t
                    phase += 2.0 * Math.PI * freq / sampleRate
                    val env = if (t < 0.1) (t / 0.1) else Math.exp(-8.0 * (t - 0.1))
                    val sample = (Math.sin(phase) * 0.25 * env * Short.MAX_VALUE).toInt()
                    buffer[i] = sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(buffer.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(buffer, 0, buffer.size)
                track.play()
                Thread.sleep(28L)
            } catch (_: Exception) {
                // Ignore audio playback errors gracefully
            } finally {
                try {
                    track?.stop()
                    track?.release()
                } catch (_: Exception) {
                }
            }
        }.start()
    }

    private fun addBrushReminderRow(
        container: LinearLayout,
        index: Int,
        item: ReminderItem,
        timeLabel: String,
        onClick: (() -> Unit)? = null
    ) {
        addBrushCardRow(container, index, item.title, timeLabel, item.enabled, onClick = onClick)
    }

    private fun addBrushCardRow(
        container: LinearLayout,
        index: Int,
        titleText: String,
        timeLabel: String,
        enabled: Boolean = true,
        showSerialNumber: Boolean = true,
        onClick: (() -> Unit)? = null
    ) {
        val brushDrawables = intArrayOf(
            R.drawable.brush_stroke_1,
            R.drawable.brush_stroke_2,
            R.drawable.brush_stroke_3,
            R.drawable.brush_stroke_4,
            R.drawable.brush_stroke_5,
            R.drawable.brush_stroke_6,
            R.drawable.brush_stroke_7,
            R.drawable.brush_stroke_8
        )
        val circleDrawables = intArrayOf(
            R.drawable.brush_circle_1,
            R.drawable.brush_circle_2,
            R.drawable.brush_circle_3,
            R.drawable.brush_circle_4,
            R.drawable.brush_circle_5,
            R.drawable.brush_circle_6,
            R.drawable.brush_circle_7,
            R.drawable.brush_circle_8
        )
        val circleBorder = Color.rgb(45, 42, 38)
        val brushInk = Color.rgb(35, 33, 30)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            alpha = if (enabled) 1f else 0.6f
            if (onClick != null) {
                isClickable = true
                isFocusable = true
                setOnClickListener { onClick() }
            }
        }

        if (showSerialNumber) {
            val badgeView: View = if (index < circleDrawables.size) {
                ImageView(this).apply {
                    setImageResource(circleDrawables[index])
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    contentDescription = (index + 1).toString()
                }
            } else {
                TextView(this).apply {
                    text = (index + 1).toString()
                    textSize = 13f
                    setTextColor(brushInk)
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.TRANSPARENT)
                        setStroke(dp(2), circleBorder)
                    }
                }
            }
            val badgeLp = LinearLayout.LayoutParams(dp(30), dp(30)).apply {
                rightMargin = dp(6)
            }
            row.addView(badgeView, badgeLp)
        }

        val brushBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(24), dp(14), dp(24), dp(14))
            minimumHeight = dp(68)
            setBackgroundResource(brushDrawables[index % brushDrawables.size])
        }

        val titleView = text(titleText, 19f, brushInk, false)
        brushBox.addView(titleView, LinearLayout.LayoutParams(0, -2, 1f))

        val timeView = text(timeLabel, 13.5f, Color.argb(215, 35, 33, 30)).apply {
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        brushBox.addView(timeView)

        row.addView(brushBox, LinearLayout.LayoutParams(0, -2, 1f))
        container.addView(row)
    }

    private fun showHome() {
        selectedTab = "reminder"
        val content = page("", null, showAddButton = true).apply {
            setPadding(dp(6), dp(14), dp(6), dp(22))
        }
        val ordered = ReminderStore.all(this).sortedBy { it.timeMillis }

        if (ordered.isEmpty()) {
            content.gravity = Gravity.CENTER
            val emptyState = text("No Reminders", 18f, ink, true).apply {
                gravity = Gravity.CENTER
                textAlignment = View.TEXT_ALIGNMENT_CENTER
            }
            content.addView(emptyState, LinearLayout.LayoutParams(-1, -1))
            return
        }

        addGap(content, 8)
        ordered.forEachIndexed { index, item ->
            val weekday = SimpleDateFormat("EEE", Locale.getDefault())
                .format(Date(item.timeMillis))
            val shortTime = SimpleDateFormat("h:mm a", Locale.getDefault())
                .format(Date(item.timeMillis))
            val timeLabel = if (item.enabled) "$weekday\n$shortTime" else "$weekday\n$shortTime\nPaused"
            addBrushReminderRow(content, index, item, timeLabel) {
                showReminderDetail(item, index)
            }
            addGap(content, 16)
        }
        addGap(content, 18)
    }

    private fun showReminderDetail(item: ReminderItem, index: Int) {
        selectedTab = "reminder"
        val current = ReminderStore.all(this).firstOrNull { it.id == item.id } ?: item
        val content = page(
            "Reminder details",
            showBottom = false,
            showBackButton = true,
            onBack = { showHome() }
        )

        val shortTime = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(current.timeMillis))
        addBrushReminderRow(content, index, current, shortTime)
        addGap(content, 16)

        val detailCard = card()
        addLabel(detailCard, "CALL MESSAGE", 0)
        detailCard.addView(text(current.description.ifBlank { "No description added." }, 15.5f, ink))

        val dateRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val dateCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        addLabel(dateCol, "DATE", 0)
        dateCol.addView(
            text(
                SimpleDateFormat("EEE, MMM d yyyy", Locale.getDefault()).format(Date(current.timeMillis)),
                15f,
                ink,
                true
            )
        )
        dateRow.addView(dateCol, LinearLayout.LayoutParams(0, -2, 1f))

        val timeCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        addLabel(timeCol, "TIME", 0)
        timeCol.addView(text(shortTime, 15f, ink, true))
        dateRow.addView(timeCol, LinearLayout.LayoutParams(0, -2, 1f))

        detailCard.addView(dateRow)

        content.addView(detailCard)
        addGap(content, 16)

        val editOrangeBtn = Button(this).apply {
            text = "Edit Reminder"
            textSize = 14f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = rounded(Color.rgb(249, 115, 22), 14)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            minimumHeight = dp(48)
            setOnClickListener { openEditor(current) }
        }
        content.addView(editOrangeBtn, LinearLayout.LayoutParams(-1, -2))
        addGap(content, 10)
        content.addView(button("Delete reminder", false) {
            ReminderStore.delete(this@MainActivity, current.id)
            Toast.makeText(this@MainActivity, "Reminder deleted.", Toast.LENGTH_SHORT).show()
            showHome()
        })
    }

    private fun autoStyleCard(bgColor: Int, borderColor: Int, radiusDp: Int = 24): GradientDrawable =
        GradientDrawable().apply {
            setColor(bgColor)
            cornerRadius = dp(radiusDp).toFloat()
            setStroke(dp(2), borderColor)
        }

    private fun showAutomation() {
        selectedTab = "automation"
        val content = page("", null)

        val autoCardBg = Color.rgb(254, 235, 204) // #FEEBCC
        val autoBorder = Color.rgb(71, 23, 0)     // #471700
        val autoEspresso = Color.rgb(62, 28, 6)   // #3E1C06
        val autoPeach = Color.rgb(248, 203, 171)  // #F8CBAB
        val autoBurgundy = Color.rgb(129, 18, 2)  // #811202
        val autoTanDot = Color.rgb(211, 179, 134) // #D3B386

        val prefs = getSharedPreferences("call_reminder_settings", MODE_PRIVATE)
        val savedName = prefs.getString("profile_name", null)?.trim()?.takeIf { it.isNotEmpty() } ?: "Manvith"

        fun currentGreeting(): String {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            return when {
                hour in 5..11 -> "Good morning"
                hour in 12..15 -> "Good afternoon"
                hour in 16..21 -> "Good evening"
                else -> "Good night"
            }
        }

        val greeting = TextView(this).apply {
            text = "${currentGreeting()},\n$savedName"
            textSize = 36f
            setTextColor(Color.rgb(59, 26, 8))
            typeface = Typeface.create("serif", Typeface.BOLD)
            setShadowLayer(2f, 0f, 1.5f, Color.argb(120, 255, 245, 228))
            setLineSpacing(0f, 1.04f)
            setPadding(dp(4), dp(4), dp(4), dp(12))
        }
        content.addView(greeting)

        // 1. Dot-Matrix Digital Clock Card
        val clockCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = autoStyleCard(autoCardBg, autoBorder, 24)
            elevation = dp(4).toFloat()
            setPadding(dp(16), dp(18), dp(16), dp(18))
        }
        val clockView = object : View(this) {
            private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(15, 15, 15) }
            private val colonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(243, 38, 19) }
            private val glyphs = mapOf(
                '0' to arrayOf("01110", "10001", "10011", "10101", "11001", "10001", "01110"),
                '1' to arrayOf("00100", "01100", "00100", "00100", "00100", "00100", "01110"),
                '2' to arrayOf("01110", "10001", "00001", "00110", "01000", "10000", "11111"),
                '3' to arrayOf("01110", "10001", "00001", "00110", "00001", "10001", "01110"),
                '4' to arrayOf("00010", "00110", "01010", "10010", "11111", "00010", "00010"),
                '5' to arrayOf("11111", "10000", "11110", "00001", "00001", "10001", "01110"),
                '6' to arrayOf("00110", "01000", "10000", "11110", "10001", "10001", "01110"),
                '7' to arrayOf("11111", "00001", "00010", "00100", "01000", "01000", "01000"),
                '8' to arrayOf("01110", "10001", "10001", "01110", "10001", "10001", "01110"),
                '9' to arrayOf("01110", "10001", "10001", "01111", "00001", "00010", "01100")
            )
            private val tick = object : Runnable {
                override fun run() {
                    if (isAttachedToWindow) {
                        val nextGreeting = "${currentGreeting()},\n$savedName"
                        if (greeting.text.toString() != nextGreeting) {
                            greeting.text = nextGreeting
                        }
                        invalidate()
                        postDelayed(this, 1000L)
                    }
                }
            }
            override fun onAttachedToWindow() {
                super.onAttachedToWindow()
                post(tick)
            }
            override fun onDetachedFromWindow() {
                removeCallbacks(tick)
                super.onDetachedFromWindow()
            }
            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                val now = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
                val w = width.toFloat()
                val h = height.toFloat()
                if (w <= 0f || h <= 0f) return
                val totalUnits = 6 * 5f + 2 * 2f + 7 * 1.1f
                val unit = (w * 0.94f) / totalUnits
                val dotR = unit * 0.38f
                val startX = (w - totalUnits * unit) / 2f
                val startY = (h - 7f * unit) / 2f
                var cx = startX
                for (ch in now) {
                    if (ch == ':') {
                        canvas.drawCircle(cx + unit, startY + 2.3f * unit, dotR, colonPaint)
                        canvas.drawCircle(cx + unit, startY + 4.7f * unit, dotR, colonPaint)
                        cx += 2f * unit + 1.1f * unit
                    } else {
                        val grid = glyphs[ch] ?: glyphs.getValue('0')
                        for (r in 0 until 7) {
                            for (c in 0 until 5) {
                                if (grid[r][c] == '1') {
                                    canvas.drawCircle(
                                        cx + c * unit + unit / 2f,
                                        startY + r * unit + unit / 2f,
                                        dotR,
                                        dotPaint
                                    )
                                }
                            }
                        }
                        cx += 5f * unit + 1.1f * unit
                    }
                }
            }
        }
        clockCard.addView(clockView, LinearLayout.LayoutParams(-1, dp(74)))
        content.addView(clockCard)
        addGap(content, 14)

        // 2. Weather Card
        val savedCity = getSharedPreferences(WeatherAlarmReceiver.PREFS, MODE_PRIVATE)
            .getString(WeatherAlarmReceiver.KEY_CITY, "")?.trim().orEmpty()
            .ifBlank { "Bengaluru" }
        val weatherCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = autoStyleCard(autoCardBg, autoBorder, 24)
            elevation = dp(4).toFloat()
            setPadding(dp(16), dp(16), dp(16), dp(16))
            isClickable = true
            isFocusable = true
            setOnClickListener { showWeatherReportPage() }
        }

        val weatherHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }
        val weatherTitleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        weatherTitleCol.addView(text("Call Weather Report", 15f, autoEspresso, true))
        weatherTitleCol.addView(text("Every Day", 12.5f, Color.rgb(91, 73, 56)))
        weatherHeader.addView(weatherTitleCol, LinearLayout.LayoutParams(0, -2, 1f))

        val locText = text("📍 $savedCity", 13f, Color.rgb(31, 26, 23)).apply {
            gravity = Gravity.END
        }
        weatherHeader.addView(locText)
        weatherCard.addView(weatherHeader)
        addGap(weatherCard, 10)

        val weatherRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val sunIcon = ImageView(this).apply {
            setImageResource(R.drawable.auto_weather_sun_cloud)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Weather"
        }
        weatherRow.addView(sunIcon, LinearLayout.LayoutParams(dp(62), dp(58)))
        val wInfo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        val tempText = text("28°C", 26f, Color.rgb(17, 17, 17), true)
        val condText = text("Partly Cloudy", 13f, Color.rgb(31, 26, 23))
        wInfo.addView(tempText)
        wInfo.addView(condText)
        weatherRow.addView(wInfo, LinearLayout.LayoutParams(0, -2, 1f))
        weatherCard.addView(weatherRow)
        content.addView(weatherCard)
        addGap(content, 14)

        Thread {
            try {
                val snap = WeatherAlarmReceiver.fetchDetailedWeather(savedCity)
                runOnUiThread {
                    if (weatherCard.isAttachedToWindow) {
                        locText.text = "📍 ${snap.city}"
                        tempText.text = "${snap.temperatureC}°C"
                        condText.text = snap.condition
                    }
                }
            } catch (_: Exception) {
            }
        }.start()

        // 3. Bottom Two Side-by-Side Cards: Tablets Reminder & Auto Reminders
        val dualRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        fun buildActionCard(
            headerLabel: String,
            heroRes: Int,
            captionText: String,
            presetKind: String
        ): LinearLayout {
            val c = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                background = autoStyleCard(autoCardBg, autoBorder, 24)
                elevation = dp(4).toFloat()
                setPadding(dp(12), dp(16), dp(12), dp(16))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    showAutomationSetup(presetKind)
                }
            }
            val labelView = text(headerLabel, 14f, Color.rgb(24, 20, 17), true).apply {
                gravity = Gravity.CENTER
            }
            c.addView(labelView)
            addGap(c, 12)

            c.addView(ImageView(this).apply {
                setImageResource(heroRes)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(dp(90), dp(84)))
            addGap(c, 10)

            c.addView(text(captionText, 12f, Color.rgb(24, 20, 17)).apply {
                gravity = Gravity.CENTER
                textAlignment = View.TEXT_ALIGNMENT_CENTER
            })
            return c
        }

        val leftCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val medCard = buildActionCard(
            "Tablets Reminder",
            R.drawable.auto_tablets_only,
            "Set once your Tablet Reminder,\nIts auto Remind you every day",
            "tablets"
        )
        leftCol.addView(medCard, LinearLayout.LayoutParams(-1, 0, 1f))
        addGap(leftCol, 10)
        val remindoTag = TextView(this).apply {
            text = "ReminDO"
            textSize = 26f
            setTextColor(Color.rgb(59, 26, 8))
            typeface = Typeface.create("serif", Typeface.BOLD)
            setShadowLayer(2f, 0f, 1.5f, Color.argb(120, 255, 245, 228))
            gravity = Gravity.CENTER
        }
        leftCol.addView(remindoTag, LinearLayout.LayoutParams(-1, dp(68)))
        val medLp = LinearLayout.LayoutParams(0, -1, 1f).apply { rightMargin = dp(6) }
        dualRow.addView(leftCol, medLp)

        val rightCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val softClockBox = object : View(this) {
            private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(56, 56, 54)
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(56, 56, 54)
                style = Paint.Style.FILL
            }
            private val tick = object : Runnable {
                override fun run() {
                    if (isAttachedToWindow) {
                        invalidate()
                        postDelayed(this, 1000L)
                    }
                }
            }

            override fun onAttachedToWindow() {
                super.onAttachedToWindow()
                post(tick)
            }

            override fun onDetachedFromWindow() {
                removeCallbacks(tick)
                super.onDetachedFromWindow()
            }

            private fun digitPath(ch: Char): Path = Path().apply {
                when (ch) {
                    '0' -> {
                        moveTo(10f, 2.5f)
                        cubicTo(15.2f, 2.5f, 17.8f, 7.2f, 17.8f, 16f)
                        cubicTo(17.8f, 24.8f, 15.2f, 29.5f, 10f, 29.5f)
                        cubicTo(4.8f, 29.5f, 2.2f, 24.8f, 2.2f, 16f)
                        cubicTo(2.2f, 7.2f, 4.8f, 2.5f, 10f, 2.5f)
                        close()
                    }
                    '1' -> {
                        moveTo(10.5f, 2.5f)
                        lineTo(10.5f, 29.5f)
                    }
                    '2' -> {
                        moveTo(3.8f, 7.8f)
                        cubicTo(7.2f, 2.4f, 16.5f, 2.4f, 16.5f, 9.5f)
                        cubicTo(16.5f, 15.6f, 8.5f, 21.2f, 3.2f, 29.2f)
                        lineTo(17.6f, 29.2f)
                    }
                    '3' -> {
                        moveTo(4.2f, 5.8f)
                        cubicTo(7.4f, 2.2f, 16.2f, 2.8f, 16.2f, 8.6f)
                        cubicTo(16.2f, 13.2f, 11.8f, 15.2f, 8f, 15.2f)
                        cubicTo(12.8f, 15.2f, 17f, 18.2f, 17f, 23.4f)
                        cubicTo(17f, 28.6f, 11.8f, 30.2f, 4.2f, 27.8f)
                    }
                    '4' -> {
                        moveTo(14.5f, 29.5f)
                        lineTo(14.5f, 2.5f)
                        lineTo(3f, 20f)
                        lineTo(18.2f, 20f)
                    }
                    '5' -> {
                        moveTo(16.2f, 2.8f)
                        lineTo(5f, 2.8f)
                        lineTo(4f, 14.5f)
                        cubicTo(6.8f, 12.6f, 16.8f, 12.8f, 16.8f, 21.5f)
                        cubicTo(16.8f, 28f, 11.8f, 30f, 4f, 27.6f)
                    }
                    '6' -> {
                        moveTo(14.8f, 3f)
                        cubicTo(8f, 3.6f, 3f, 10.2f, 3f, 20f)
                        cubicTo(3f, 26.8f, 6.4f, 29.5f, 10.4f, 29.5f)
                        cubicTo(14.8f, 29.5f, 17.4f, 26.2f, 17.4f, 21.4f)
                        cubicTo(17.4f, 16.5f, 14f, 13.6f, 10f, 13.6f)
                        cubicTo(6.2f, 13.6f, 3.5f, 16.6f, 3f, 20f)
                    }
                    '7' -> {
                        moveTo(3.2f, 3f)
                        lineTo(17.4f, 3f)
                        lineTo(7.2f, 29.5f)
                    }
                    '8' -> {
                        moveTo(10f, 15f)
                        cubicTo(5.6f, 15f, 3.6f, 12f, 3.6f, 8.4f)
                        cubicTo(3.6f, 4.6f, 6.5f, 2.4f, 10f, 2.4f)
                        cubicTo(13.5f, 2.4f, 16.4f, 4.6f, 16.4f, 8.4f)
                        cubicTo(16.4f, 12f, 14.4f, 15f, 10f, 15f)
                        close()
                        moveTo(10f, 15f)
                        cubicTo(5.2f, 15f, 2.6f, 18.5f, 2.6f, 23f)
                        cubicTo(2.6f, 27.2f, 6f, 29.6f, 10f, 29.6f)
                        cubicTo(14f, 29.6f, 17.4f, 27.2f, 17.4f, 23f)
                        cubicTo(17.4f, 18.5f, 14.8f, 15f, 10f, 15f)
                        close()
                    }
                    '9' -> {
                        moveTo(16.8f, 11.2f)
                        cubicTo(16.8f, 16.2f, 13.6f, 19.2f, 9.6f, 19.2f)
                        cubicTo(5.4f, 19.2f, 2.4f, 16.2f, 2.4f, 11f)
                        cubicTo(2.4f, 5.6f, 5.8f, 2.4f, 10f, 2.4f)
                        cubicTo(14.4f, 2.4f, 16.8f, 5.8f, 16.8f, 11.2f)
                        lineTo(16.6f, 16.8f)
                        cubicTo(16.3f, 23.6f, 13.8f, 27.8f, 11f, 29.6f)
                    }
                    '/' -> {
                        moveTo(13f, 4f)
                        lineTo(5f, 28f)
                    }
                }
            }

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                val w = width.toFloat()
                val h = height.toFloat()
                if (w <= 0f || h <= 0f) return

                val radius = dp(18).toFloat()
                bgPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(
                        Color.rgb(196, 198, 190),
                        Color.rgb(218, 220, 212),
                        Color.rgb(212, 214, 206)
                    ),
                    floatArrayOf(0f, 0.25f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRoundRect(0f, 0f, w, h, radius, radius, bgPaint)

                val now = SimpleDateFormat("dd/MM", Locale.US).format(Date())
                val targetH = h * 0.52f
                val scale = targetH / 32f
                val totalSvgW = 164f * scale
                val offsetX = (w - totalSvgW) / 2f
                val offsetY = (h - targetH) / 2f
                val positions = floatArrayOf(14f, 40f, 73f, 104f, 130f)

                strokePaint.strokeWidth = 3.8f * scale
                now.forEachIndexed { idx, ch ->
                    if (idx >= positions.size) return@forEachIndexed
                    val x = offsetX + positions[idx] * scale
                    canvas.save()
                    canvas.translate(x, offsetY)
                    canvas.scale(scale, scale)
                    canvas.drawPath(digitPath(ch), strokePaint)
                    canvas.restore()
                }
            }
        }
        rightCol.addView(softClockBox, LinearLayout.LayoutParams(-1, dp(68)))
        addGap(rightCol, 10)

        val autoCard = buildActionCard(
            "Auto Reminders",
            R.drawable.auto_reminder_gear,
            "Set Daily Task Reminder Once,\nIts auto Remind you every day",
            "auto"
        )
        rightCol.addView(autoCard, LinearLayout.LayoutParams(-1, 0, 1f))

        val autoLp = LinearLayout.LayoutParams(0, -1, 1f).apply { leftMargin = dp(6) }
        dualRow.addView(rightCol, autoLp)

        content.addView(dualRow)
        addGap(content, 12)

        // 4. Hydration Box
        val hydrationCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = autoStyleCard(autoCardBg, autoBorder, 24)
            elevation = dp(4).toFloat()
            setPadding(dp(16), dp(16), dp(16), dp(16))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                showAutomationSetup("hydration")
            }
        }
        hydrationCard.addView(ImageView(this).apply {
            setImageResource(R.drawable.auto_hydration_drop)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Hydration"
        }, LinearLayout.LayoutParams(dp(74), dp(74)).apply { rightMargin = dp(14) })
        val hydrationTextCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        hydrationTextCol.addView(text("Hydration", 16f, Color.rgb(24, 20, 17), true))
        addGap(hydrationTextCol, 4)
        hydrationTextCol.addView(text("Set your Hydration Reminder Once,\nIts auto Remind you every day", 12f, Color.rgb(24, 20, 17)))
        hydrationCard.addView(hydrationTextCol, LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(hydrationCard)
        addGap(content, 18)
    }

    private fun showWeatherReportPage() {
        selectedTab = "automation"
        val mintBg = Color.rgb(245, 250, 247)
        val mintTile = Color.rgb(244, 250, 247)
        val mintAccent = Color.rgb(78, 157, 128)
        val mintInk = Color.rgb(30, 37, 35)
        val mintMuted = Color.rgb(102, 115, 110)
        val orangeColor = Color.rgb(249, 115, 22)

        val prefs = getSharedPreferences(WeatherAlarmReceiver.PREFS, MODE_PRIVATE)
        var currentCity = prefs.getString(WeatherAlarmReceiver.KEY_CITY, "")?.trim().orEmpty().ifBlank { "Bengaluru" }

        root.removeAllViews()
        root.setBackgroundColor(mintBg)
        window.statusBarColor = mintBg

        val scroll = ScrollView(this).apply { isFillViewport = true }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(mintBg)
        }

        // Top Bar
        val topBar = FrameLayout(this).apply {
            setPadding(dp(18), dp(20), dp(18), dp(14))
        }
        val backBtn = TextView(this).apply {
            text = "‹"
            textSize = 28f
            setTextColor(mintInk)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            setOnClickListener { showAutomation() }
        }
        topBar.addView(backBtn, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.START or Gravity.CENTER_VERTICAL))
        topBar.addView(
            text("Weather", 18f, mintInk, true).apply { gravity = Gravity.CENTER },
            FrameLayout.LayoutParams(-1, -2, Gravity.CENTER)
        )
        val refreshBtn = TextView(this).apply {
            text = "↻"
            textSize = 20f
            setTextColor(mintInk)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
        }
        topBar.addView(refreshBtn, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.END or Gravity.CENTER_VERTICAL))
        container.addView(topBar)

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(4), dp(20), dp(28))
        }

        fun boxBg(radiusDp: Int = 18): GradientDrawable = GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadius = dp(radiusDp).toFloat()
            setStroke(dp(1), Color.argb(105, 78, 157, 128))
        }

        // City input
        val cityEdit = EditText(this).apply {
            setSingleLine(true)
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            hint = "Enter city (e.g. Bengaluru)"
            setText(currentCity)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.BLACK)
            setHintTextColor(Color.argb(128, 0, 0, 0))
            setPadding(0, dp(8), 0, dp(8))
            background = null
        }
        body.addView(cityEdit, LinearLayout.LayoutParams(-1, dp(48)))
        addGap(body, 14)

        // Unboxed Hero Row (Cloud/Sun icon + Temp + Feels like)
        val heroRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val weatherHeroImg = ImageView(this).apply {
            setImageResource(R.drawable.auto_weather_sun_cloud)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Weather"
        }
        heroRow.addView(weatherHeroImg, LinearLayout.LayoutParams(dp(72), dp(68)).apply { rightMargin = dp(14) })
        val heroTempCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val bigTemp = text("--°C", 38f, mintInk, true)
        val feelsLine = text("Feels like --°C", 12.5f, mintMuted)
        heroTempCol.addView(bigTemp)
        heroTempCol.addView(feelsLine)
        heroRow.addView(heroTempCol, LinearLayout.LayoutParams(0, -2, 1f))
        body.addView(heroRow)
        addGap(body, 14)

        // Active Swipeable Hourly Weather Box (same style & colour)
        val boxTopColor = Color.rgb(74, 107, 85)
        val boxMidColor = Color.rgb(78, 111, 90)
        val boxBotColor = Color.rgb(82, 115, 94)

        val hourlyBox = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(boxTopColor, boxMidColor, boxBotColor)
            ).apply {
                cornerRadius = dp(22).toFloat()
            }
            elevation = dp(4).toFloat()
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(22).toFloat())
                }
            }
        }

        // Top grassy meadow strip from uploaded weather box
        val rawBannerBmp = BitmapFactory.decodeResource(resources, R.drawable.weather_forecast_banner)
        val meadowTopStrip = object : View(this) {
            private val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            private val fadePaint = Paint()
            private var lastH = 0
            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                if (rawBannerBmp != null && width > 0 && height > 0) {
                    val cropH = (rawBannerBmp.height * 0.14f).toInt().coerceAtLeast(1)
                    val src = Rect(0, 0, rawBannerBmp.width, cropH)
                    val dst = Rect(0, 0, width, height)
                    canvas.drawBitmap(rawBannerBmp, src, dst, imgPaint)
                }
                if (lastH != height) {
                    lastH = height
                    fadePaint.shader = LinearGradient(
                        0f, 0f, 0f, height.toFloat(),
                        intArrayOf(Color.TRANSPARENT, Color.argb(115, 74, 107, 85), boxTopColor, boxTopColor),
                        floatArrayOf(0f, 0.5f, 0.82f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fadePaint)
            }
        }
        hourlyBox.addView(meadowTopStrip, FrameLayout.LayoutParams(-1, dp(30), Gravity.TOP))

        val hourlyInner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(24), 0, dp(14))
        }
        val hourlySummaryView = text("Loading hourly forecast...", 15.5f, Color.WHITE, true).apply {
            setPadding(dp(20), 0, dp(20), dp(12))
        }
        hourlyInner.addView(hourlySummaryView)

        val dividerLine = View(this).apply {
            setBackgroundColor(Color.argb(105, 255, 255, 255))
        }
        hourlyInner.addView(dividerLine, LinearLayout.LayoutParams(-1, dp(1)).apply {
            leftMargin = dp(20)
            rightMargin = dp(20)
        })

        val hourlyScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_ALWAYS
            setPadding(dp(12), dp(14), dp(12), 0)
            clipToPadding = false
        }
        val hourlyRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }
        hourlyScroll.addView(hourlyRow, FrameLayout.LayoutParams(-2, -2))
        hourlyInner.addView(hourlyScroll, LinearLayout.LayoutParams(-1, -2))
        hourlyBox.addView(hourlyInner, FrameLayout.LayoutParams(-1, -2))

        fun createHourlyIconView(slot: WeatherAlarmReceiver.Companion.HourlyWeatherSlot): View =
            object : View(this@MainActivity) {
                private val p = Paint(Paint.ANTI_ALIAS_FLAG)
                override fun onDraw(canvas: Canvas) {
                    super.onDraw(canvas)
                    val s = minOf(width, height) / 36f
                    canvas.save()
                    canvas.scale(s, s)

                    fun drawCloud(cx: Float, cy: Float, scale: Float, color: Int) {
                        p.style = Paint.Style.FILL
                        p.color = color
                        canvas.save()
                        canvas.translate(cx, cy)
                        canvas.scale(scale, scale)
                        canvas.drawRoundRect(RectF(-10f, -2f, 10f, 6f), 4f, 4f, p)
                        canvas.drawCircle(-4.5f, -2.5f, 4.8f, p)
                        canvas.drawCircle(1.5f, -4.5f, 5.8f, p)
                        canvas.drawCircle(6.5f, -1.5f, 4.0f, p)
                        canvas.restore()
                    }

                    when (slot.kind) {
                        "sunrise" -> {
                            p.style = Paint.Style.FILL
                            p.color = Color.rgb(245, 158, 108)
                            canvas.drawArc(RectF(9.5f, 14f, 26.5f, 31f), 180f, 180f, true, p)
                            p.style = Paint.Style.STROKE
                            p.color = Color.WHITE
                            p.strokeWidth = 2.4f
                            p.strokeCap = Paint.Cap.ROUND
                            p.strokeJoin = Paint.Join.ROUND
                            val path = Path().apply {
                                moveTo(5f, 23f)
                                lineTo(14.5f, 23f)
                                lineTo(18f, 19.5f)
                                lineTo(21.5f, 23f)
                                lineTo(31f, 23f)
                            }
                            canvas.drawPath(path, p)
                        }
                        "sunset" -> {
                            p.style = Paint.Style.FILL
                            p.color = Color.rgb(238, 123, 123)
                            canvas.drawArc(RectF(9.5f, 13.5f, 26.5f, 30.5f), 180f, 180f, true, p)
                            p.style = Paint.Style.STROKE
                            p.color = Color.WHITE
                            p.strokeWidth = 2.4f
                            p.strokeCap = Paint.Cap.ROUND
                            p.strokeJoin = Paint.Join.ROUND
                            val path = Path().apply {
                                moveTo(5f, 22.5f)
                                lineTo(14.5f, 22.5f)
                                lineTo(18f, 26f)
                                lineTo(21.5f, 22.5f)
                                lineTo(31f, 22.5f)
                            }
                            canvas.drawPath(path, p)
                        }
                        else -> {
                            val c = slot.weatherCode
                            when {
                                c >= 95 -> {
                                    drawCloud(19f, 15f, 0.85f, Color.rgb(98, 104, 110))
                                    drawCloud(17f, 16.5f, 0.9f, Color.rgb(120, 127, 133))
                                    p.style = Paint.Style.FILL
                                    p.color = Color.rgb(255, 225, 53)
                                    val bolt = Path().apply {
                                        moveTo(18f, 16.5f)
                                        lineTo(13.8f, 24f)
                                        lineTo(17.5f, 24f)
                                        lineTo(15.8f, 30.5f)
                                        lineTo(22f, 21.5f)
                                        lineTo(18.2f, 21.5f)
                                        close()
                                    }
                                    canvas.drawPath(bolt, p)
                                    p.style = Paint.Style.STROKE
                                    p.color = Color.rgb(217, 239, 255)
                                    p.strokeWidth = 1.8f
                                    p.strokeCap = Paint.Cap.ROUND
                                    canvas.drawLine(12.5f, 26f, 11f, 29.5f, p)
                                    canvas.drawLine(22.8f, 25.5f, 21.3f, 29f, p)
                                    canvas.drawLine(26.2f, 24.5f, 24.8f, 27.8f, p)
                                }
                                c in 51..67 || c in 80..82 -> {
                                    drawCloud(18f, 16f, 0.92f, Color.rgb(220, 230, 225))
                                    p.style = Paint.Style.STROKE
                                    p.color = Color.rgb(125, 211, 252)
                                    p.strokeWidth = 2f
                                    p.strokeCap = Paint.Cap.ROUND
                                    canvas.drawLine(13f, 24.5f, 11.2f, 29.2f, p)
                                    canvas.drawLine(18.5f, 24.5f, 16.7f, 29.2f, p)
                                    canvas.drawLine(24f, 24.5f, 22.2f, 29.2f, p)
                                }
                                c in 71..77 -> {
                                    drawCloud(18f, 16f, 0.92f, Color.WHITE)
                                    p.style = Paint.Style.FILL
                                    p.color = Color.rgb(224, 242, 254)
                                    canvas.drawCircle(13f, 26.5f, 1.6f, p)
                                    canvas.drawCircle(18.5f, 28f, 1.6f, p)
                                    canvas.drawCircle(23.5f, 26.2f, 1.6f, p)
                                }
                                c == 0 || c == 1 -> {
                                    p.style = Paint.Style.FILL
                                    if (slot.isNight) {
                                        p.color = Color.rgb(253, 230, 138)
                                        canvas.drawCircle(18f, 18f, 8.2f, p)
                                        p.color = boxMidColor
                                        canvas.drawCircle(22f, 15.2f, 7.2f, p)
                                    } else {
                                        p.color = Color.argb(56, 255, 213, 79)
                                        canvas.drawCircle(18f, 18f, 10.2f, p)
                                        p.color = Color.rgb(255, 213, 79)
                                        canvas.drawCircle(18f, 18f, 7.8f, p)
                                    }
                                }
                                c == 2 -> {
                                    p.style = Paint.Style.FILL
                                    if (slot.isNight) {
                                        p.color = Color.rgb(253, 230, 138)
                                        canvas.drawCircle(23f, 13.5f, 5.5f, p)
                                        p.color = boxMidColor
                                        canvas.drawCircle(25.6f, 11.6f, 4.8f, p)
                                    } else {
                                        p.color = Color.rgb(255, 213, 79)
                                        canvas.drawCircle(23f, 14f, 5.6f, p)
                                    }
                                    drawCloud(16.8f, 20f, 0.92f, Color.WHITE)
                                }
                                else -> {
                                    drawCloud(19.5f, 18f, 0.85f, Color.rgb(220, 230, 225))
                                    drawCloud(16.8f, 19.5f, 0.92f, Color.WHITE)
                                }
                            }
                        }
                    }
                    canvas.restore()
                }
            }

        body.addView(hourlyBox, LinearLayout.LayoutParams(-1, -2))
        addGap(body, 16)

        fun loadCityWeather(targetCity: String) {
            Thread {
                try {
                    val d = WeatherAlarmReceiver.fetchDetailedWeather(targetCity)
                    runOnUiThread {
                        if (!heroRow.isAttachedToWindow) return@runOnUiThread
                        currentCity = d.city
                        bigTemp.text = "${d.temperatureC}°C"
                        feelsLine.text = "Feels like ${d.feelsLikeC}°C"
                        hourlySummaryView.text = d.hourlySummary
                        hourlyRow.removeAllViews()
                        for (slot in d.hourlySlots) {
                            val col = LinearLayout(this@MainActivity).apply {
                                orientation = LinearLayout.VERTICAL
                                gravity = Gravity.CENTER_HORIZONTAL
                            }
                            val timeTv = text(slot.timeLabel, 12f, Color.argb(242, 255, 255, 255), true).apply {
                                gravity = Gravity.CENTER
                                maxLines = 1
                            }
                            col.addView(timeTv)
                            val iconView = createHourlyIconView(slot)
                            col.addView(iconView, LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                                topMargin = dp(8)
                                bottomMargin = dp(8)
                            })
                            val valLabel = when (slot.kind) {
                                "sunrise" -> "Sunrise"
                                "sunset" -> "Sunset"
                                else -> "${slot.temperatureC ?: d.temperatureC}°"
                            }
                            val valSize = if (slot.kind == "weather") 17.5f else 13f
                            val valTv = text(valLabel, valSize, Color.WHITE, true).apply {
                                gravity = Gravity.CENTER
                                maxLines = 1
                            }
                            col.addView(valTv)
                            hourlyRow.addView(col, LinearLayout.LayoutParams(dp(58), -2))
                        }
                        hourlyScroll.scrollTo(0, 0)
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        if (!heroRow.isAttachedToWindow) return@runOnUiThread
                        feelsLine.text = e.message ?: "Could not load weather."
                    }
                }
            }.start()
        }

        cityEdit.setOnEditorActionListener { _, _, _ ->
            val entered = cityEdit.text.toString().trim()
            if (entered.isNotBlank()) {
                prefs.edit()
                    .putString(WeatherAlarmReceiver.KEY_CITY, entered)
                    .putString(WeatherAlarmReceiver.KEY_LANGUAGE, "en")
                    .apply()
                loadCityWeather(entered)
            }
            true
        }

        refreshBtn.setOnClickListener {
            val entered = cityEdit.text.toString().trim().ifBlank { currentCity }
            loadCityWeather(entered)
        }

        // Add weather Button directly after Rain / Hourly Box (no call icon)
        val reportBtn = Button(this).apply {
            text = "Add weather"
            textSize = 15.5f
            setTypeface(null, Typeface.BOLD)
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = rounded(orangeColor, 28)
            minimumHeight = dp(54)
            setOnClickListener {
                val entered = cityEdit.text.toString().trim().ifBlank { currentCity }
                showAddWeatherPage(entered, null)
            }
        }
        body.addView(reportBtn, LinearLayout.LayoutParams(-1, -2))

        val weatherAutomations = AutomationStore.all(this)
            .filter { it.type == AutomationStore.TYPE_WEATHER }
            .sortedWith(compareBy<AutomationItem> { it.hour }.thenBy { it.minute })
        if (weatherAutomations.isNotEmpty()) {
            addGap(body, 18)
            val timeFmt = SimpleDateFormat("h:mm a", Locale.US)
            val cardsWrap = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }
            weatherAutomations.forEachIndexed { index, auto ->
                val cal = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, auto.hour)
                    set(Calendar.MINUTE, auto.minute)
                }
                val dayLabel = AutomationStore.formatDaysLabel(auto.days)
                val shortTime = timeFmt.format(cal.time)
                addBrushCardRow(
                    cardsWrap,
                    index,
                    "Weather Report ${auto.city}",
                    "$dayLabel\n$shortTime",
                    auto.enabled,
                    showSerialNumber = false
                ) {
                    showAddWeatherPage(auto.city, auto)
                }
                addGap(cardsWrap, 16)
            }
            body.addView(cardsWrap, LinearLayout.LayoutParams(-1, -2).apply {
                leftMargin = -dp(10)
                rightMargin = -dp(10)
            })
        }

        container.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
        scroll.addView(container, ViewGroup.LayoutParams(-1, -1))
        root.addView(scroll, LinearLayout.LayoutParams(-1, -1))

        loadCityWeather(currentCity)
    }

    private fun addUnifiedTimeField(
        parent: LinearLayout,
        labelText: String,
        initialHour24: Int,
        initialMinute: Int,
        topMarginDp: Int = 14,
        onTimeChanged: (Int, Int) -> Unit
    ) {
        val lbl = text(labelText, 14f, Color.BLACK, true)
        parent.addView(lbl, LinearLayout.LayoutParams(-1, -2).apply {
            if (topMarginDp > 0) topMargin = dp(topMarginDp)
            bottomMargin = dp(6)
        })

        var curHour24 = ((initialHour24 % 24) + 24) % 24
        var curMinute = initialMinute.coerceIn(0, 59)
        var syncing = false

        fun to12(h24: Int): Int = if (h24 % 12 == 0) 12 else h24 % 12
        fun to24(h12: Int, isPm: Boolean): Int {
            var h = h12.coerceIn(1, 12) % 12
            if (isPm) h += 12
            return h
        }

        val rowBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(6), dp(10), dp(6))
            minimumHeight = dp(48)
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), Color.BLACK)
            }
        }

        fun digitBg(): GradientDrawable = GradientDrawable().apply {
            setColor(Color.argb(18, 0, 0, 0))
            cornerRadius = dp(8).toFloat()
        }

        val hourEdit = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            filters = arrayOf(android.text.InputFilter.LengthFilter(2))
            gravity = Gravity.CENTER
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.BLACK)
            setPadding(dp(4), dp(6), dp(4), dp(6))
            background = digitBg()
            setText(String.format(Locale.US, "%02d", to12(curHour24)))
        }
        val minEdit = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            filters = arrayOf(android.text.InputFilter.LengthFilter(2))
            gravity = Gravity.CENTER
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.BLACK)
            setPadding(dp(4), dp(6), dp(4), dp(6))
            background = digitBg()
            setText(String.format(Locale.US, "%02d", curMinute))
        }

        val amBtn = TextView(this).apply {
            text = "AM"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(6), dp(10), dp(6))
            isClickable = true
            isFocusable = true
        }
        val pmBtn = TextView(this).apply {
            text = "PM"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(6), dp(10), dp(6))
            isClickable = true
            isFocusable = true
        }

        fun refreshAmPm() {
            val isPm = curHour24 >= 12
            amBtn.setBackgroundColor(if (!isPm) Color.BLACK else Color.TRANSPARENT)
            amBtn.setTextColor(if (!isPm) reminderCanvas else Color.BLACK)
            pmBtn.setBackgroundColor(if (isPm) Color.BLACK else Color.TRANSPARENT)
            pmBtn.setTextColor(if (isPm) reminderCanvas else Color.BLACK)
        }
        refreshAmPm()

        fun syncInputsFromState() {
            syncing = true
            hourEdit.setText(String.format(Locale.US, "%02d", to12(curHour24)))
            minEdit.setText(String.format(Locale.US, "%02d", curMinute))
            refreshAmPm()
            syncing = false
        }

        hourEdit.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                if (syncing) return
                val v = s?.toString()?.toIntOrNull() ?: return
                if (v in 1..12) {
                    curHour24 = to24(v, curHour24 >= 12)
                    onTimeChanged(curHour24, curMinute)
                }
            }
        })
        hourEdit.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus && !syncing) {
                val v = hourEdit.text?.toString()?.toIntOrNull()?.coerceIn(1, 12) ?: to12(curHour24)
                curHour24 = to24(v, curHour24 >= 12)
                onTimeChanged(curHour24, curMinute)
                syncInputsFromState()
            }
        }

        minEdit.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                if (syncing) return
                val v = s?.toString()?.toIntOrNull() ?: return
                if (v in 0..59) {
                    curMinute = v
                    onTimeChanged(curHour24, curMinute)
                }
            }
        })
        minEdit.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus && !syncing) {
                val v = minEdit.text?.toString()?.toIntOrNull()?.coerceIn(0, 59) ?: curMinute
                curMinute = v
                onTimeChanged(curHour24, curMinute)
                syncInputsFromState()
            }
        }

        amBtn.setOnClickListener {
            if (curHour24 >= 12) {
                playWheelTickSound(true)
                curHour24 = to24(to12(curHour24), false)
                onTimeChanged(curHour24, curMinute)
                refreshAmPm()
            }
        }
        pmBtn.setOnClickListener {
            if (curHour24 < 12) {
                playWheelTickSound(false)
                curHour24 = to24(to12(curHour24), true)
                onTimeChanged(curHour24, curMinute)
                refreshAmPm()
            }
        }

        val amPmGroup = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), Color.argb(180, 0, 0, 0))
            }
            addView(amBtn)
            addView(pmBtn)
        }

        val clockIcon = object : View(this) {
            private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                style = Paint.Style.STROKE
                strokeWidth = dp(2).toFloat()
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                val cx = width / 2f
                val cy = height / 2f
                val r = minOf(width, height) * 0.34f
                canvas.drawCircle(cx, cy, r, p)
                canvas.drawLine(cx, cy, cx, cy - r * 0.55f, p)
                canvas.drawLine(cx, cy, cx + r * 0.42f, cy + r * 0.22f, p)
            }
        }.apply {
            contentDescription = "Open clock time picker"
            isClickable = true
            isFocusable = true
            setOnClickListener {
                TimePickerDialog(
                    this@MainActivity,
                    { _, pickedH24, pickedMin ->
                        playWheelTickSound(true)
                        curHour24 = pickedH24
                        curMinute = pickedMin
                        onTimeChanged(curHour24, curMinute)
                        syncInputsFromState()
                    },
                    curHour24,
                    curMinute,
                    false
                ).show()
            }
        }

        rowBox.addView(hourEdit, LinearLayout.LayoutParams(dp(40), dp(36)))
        rowBox.addView(text(":", 15f, Color.BLACK, true).apply {
            setPadding(dp(4), 0, dp(4), 0)
        })
        rowBox.addView(minEdit, LinearLayout.LayoutParams(dp(40), dp(36)))
        rowBox.addView(amPmGroup, LinearLayout.LayoutParams(-2, -2).apply {
            leftMargin = dp(8)
        })
        rowBox.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        rowBox.addView(clockIcon, LinearLayout.LayoutParams(dp(36), dp(36)))

        parent.addView(rowBox, LinearLayout.LayoutParams(-1, -2))
    }

    private fun showAddWeatherPage(defaultCity: String, existing: AutomationItem?) {
        selectedTab = "automation"
        val content = page(
            if (existing != null) "Edit Weather" else "Add Weather",
            showBottom = false,
            showBackButton = true,
            onBack = { showWeatherReportPage() }
        )

        var selectedHour = existing?.hour ?: 8
        var selectedMinute = existing?.minute ?: 0

        addUnifiedTimeField(content, "Daily Weather Time", selectedHour, selectedMinute, 0) { h, m ->
            selectedHour = h
            selectedMinute = m
        }

        addGap(content, 20)
        val orangeColor = Color.rgb(249, 115, 22)
        val sliderTrack = FrameLayout(this).apply {
            background = rounded(orangeColor, 28)
            elevation = dp(2).toFloat()
        }
        val trackLabel = TextView(this).apply {
            text = if (existing != null) "Edit Weather" else "Add Weather"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        sliderTrack.addView(trackLabel, FrameLayout.LayoutParams(-1, -1))

        val knobSize = dp(48)
        val trackPad = dp(5)
        val knobView = TextView(this).apply {
            text = "→"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(orangeColor)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
            }
            elevation = dp(3).toFloat()
        }
        val knobLp = FrameLayout.LayoutParams(knobSize, knobSize).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            leftMargin = trackPad
        }
        sliderTrack.addView(knobView, knobLp)

        var downRawX = 0f
        var startTransX = 0f
        var completing = false
        val resolvedCity = existing?.city?.ifBlank { defaultCity } ?: defaultCity.ifBlank { "Bengaluru" }

        fun tryComplete(maxTransX: Float) {
            completing = true
            knobView.translationX = maxTransX
            knobView.text = "✓"
            trackLabel.alpha = 1f
            trackLabel.text = if (existing != null) "Updating..." else "Adding..."
            playWheelTickSound(true)
            sliderTrack.postDelayed({
                trackLabel.text = if (existing != null) "Weather updated" else "Weather added"
                val item = AutomationItem(
                    id = existing?.id ?: UUID.randomUUID().toString(),
                    type = AutomationStore.TYPE_WEATHER,
                    title = "Weather - $resolvedCity",
                    city = resolvedCity,
                    hour = selectedHour,
                    minute = selectedMinute,
                    language = "en",
                    enabled = true,
                    days = emptyList()
                )
                AutomationStore.save(this@MainActivity, item)
                getSharedPreferences(WeatherAlarmReceiver.PREFS, MODE_PRIVATE).edit()
                    .putString(WeatherAlarmReceiver.KEY_CITY, resolvedCity)
                    .putString(WeatherAlarmReceiver.KEY_LANGUAGE, "en")
                    .putBoolean(WeatherAlarmReceiver.KEY_ENABLED, true)
                    .apply()
                Toast.makeText(this@MainActivity, "Weather added for $resolvedCity.", Toast.LENGTH_SHORT).show()
                showWeatherReportPage()
            }, 1000L)
        }

        knobView.setOnTouchListener { v, event ->
            if (completing) return@setOnTouchListener true
            val maxTransX = (sliderTrack.width - knobSize - trackPad * 2).toFloat().coerceAtLeast(0f)
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    downRawX = event.rawX
                    startTransX = v.translationX
                    true
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    if (maxTransX > 0f) {
                        val nextX = (startTransX + (event.rawX - downRawX)).coerceIn(0f, maxTransX)
                        v.translationX = nextX
                        trackLabel.alpha = (1f - (nextX / maxTransX) * 1.35f).coerceIn(0.2f, 1f)
                        if (nextX >= maxTransX - dp(4)) {
                            v.parent?.requestDisallowInterceptTouchEvent(false)
                            tryComplete(maxTransX)
                        }
                    }
                    true
                }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                    if (!completing) {
                        if (maxTransX > 0f && v.translationX >= maxTransX * 0.85f) {
                            tryComplete(maxTransX)
                        } else {
                            v.animate().translationX(0f).setDuration(180).start()
                            trackLabel.alpha = 1f
                        }
                    }
                    true
                }
                else -> false
            }
        }

        content.addView(sliderTrack, LinearLayout.LayoutParams(-1, dp(58)))
        if (existing != null) {
            addGap(content, 12)
            content.addView(button("Delete weather", false) {
                AutomationStore.delete(this@MainActivity, existing.id)
                Toast.makeText(this@MainActivity, "Weather schedule deleted.", Toast.LENGTH_SHORT).show()
                showWeatherReportPage()
            })
        }
    }

    private fun showAutomationSetup(presetKind: String) {
        selectedTab = "automation"
        val isTablets = presetKind == "tablets"
        val isHydration = presetKind == "hydration"
        val mintBg = Color.rgb(245, 250, 247)        // #F5FAF7
        val mintSheetBg = Color.rgb(225, 241, 234)   // #E1F1EA
        val mintAccent = Color.rgb(78, 157, 128)     // #4E9D80
        val mintInk = Color.rgb(30, 37, 35)          // #1E2523
        val mintMuted = Color.rgb(102, 115, 110)     // #66736E
        val mintGrayDay = Color.rgb(188, 197, 193)   // #BCC5C1

        val nowCal = Calendar.getInstance()
        var calYear = nowCal.get(Calendar.YEAR)
        var calMonth = nowCal.get(Calendar.MONTH)
        var selectedDay = nowCal.get(Calendar.DAY_OF_MONTH)

        fun openMintItemPage(existing: AutomationItem?) {
            showAutomationItemEditor(presetKind, existing)
        }

        fun renderScreen() {
            root.removeAllViews()
            root.setBackgroundColor(mintBg)
            window.statusBarColor = mintBg

            val scroll = ScrollView(this).apply { isFillViewport = true }
            val container = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(mintBg)
            }

            // 1. Top Header
            val topBar = FrameLayout(this).apply {
                setPadding(dp(18), dp(20), dp(18), dp(14))
            }
            val backCircle = TextView(this).apply {
                text = "‹"
                textSize = 28f
                setTextColor(mintInk)
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                setOnClickListener { showAutomation() }
            }
            topBar.addView(backCircle, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.START or Gravity.CENTER_VERTICAL))
            topBar.addView(
                text(
                    when {
                        isTablets -> "Tablets Reminder"
                        isHydration -> "Hydration Reminder"
                        else -> "Auto Reminder"
                    },
                    18f,
                    mintInk,
                    false
                ).apply { gravity = Gravity.CENTER },
                FrameLayout.LayoutParams(-1, -2, Gravity.CENTER)
            )
            container.addView(topBar)

            // 2. Month Row
            val monthRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL or Gravity.END
                setPadding(dp(20), dp(4), dp(20), dp(12))
            }

            val monthNav = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val prevMonthBtn = text("‹", 20f, mintInk, false).apply {
                setPadding(dp(10), dp(2), dp(10), dp(2))
                isClickable = true
                setOnClickListener {
                    if (calMonth == 0) {
                        calMonth = 11
                        calYear -= 1
                    } else {
                        calMonth -= 1
                    }
                    selectedDay = 1
                    renderScreen()
                }
            }
            val monthCal = Calendar.getInstance().apply { set(calYear, calMonth, 1) }
            val monthLabel = text(
                SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(monthCal.time),
                14.5f,
                mintInk,
                false
            ).apply {
                gravity = Gravity.CENTER
                minWidth = dp(104)
            }
            val nextMonthBtn = text("›", 20f, mintInk, false).apply {
                setPadding(dp(10), dp(2), dp(10), dp(2))
                isClickable = true
                setOnClickListener {
                    if (calMonth == 11) {
                        calMonth = 0
                        calYear += 1
                    } else {
                        calMonth += 1
                    }
                    selectedDay = 1
                    renderScreen()
                }
            }
            monthNav.addView(prevMonthBtn)
            monthNav.addView(monthLabel)
            monthNav.addView(nextMonthBtn)
            monthRow.addView(monthNav)
            container.addView(monthRow)

            // 3. Weekday Headers (M T W T F S S)
            val weekHeader = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(dp(14), dp(1), dp(14), dp(4))
            }
            listOf("M", "T", "W", "T", "F", "S", "S").forEach { wd ->
                weekHeader.addView(
                    text(wd, 12f, mintInk, false).apply { gravity = Gravity.CENTER },
                    LinearLayout.LayoutParams(0, -2, 1f)
                )
            }
            container.addView(weekHeader)

            // 4. Calendar Days Grid
            val firstCal = Calendar.getInstance().apply { set(calYear, calMonth, 1) }
            val startOffset = (firstCal.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Mon=0..Sun=6
            val daysInMonth = firstCal.getActualMaximum(Calendar.DAY_OF_MONTH)
            val prevCal = Calendar.getInstance().apply {
                set(calYear, calMonth, 1)
                add(Calendar.MONTH, -1)
            }
            val prevMonthDays = prevCal.getActualMaximum(Calendar.DAY_OF_MONTH)

            data class DayCell(val num: Int, val inMonth: Boolean)
            val cells = mutableListOf<DayCell>()
            for (i in startOffset - 1 downTo 0) {
                cells.add(DayCell(prevMonthDays - i, false))
            }
            for (d in 1..daysInMonth) {
                cells.add(DayCell(d, true))
            }
            var nextDay = 1
            while (cells.size % 7 != 0) {
                cells.add(DayCell(nextDay++, false))
            }

            val rows = cells.chunked(7)

            val calGrid = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), 0, dp(14), dp(12))
            }
            rows.forEach { rowCells ->
                val rowView = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, dp(2), 0, dp(2))
                }
                rowCells.forEach { cell ->
                    val isSel = cell.inMonth && cell.num == selectedDay
                    val cellWrap = FrameLayout(this)
                    val dayView = TextView(this).apply {
                        text = cell.num.toString()
                        textSize = 13.5f
                        gravity = Gravity.CENTER
                        if (isSel) {
                            setTextColor(Color.WHITE)
                            setTypeface(null, Typeface.BOLD)
                            background = GradientDrawable().apply {
                                shape = GradientDrawable.OVAL
                                setColor(mintAccent)
                            }
                            elevation = dp(3).toFloat()
                        } else {
                            setTextColor(if (cell.inMonth) mintInk else mintGrayDay)
                        }
                        if (cell.inMonth) {
                            isClickable = true
                            setOnClickListener {
                                selectedDay = cell.num
                                renderScreen()
                            }
                        }
                    }
                    cellWrap.addView(dayView, FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER))
                    rowView.addView(cellWrap, LinearLayout.LayoutParams(0, dp(34), 1f))
                }
                calGrid.addView(rowView)
            }
            container.addView(calGrid)

            // Orange Add Button after Calendar
            val addBtnWrap = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(18), 0, dp(18), dp(14))
            }
            val orangeAddBtn = Button(this).apply {
                text = when {
                    isTablets -> "+  Add Tablet Reminder"
                    isHydration -> "+  Add Hydration Reminder"
                    else -> "+  Add Auto Reminder"
                }
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                isAllCaps = false
                setTextColor(Color.WHITE)
                background = rounded(Color.rgb(249, 115, 22), 24)
                minimumHeight = dp(50)
                setOnClickListener { openMintItemPage(null) }
            }
            addBtnWrap.addView(orangeAddBtn, LinearLayout.LayoutParams(-1, -2))
            container.addView(addBtnWrap)

            // 5. Bottom Frosted Mint Sheet
            val bottomSheet = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(8), dp(20), dp(8), dp(28))
                background = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(mintSheetBg, mintBg)
                ).apply {
                    cornerRadii = floatArrayOf(
                        dp(30).toFloat(), dp(30).toFloat(),
                        dp(30).toFloat(), dp(30).toFloat(),
                        0f, 0f, 0f, 0f
                    )
                }
            }

            val sectionItems = AutomationStore.all(this)
                .filter { it.type == AutomationStore.TYPE_REMINDER && it.category == presetKind }
                .sortedWith(compareBy<AutomationItem> { it.hour }.thenBy { it.minute })

            sectionItems.forEachIndexed { index, item ->
                val dayLabel = if (isTablets || isHydration) {
                    "Every day"
                } else {
                    AutomationStore.formatDaysLabel(item.days)
                }
                val cal = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, item.hour)
                    set(Calendar.MINUTE, item.minute)
                }
                val shortTime = SimpleDateFormat("h:mm a", Locale.getDefault()).format(cal.time)
                val rightLabel = "$dayLabel\n$shortTime"
                addBrushCardRow(
                    bottomSheet,
                    index,
                    item.title,
                    rightLabel,
                    item.enabled,
                    showSerialNumber = false
                ) {
                    openMintItemPage(item)
                }
                addGap(bottomSheet, 16)
            }

            container.addView(bottomSheet, LinearLayout.LayoutParams(-1, 0, 1f))
            scroll.addView(container, ViewGroup.LayoutParams(-1, -1))
            root.addView(scroll, LinearLayout.LayoutParams(-1, -1))
        }

        renderScreen()
    }

    private fun showAutomationItemEditor(presetKind: String, existing: AutomationItem?) {
        selectedTab = "automation"
        val isTablets = presetKind == "tablets"
        val isHydration = presetKind == "hydration"
        val headerTitle = when {
            existing != null && isTablets -> "Edit Tablet Reminder"
            existing != null && isHydration -> "Edit Hydration Reminder"
            existing != null -> "Edit Auto Reminder"
            isTablets -> "Add Tablet Reminder"
            isHydration -> "Add Hydration Reminder"
            else -> "Add Auto Reminder"
        }

        val content = page(
            headerTitle,
            showBottom = false,
            showBackButton = true,
            onBack = { showAutomationSetup(presetKind) }
        )

        var selectedHour = existing?.hour ?: 7
        var selectedMinute = existing?.minute ?: 0

        fun addBlackLabel(parent: LinearLayout, textValue: String, topMarginDp: Int = 14) {
            val lbl = text(textValue, 14f, Color.BLACK, true)
            val lp = LinearLayout.LayoutParams(-1, -2).apply {
                if (topMarginDp > 0) topMargin = dp(topMarginDp)
                bottomMargin = dp(6)
            }
            parent.addView(lbl, lp)
        }

        fun blackOutlinedBox(radius: Int = 12): GradientDrawable = GradientDrawable().apply {
            setColor(Color.TRANSPARENT)
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), Color.BLACK)
        }

        val titleEdit = if (!isHydration) {
            addBlackLabel(content, if (isTablets) "Tablet Name" else "Reminder Name", 0)
            EditText(this).apply {
                setSingleLine(true)
                hint = if (isTablets) "e.g. Aspirin Med" else "e.g. Morning Meditation"
                setText(existing?.title ?: "")
                textSize = 15f
                setTextColor(Color.BLACK)
                setHintTextColor(Color.argb(140, 0, 0, 0))
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = blackOutlinedBox(12)
            }.also {
                content.addView(it, LinearLayout.LayoutParams(-1, dp(52)))
            }
        } else {
            null
        }

        val labelText = when {
            isTablets -> "Why you take"
            isHydration -> "Quantity"
            else -> "What says in call"
        }
        addBlackLabel(content, labelText, if (isHydration) 0 else 14)

        val initialNote = if (isHydration) {
            existing?.subtitle?.ifBlank { existing.title } ?: ""
        } else {
            existing?.subtitle ?: ""
        }
        val noteEdit = EditText(this).apply {
            if (isHydration) {
                setSingleLine(true)
            } else {
                minLines = 2
                maxLines = 4
                gravity = Gravity.TOP or Gravity.START
            }
            hint = when {
                isTablets -> "e.g. Fever / Blood pressure"
                isHydration -> "e.g. 250 ml"
                else -> "Write what you want to hear during the call"
            }
            setText(initialNote)
            textSize = 15f
            setTextColor(Color.BLACK)
            setHintTextColor(Color.argb(140, 0, 0, 0))
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = blackOutlinedBox(12)
        }
        content.addView(noteEdit, LinearLayout.LayoutParams(-1, dp(if (isHydration) 52 else 104)))

        addUnifiedTimeField(content, "Time", selectedHour, selectedMinute, 14) { h, m ->
            selectedHour = h
            selectedMinute = m
        }

        addGap(content, 20)
        val orangeColor = Color.rgb(249, 115, 22)
        val actionText = headerTitle

        val sliderTrack = FrameLayout(this).apply {
            background = rounded(orangeColor, 28)
            elevation = dp(2).toFloat()
        }
        val trackLabel = TextView(this).apply {
            text = actionText
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        sliderTrack.addView(trackLabel, FrameLayout.LayoutParams(-1, -1))

        val knobSize = dp(48)
        val trackPad = dp(5)
        val knobView = TextView(this).apply {
            text = "→"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(orangeColor)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
            }
            elevation = dp(3).toFloat()
        }
        val knobLp = FrameLayout.LayoutParams(knobSize, knobSize).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            leftMargin = trackPad
        }
        sliderTrack.addView(knobView, knobLp)

        var downRawX = 0f
        var startTransX = 0f
        var completing = false

        fun tryComplete(maxTransX: Float) {
            val enteredTitle = titleEdit?.text?.toString()?.trim().orEmpty()
            val enteredNote = noteEdit.text?.toString()?.trim().orEmpty()
            if (isHydration) {
                if (enteredNote.isBlank()) {
                    knobView.animate().translationX(0f).setDuration(180).start()
                    trackLabel.alpha = 1f
                    Toast.makeText(this@MainActivity, "Enter quantity.", Toast.LENGTH_SHORT).show()
                    return
                }
            } else if (enteredTitle.isBlank()) {
                knobView.animate().translationX(0f).setDuration(180).start()
                trackLabel.alpha = 1f
                Toast.makeText(
                    this@MainActivity,
                    if (isTablets) "Enter tablet name." else "Enter reminder name.",
                    Toast.LENGTH_SHORT
                ).show()
                return
            }

            completing = true
            knobView.translationX = maxTransX
            knobView.text = "✓"
            trackLabel.alpha = 1f
            trackLabel.text = if (existing != null) "Updating..." else "Adding..."
            playWheelTickSound(true)
            sliderTrack.postDelayed({
                trackLabel.text = if (existing != null) "Reminder updated" else "Reminder added"
                val item = AutomationItem(
                    id = existing?.id ?: UUID.randomUUID().toString(),
                    type = AutomationStore.TYPE_REMINDER,
                    title = if (isHydration) enteredNote else enteredTitle,
                    city = "",
                    hour = selectedHour,
                    minute = selectedMinute,
                    language = "en",
                    enabled = true,
                    category = presetKind,
                    subtitle = if (isHydration) "" else enteredNote,
                    days = emptyList()
                )
                AutomationStore.save(this@MainActivity, item)
                Toast.makeText(this@MainActivity, "Daily automation saved.", Toast.LENGTH_SHORT).show()
                showAutomationSetup(presetKind)
            }, 1000L)
        }

        knobView.setOnTouchListener { v, event ->
            if (completing) return@setOnTouchListener true
            val maxTransX = (sliderTrack.width - knobSize - trackPad * 2).toFloat().coerceAtLeast(0f)
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    downRawX = event.rawX
                    startTransX = v.translationX
                    true
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    if (maxTransX > 0f) {
                        val nextX = (startTransX + (event.rawX - downRawX)).coerceIn(0f, maxTransX)
                        v.translationX = nextX
                        trackLabel.alpha = (1f - (nextX / maxTransX) * 1.35f).coerceIn(0.2f, 1f)
                        if (nextX >= maxTransX - dp(4)) {
                            v.parent?.requestDisallowInterceptTouchEvent(false)
                            tryComplete(maxTransX)
                        }
                    }
                    true
                }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                    if (!completing) {
                        if (maxTransX > 0f && v.translationX >= maxTransX * 0.85f) {
                            tryComplete(maxTransX)
                        } else {
                            v.animate().translationX(0f).setDuration(180).start()
                            trackLabel.alpha = 1f
                        }
                    }
                    true
                }
                else -> false
            }
        }

        content.addView(sliderTrack, LinearLayout.LayoutParams(-1, dp(58)))
        if (existing != null) {
            addGap(content, 12)
            content.addView(button("Delete reminder", false) {
                AutomationStore.delete(this@MainActivity, existing.id)
                Toast.makeText(this@MainActivity, "Reminder deleted.", Toast.LENGTH_SHORT).show()
                showAutomationSetup(presetKind)
            })
        }
    }



    private fun openEditor(item: ReminderItem?) {
        editorItem = item
        editorDate = Calendar.getInstance().apply { timeInMillis = item?.timeMillis ?: System.currentTimeMillis() }
        editorTime = Calendar.getInstance().apply { timeInMillis = item?.timeMillis ?: System.currentTimeMillis() }
        val content = page(
            if (item == null) "Add Reminder" else "Edit Reminder",
            showBottom = false,
            showBackButton = true,
            onBack = { showHome() }
        )
        fun addBlackLabel(parent: LinearLayout, textValue: String, topMarginDp: Int = 14) {
            val lbl = text(textValue, 14f, Color.BLACK, true)
            val lp = LinearLayout.LayoutParams(-1, -2).apply {
                if (topMarginDp > 0) topMargin = dp(topMarginDp)
                bottomMargin = dp(6)
            }
            parent.addView(lbl, lp)
        }

        fun blackOutlinedBox(radius: Int = 12): GradientDrawable = GradientDrawable().apply {
            setColor(Color.TRANSPARENT)
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), Color.BLACK)
        }

        addBlackLabel(content, "Reminder Name", 0)
        titleInput = EditText(this).apply {
            setSingleLine(true)
            hint = "e.g. Electricity bill"
            textSize = 15f
            setTextColor(Color.BLACK)
            setHintTextColor(Color.argb(140, 0, 0, 0))
            setText(item?.title ?: "")
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = blackOutlinedBox(12)
        }
        content.addView(titleInput, LinearLayout.LayoutParams(-1, dp(52)))

        addBlackLabel(content, "What says in call")
        descriptionInput = EditText(this).apply {
            hint = "Write what you want to hear during the call"
            textSize = 15f
            setTextColor(Color.BLACK)
            setHintTextColor(Color.argb(140, 0, 0, 0))
            minLines = 2
            maxLines = 4
            gravity = Gravity.TOP or Gravity.START
            setText(item?.description ?: "")
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = blackOutlinedBox(12)
        }
        content.addView(descriptionInput, LinearLayout.LayoutParams(-1, dp(104)))

        addBlackLabel(content, "Date")
        dateButton = Button(this).apply {
            text = dateLabel()
            textSize = 15f
            isAllCaps = false
            setTextColor(Color.BLACK)
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = blackOutlinedBox(14)
            minimumHeight = dp(48)
            setOnClickListener { pickDate() }
        }
        content.addView(dateButton, LinearLayout.LayoutParams(-1, -2))

        addUnifiedTimeField(
            content,
            "Time",
            editorTime.get(Calendar.HOUR_OF_DAY),
            editorTime.get(Calendar.MINUTE),
            14
        ) { h, m ->
            editorTime.set(Calendar.HOUR_OF_DAY, h)
            editorTime.set(Calendar.MINUTE, m)
            editorTime.set(Calendar.SECOND, 0)
        }

        addGap(content, 20)
        val orangeColor = Color.rgb(249, 115, 22) // #F97316
        val sliderTrack = FrameLayout(this).apply {
            background = rounded(orangeColor, 28)
            elevation = dp(2).toFloat()
        }
        val trackLabel = TextView(this).apply {
            text = if (item == null) "Add Reminder" else "Edit Reminder"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        sliderTrack.addView(trackLabel, FrameLayout.LayoutParams(-1, -1))

        val knobSize = dp(48)
        val trackPad = dp(5)
        val knobView = TextView(this).apply {
            text = "→"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(orangeColor)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
            }
            elevation = dp(3).toFloat()
        }
        val knobLp = FrameLayout.LayoutParams(knobSize, knobSize).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            leftMargin = trackPad
        }
        sliderTrack.addView(knobView, knobLp)

        var downRawX = 0f
        var startTransX = 0f
        var completing = false

        fun tryComplete(maxTransX: Float) {
            val enteredTitle = titleInput?.text?.toString()?.trim().orEmpty()
            val enteredDesc = descriptionInput?.text?.toString()?.trim().orEmpty()
            if (enteredTitle.isBlank()) {
                knobView.animate().translationX(0f).setDuration(180).start()
                trackLabel.alpha = 1f
                Toast.makeText(this@MainActivity, "Enter a reminder name.", Toast.LENGTH_SHORT).show()
                return
            }
            if (enteredDesc.isBlank()) {
                knobView.animate().translationX(0f).setDuration(180).start()
                trackLabel.alpha = 1f
                Toast.makeText(this@MainActivity, "Enter what says in call.", Toast.LENGTH_SHORT).show()
                return
            }
            completing = true
            knobView.translationX = maxTransX
            knobView.text = "✓"
            trackLabel.alpha = 1f
            trackLabel.text = "Adding..."
            playWheelTickSound(true)
            sliderTrack.postDelayed({
                trackLabel.text = "Reminder added"
                saveEditor()
            }, 1000L)
        }

        knobView.setOnTouchListener { v, event ->
            if (completing) return@setOnTouchListener true
            val maxTransX = (sliderTrack.width - knobSize - trackPad * 2).toFloat().coerceAtLeast(0f)
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    downRawX = event.rawX
                    startTransX = v.translationX
                    true
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    if (maxTransX > 0f) {
                        val nextX = (startTransX + (event.rawX - downRawX)).coerceIn(0f, maxTransX)
                        v.translationX = nextX
                        trackLabel.alpha = (1f - (nextX / maxTransX) * 1.35f).coerceIn(0.2f, 1f)
                        if (nextX >= maxTransX - dp(4)) {
                            v.parent?.requestDisallowInterceptTouchEvent(false)
                            tryComplete(maxTransX)
                        }
                    }
                    true
                }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                    if (!completing) {
                        if (maxTransX > 0f && v.translationX >= maxTransX * 0.85f) {
                            tryComplete(maxTransX)
                        } else {
                            v.animate().translationX(0f).setDuration(180).start()
                            trackLabel.alpha = 1f
                        }
                    }
                    true
                }
                else -> false
            }
        }

        content.addView(sliderTrack, LinearLayout.LayoutParams(-1, dp(58)))
    }

    private fun dateLabel(): String = SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault()).format(editorDate.time)

    private fun pickDate() {
        DatePickerDialog(this, { _, year, month, day ->
            editorDate.set(year, month, day)
            dateButton?.text = dateLabel()
        }, editorDate.get(Calendar.YEAR), editorDate.get(Calendar.MONTH), editorDate.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun saveEditor() {
        val title = titleInput?.text?.toString()?.trim().orEmpty()
        if (title.isBlank()) {
            Toast.makeText(this, "Enter a reminder name.", Toast.LENGTH_SHORT).show()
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
            Toast.makeText(this, "Enter what says in call.", Toast.LENGTH_SHORT).show()
            return
        }
        val repeat = editorItem?.repeat ?: "None"
        val language = currentLanguage()
        val id = editorItem?.id ?: UUID.randomUUID().toString()
        val isNew = editorItem == null
        ReminderStore.save(this, ReminderItem(id, title, time.timeInMillis, language, repeat, true, description))
        Toast.makeText(this, if (isNew) "Reminder added." else "Reminder saved.", Toast.LENGTH_SHORT).show()
        showHome()
    }

    private fun currentLanguage(): String = "en"

    private fun showSettings() {
        selectedTab = "settings"
        val content = page("", null)

        val darkCard = Color.rgb(28, 28, 30)      // #1C1C1E
        val darkDivider = Color.rgb(43, 43, 46)   // #2B2B2E
        val darkText = Color.rgb(242, 242, 245)   // #F2F2F5
        val darkMuted = Color.rgb(142, 142, 147)  // #8E8E93

        val prefs = getSharedPreferences("call_reminder_settings", MODE_PRIVATE)

        // Top Bar: Centered Settings title (no upper back button)
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(14))
        }
        val headerTitle = text("Settings", 18f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
        }
        topBar.addView(headerTitle, LinearLayout.LayoutParams(-1, -2))
        content.addView(topBar)

        fun darkSection(): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(darkCard, 20)
        }

        fun addDivider(parent: LinearLayout) {
            parent.addView(View(this).apply {
                setBackgroundColor(darkDivider)
            }, LinearLayout.LayoutParams(-1, dp(1)))
        }

        fun addNavRow(parent: LinearLayout, iconGlyph: String, label: String, onClick: () -> Unit) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(14), dp(16), dp(14))
                minimumHeight = dp(54)
                isClickable = true
                isFocusable = true
                setOnClickListener { onClick() }
            }
            val icon = text(iconGlyph, 16f, darkMuted).apply {
                setPadding(0, 0, dp(14), 0)
            }
            row.addView(icon)
            row.addView(text(label, 14.5f, darkText), LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(text("›", 20f, darkMuted))
            parent.addView(row)
        }

        val profileName = prefs.getString("profile_name", "Budiarti Ramlan") ?: "Budiarti Ramlan"
        val profileHandle = prefs.getString("profile_handle", "@budiarti12") ?: "@budiarti12"

        // Card 1: Profile Card
        val profileCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(darkCard, 20)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                showEditProfile()
            }
        }
        val avatar = ImageView(this).apply {
            val savedBitmap = loadProfileBitmap()
            if (savedBitmap != null) {
                setImageBitmap(makeCircularBitmap(savedBitmap))
            } else {
                setImageResource(R.drawable.settings_avatar)
            }
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Profile photo"
        }
        profileCard.addView(avatar, LinearLayout.LayoutParams(dp(44), dp(44)).apply { rightMargin = dp(14) })
        val pInfo = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        pInfo.addView(text(profileName, 15f, Color.WHITE, true))
        pInfo.addView(text(profileHandle, 12.5f, darkMuted))
        profileCard.addView(pInfo, LinearLayout.LayoutParams(0, -2, 1f))
        profileCard.addView(text("›", 20f, darkMuted))
        content.addView(profileCard)
        addGap(content, 12)

        // Card 2: Voice
        val card2 = darkSection()
        addNavRow(card2, "🎙", "Voice") {
            Toast.makeText(this, "Coming soon", Toast.LENGTH_SHORT).show()
        }
        content.addView(card2)
        addGap(content, 12)

        // Card 3: FAQ + Terms of service
        val card3 = darkSection()
        addNavRow(card3, "?", "FAQ") { showAbout() }
        addDivider(card3)
        addNavRow(card3, "ⓘ", "Terms of service") { showPrivacy() }
        content.addView(card3)
        addGap(content, 18)
    }

    private fun profileAvatarFile(): File = File(filesDir, "profile_avatar.jpg")

    private fun loadProfileBitmap(): Bitmap? {
        val file = profileAvatarFile()
        if (!file.exists()) return null
        return BitmapFactory.decodeFile(file.absolutePath)
    }

    private fun makeCircularBitmap(source: Bitmap): Bitmap {
        val size = minOf(source.width, source.height).coerceAtLeast(1)
        val xOffset = (source.width - size) / 2
        val yOffset = (source.height - size) / 2
        val squared = Bitmap.createBitmap(source, xOffset, yOffset, size, size)
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = Rect(0, 0, size, size)
        canvas.drawOval(RectF(rect), paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(squared, rect, rect, paint)
        return output
    }

    private fun showEditProfile() {
        selectedTab = "settings"
        val prefs = getSharedPreferences("call_reminder_settings", MODE_PRIVATE)
        val currentName = prefs.getString("profile_name", "Budiarti Ramlan") ?: "Budiarti Ramlan"
        val currentHandle = prefs.getString("profile_handle", "@budiarti12") ?: "@budiarti12"

        val darkCard = Color.rgb(28, 28, 30)
        val darkField = Color.rgb(18, 18, 20)
        val darkStroke = Color.rgb(44, 44, 46)
        val darkMuted = Color.rgb(142, 142, 147)
        val limeGreen = Color.rgb(186, 251, 29)

        val content = page(
            "Edit profile",
            "Update your profile photo, name, and username.",
            showBottom = false,
            showBackButton = true,
            onBack = { showSettings() }
        )

        val formCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(darkCard, 20)
            setPadding(dp(18), dp(20), dp(18), dp(20))
        }

        val avatarBtn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            isClickable = true
            isFocusable = true
            setPadding(dp(8), dp(4), dp(8), dp(14))
            setOnClickListener { showProfileImageChooser() }
        }
        val avatarPreview = ImageView(this).apply {
            val savedBitmap = loadProfileBitmap()
            if (savedBitmap != null) {
                setImageBitmap(makeCircularBitmap(savedBitmap))
            } else {
                setImageResource(R.drawable.settings_avatar)
            }
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Edit profile image"
        }
        avatarBtn.addView(avatarPreview, LinearLayout.LayoutParams(dp(84), dp(84)))
        addGap(avatarBtn, 8)
        avatarBtn.addView(text("Edit profile image", 13f, limeGreen, true).apply {
            gravity = Gravity.CENTER
        })
        formCard.addView(avatarBtn)

        formCard.addView(text("NAME", 12f, darkMuted, true))
        addGap(formCard, 6)
        val nameInput = EditText(this).apply {
            setSingleLine(true)
            setText(currentName)
            setTextColor(Color.WHITE)
            setHintTextColor(darkMuted)
            textSize = 15f
            background = rounded(darkField, 12, darkStroke)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            minimumHeight = dp(48)
        }
        formCard.addView(nameInput)
        addGap(formCard, 14)

        formCard.addView(text("USERNAME", 12f, darkMuted, true))
        addGap(formCard, 6)
        val handleInput = EditText(this).apply {
            setSingleLine(true)
            setText(currentHandle)
            setTextColor(Color.WHITE)
            setHintTextColor(darkMuted)
            textSize = 15f
            background = rounded(darkField, 12, darkStroke)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            minimumHeight = dp(48)
        }
        formCard.addView(handleInput)

        content.addView(formCard)
        addGap(content, 16)

        val saveBtn = Button(this).apply {
            text = "Save"
            textSize = 15f
            isAllCaps = false
            setTextColor(Color.rgb(17, 17, 18))
            background = rounded(Color.WHITE, 26)
            minimumHeight = dp(50)
            setOnClickListener {
                val nextName = nameInput.text.toString().trim().ifBlank { "Budiarti Ramlan" }
                val nextHandle = handleInput.text.toString().trim().ifBlank { "@budiarti12" }
                prefs.edit()
                    .putString("profile_name", nextName)
                    .putString("profile_handle", nextHandle)
                    .apply()
                Toast.makeText(this@MainActivity, "Profile updated.", Toast.LENGTH_SHORT).show()
                showSettings()
            }
        }
        content.addView(saveBtn, LinearLayout.LayoutParams(-1, -2))
    }

    private fun showProfileImageChooser() {
        try {
            val pickIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "image/*"
            }
            @Suppress("DEPRECATION")
            startActivityForResult(Intent.createChooser(pickIntent, "Open photos"), reqProfilePhotos)
        } catch (_: Exception) {
            Toast.makeText(this, "Photos app is not available on this device.", Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return

        if (requestCode == reqProfileCamera) {
            @Suppress("DEPRECATION")
            val bitmap = data.extras?.get("data") as? Bitmap
            if (bitmap != null) {
                showProfilePhotoSetPage(bitmap)
            }
        } else if (requestCode == reqProfilePhotos) {
            val uri = data.data ?: return
            try {
                contentResolver.openInputStream(uri)?.use { stream ->
                    val decoded = BitmapFactory.decodeStream(stream)
                    if (decoded != null) {
                        showProfilePhotoSetPage(decoded)
                    }
                }
            } catch (_: Exception) {
                Toast.makeText(this, "Could not load selected image.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showProfilePhotoSetPage(source: Bitmap) {
        selectedTab = "settings"
        val darkCard = Color.rgb(28, 28, 30)
        val darkMuted = Color.rgb(142, 142, 147)

        val content = page(
            "Set profile photo",
            null,
            showBottom = false,
            showBackButton = true,
            onBack = { showEditProfile() }
        )

        var zoomFactor = 1.0f

        fun renderZoomedSquare(zoom: Float): Bitmap {
            val minDim = minOf(source.width, source.height).coerceAtLeast(1)
            val cropSize = (minDim / zoom).toInt().coerceIn(1, minDim)
            val sx = ((source.width - cropSize) / 2).coerceAtLeast(0)
            val sy = ((source.height - cropSize) / 2).coerceAtLeast(0)
            val cropped = Bitmap.createBitmap(source, sx, sy, cropSize, cropSize)
            return Bitmap.createScaledBitmap(cropped, 320, 320, true)
        }

        val previewWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(24), 0, dp(20))
        }
        val previewImage = ImageView(this).apply {
            setImageBitmap(makeCircularBitmap(renderZoomedSquare(zoomFactor)))
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Selected profile preview"
        }
        previewWrap.addView(previewImage, LinearLayout.LayoutParams(dp(220), dp(220)))
        content.addView(previewWrap)

        val zoomCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(darkCard, 20)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        val zoomLabel = text("ZOOM  1.0x", 12f, darkMuted, true)
        zoomCard.addView(zoomLabel)
        addGap(zoomCard, 8)
        val seek = SeekBar(this).apply {
            max = 15
            progress = 0
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    zoomFactor = 1.0f + progress * 0.1f
                    zoomLabel.text = String.format(Locale.US, "ZOOM  %.1fx", zoomFactor)
                    previewImage.setImageBitmap(makeCircularBitmap(renderZoomedSquare(zoomFactor)))
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        zoomCard.addView(seek)
        content.addView(zoomCard)
        addGap(content, 20)

        val setBtn = Button(this).apply {
            text = "Set photo"
            textSize = 15f
            isAllCaps = false
            setTextColor(Color.rgb(17, 17, 18))
            background = rounded(Color.WHITE, 26)
            minimumHeight = dp(50)
            setOnClickListener {
                val finalBmp = renderZoomedSquare(zoomFactor)
                try {
                    FileOutputStream(profileAvatarFile()).use { out ->
                        finalBmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
                    }
                    Toast.makeText(this@MainActivity, "Profile photo updated.", Toast.LENGTH_SHORT).show()
                } catch (_: Exception) {
                    Toast.makeText(this@MainActivity, "Could not save photo.", Toast.LENGTH_SHORT).show()
                }
                showEditProfile()
            }
        }
        content.addView(setBtn, LinearLayout.LayoutParams(-1, -2))
    }

    private fun showGeneralSettings() {
        selectedTab = "settings"
        val content = page(
            "General settings",
            "Manage your Call Reminder preferences.",
            showBackButton = true,
            onBack = { showSettings() }
        )
        val options = listOf(
            "Weather-call settings" to "City and daily 8:00 AM spoken report",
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
                    1 -> showVoiceSettings()
                    2 -> showCallingSetup()
                    3 -> showPrivacy()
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
            val languageCode = "en"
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
                val languageCode = "en"
                prefs.edit().putString(WeatherAlarmReceiver.KEY_CITY, name).putString(WeatherAlarmReceiver.KEY_LANGUAGE, languageCode).apply()
                WeatherAlarmReceiver.fetchAndCall(this, name, languageCode)
                Toast.makeText(this, "Fetching weather. The call will arrive when ready.", Toast.LENGTH_LONG).show()
            }
        })
        addGap(content, 8)
        content.addView(text("Weather information is never displayed in the app. The app fetches it online and speaks it during the call.", 12f, muted))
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
        val content = page(
            "Privacy & permissions",
            "Call Reminder is designed to use only what its features need.",
            showBackButton = true,
            onBack = { showSettings() }
        )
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
        val content = page(
            "FAQ & About",
            "Call Reminder by Pixel",
            showBackButton = true,
            onBack = { showSettings() }
        )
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
