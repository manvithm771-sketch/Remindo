package com.pixel.callreminderprototype

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.ComponentName
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Button
import android.view.Gravity
import android.view.View
import androidx.webkit.WebViewAssetLoader
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/**
 * Android host for the React frontend built from the Google AI Studio UI.
 * All visible product screens are rendered by the bundled web app.
 * Android alarm, storage, weather and Telecom services remain native.
 */
class MainActivity : Activity() {
    private lateinit var webView: WebView
    private lateinit var rootLayout: FrameLayout
    private lateinit var telecom: TelecomManager
    private lateinit var accountHandle: PhoneAccountHandle
    private lateinit var connectivityManager: ConnectivityManager
    private lateinit var offlineView: View
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var appPageRequested = false
    private var fileChooserCallback: ValueCallback<Array<Uri>>? = null
    private val fileChooserRequest = 7401
    private data class PendingWebSpeech(
        val text: String,
        val rate: Float,
        val pitch: Float,
        val utteranceId: String
    )
    private var webSpeechTts: TextToSpeech? = null
    private var webSpeechTtsReady = false
    private var pendingWebSpeech: PendingWebSpeech? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Create/read the per-install identity before any local data store is accessed.
        InstallIdentity.initialize(this)
        connectivityManager = getSystemService(ConnectivityManager::class.java)
        telecom = getSystemService(TelecomManager::class.java)
        accountHandle = PhoneAccountHandle(
            ComponentName(this, ReminderConnectionService::class.java),
            "call_reminder_managed_account"
        )

        window.statusBarColor = android.graphics.Color.rgb(15, 15, 16)
        window.navigationBarColor = android.graphics.Color.rgb(15, 15, 16)
        hideSystemNavigationBar()

        val assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        webView = WebView(this).apply {
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            settings.allowContentAccess = true
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
            addJavascriptInterface(RemindoBridge(), "RemindoNative")
            webChromeClient = object : WebChromeClient() {
                override fun onShowFileChooser(
                    view: WebView?,
                    callback: ValueCallback<Array<Uri>>?,
                    params: FileChooserParams?
                ): Boolean {
                    fileChooserCallback?.onReceiveValue(null)
                    fileChooserCallback = callback
                    return try {
                        val intent = params?.createIntent()
                            ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                                type = "image/*"
                                addCategory(Intent.CATEGORY_OPENABLE)
                            }
                        startActivityForResult(intent, fileChooserRequest)
                        true
                    } catch (_: Exception) {
                        fileChooserCallback?.onReceiveValue(null)
                        fileChooserCallback = null
                        false
                    }
                }
            }
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                }

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): android.webkit.WebResourceResponse? {
                    val requestUrl = request?.url ?: return null
                    return assetLoader.shouldInterceptRequest(requestUrl)
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val uri = request?.url ?: return false
                    return if (uri.scheme == "https" || uri.scheme == "http") {
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW, uri))
                            true
                        } catch (_: Exception) {
                            false
                        }
                    } else false
                }
            }
        }
        rootLayout = FrameLayout(this)
        rootLayout.setBackgroundColor(android.graphics.Color.rgb(15, 15, 16))
        rootLayout.addView(
            webView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        offlineView = createInternetRequiredView()
        rootLayout.addView(
            offlineView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        setContentView(rootLayout)
        ReminderNotification.createChannel(this)
        initializeWebSpeechEngine()

        // Prepare the offline male neural voice before the next scheduled call.
        // This avoids starting a large model download only after the user answers.
        if (!KittenVoiceEngine.isModelReady(applicationContext)) {
            KittenVoiceEngine.download(
                applicationContext,
                onProgress = {},
                onComplete = {
                    android.util.Log.i("RemindoKittenTTS", "Male neural voice model prepared before reminder call")
                },
                onError = { error ->
                    android.util.Log.e("RemindoKittenTTS", "Startup voice preparation failed: $error")
                }
            )
        }

        updateInternetAccess(isValidatedInternetAvailable())
        registerInternetCallback()
    }

    private fun isValidatedInternetAvailable(): Boolean {
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun registerInternetCallback() {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                refreshInternetAccess()
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                refreshInternetAccess()
            }

            override fun onLost(network: Network) {
                refreshInternetAccess()
            }
        }
        networkCallback = callback
        try {
            connectivityManager.registerDefaultNetworkCallback(callback)
        } catch (_: Exception) {
            // The initial connectivity check remains active if callback registration fails.
        }
    }

    private fun refreshInternetAccess() {
        runOnUiThread { updateInternetAccess(isValidatedInternetAvailable()) }
    }

    private fun updateInternetAccess(available: Boolean) {
        if (!::offlineView.isInitialized || !::webView.isInitialized) return
        offlineView.visibility = if (available) View.GONE else View.VISIBLE
        webView.visibility = if (available) View.VISIBLE else View.INVISIBLE

        if (available && !appPageRequested) {
            appPageRequested = true
            webView.loadUrl("https://appassets.androidplatform.net/assets/www/index.html")
        }
    }

    private fun createInternetRequiredView(): View {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(32), dp(24), dp(32), dp(24))
            setBackgroundColor(android.graphics.Color.rgb(15, 15, 16))
        }
        val title = TextView(this).apply {
            text = "Internet connection required"
            textSize = 23f
            setTextColor(android.graphics.Color.WHITE)
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        val message = TextView(this).apply {
            text = "Connect to the internet to access Remindo. The app will become available automatically when your connection is restored."
            textSize = 15f
            setTextColor(android.graphics.Color.rgb(190, 190, 195))
            gravity = Gravity.CENTER
            setLineSpacing(dp(4).toFloat(), 1f)
        }
        val retry = Button(this).apply {
            text = "Try again"
            setOnClickListener { refreshInternetAccess() }
        }
        container.addView(title, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(14) })
        container.addView(message, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(24) })
        container.addView(retry, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        return container
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun hideSystemNavigationBar() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility =
            android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemNavigationBar()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) webView.goBack()
        else super.onBackPressed()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == fileChooserRequest) {
            val result = if (resultCode == RESULT_OK && data?.data != null) {
                arrayOf(data.data!!)
            } else null
            fileChooserCallback?.onReceiveValue(result)
            fileChooserCallback = null
        }
    }

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized) {
            ReminderStore.scheduleAll(this)
            AutomationStore.scheduleAll(this)
            // Telecom settings on some Android builds persist the enabled
            // PhoneAccount shortly after the settings Activity returns.
            // Re-read status more than once so the WebView does not remain
            // stuck on the permission gate with a stale pre-settings result.
            val refreshPermissionEvent = Runnable {
                if (::webView.isInitialized) {
                    webView.evaluateJavascript(
                        "window.dispatchEvent(new Event('remindo-permissions-updated'))",
                        null
                    )
                }
            }
            webView.post(refreshPermissionEvent)
            webView.postDelayed(refreshPermissionEvent, 350)
            webView.postDelayed(refreshPermissionEvent, 900)
            webView.postDelayed(refreshPermissionEvent, 1800)
        }
    }

    private fun notifyPermissionStatusChanged() {
        if (!::webView.isInitialized) return
        webView.post {
            webView.evaluateJavascript("window.dispatchEvent(new Event('remindo-permissions-updated'))", null)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 913 || requestCode == 914) notifyPermissionStatusChanged()
    }

    override fun onDestroy() {
        networkCallback?.let {
            try { connectivityManager.unregisterNetworkCallback(it) } catch (_: Exception) {}
        }
        if (::webView.isInitialized) {
            webView.removeJavascriptInterface("RemindoNative")
            webView.destroy()
        }
        webSpeechTts?.stop()
        webSpeechTts?.shutdown()
        webSpeechTts = null
        webSpeechTtsReady = false
        pendingWebSpeech = null
        super.onDestroy()
    }


    private fun hasMaleVoiceHint(name: String): Boolean {
        val normalized = name.lowercase(Locale.ROOT)
        return listOf("male", "masculine", "david", "mark", "james", "daniel", "guy", "alex", "tom", "matthew")
            .any { token -> normalized.contains(token) }
    }

    private fun orderedOfflineEnglishVoices(engine: TextToSpeech): List<android.speech.tts.Voice> {
        return engine.voices
            ?.filter { it.locale.language == "en" && !it.isNetworkConnectionRequired }
            ?.sortedWith(
                compareByDescending<android.speech.tts.Voice> { hasMaleVoiceHint(it.name) }
                    .thenByDescending { it.quality }
                    .thenByDescending { it.locale.country == "IN" }
                    .thenBy { it.name }
            )
            .orEmpty()
    }

    private fun configureWebSpeechEngine() {
        val engine = webSpeechTts ?: return
        val prefs = getSharedPreferences("call_reminder_settings", MODE_PRIVATE)
        val savedName = prefs.getString("english_voice_name", null)
        val voices = orderedOfflineEnglishVoices(engine)
        val selected = voices.firstOrNull { it.name == savedName } ?: voices.firstOrNull()
        if (selected != null) {
            engine.setLanguage(selected.locale)
            engine.voice = selected
        } else {
            engine.setLanguage(Locale("en", "IN"))
        }
        engine.setSpeechRate(0.96f)
        engine.setPitch(1.0f)
        engine.setAudioAttributes(
            android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                if (!utteranceId.isNullOrBlank()) dispatchWebSpeechEvent("start", utteranceId)
            }

            override fun onDone(utteranceId: String?) {
                if (!utteranceId.isNullOrBlank()) dispatchWebSpeechEvent("done", utteranceId)
            }

            override fun onError(utteranceId: String?) {
                if (!utteranceId.isNullOrBlank()) dispatchWebSpeechEvent("error", utteranceId)
            }

            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                if (!utteranceId.isNullOrBlank()) dispatchWebSpeechEvent("stopped", utteranceId)
            }
        })
    }

    private fun initializeWebSpeechEngine() {
        if (webSpeechTts != null) return
        webSpeechTts = TextToSpeech(this) { status ->
            runOnUiThread {
                if (status == TextToSpeech.SUCCESS) {
                    webSpeechTtsReady = true
                    configureWebSpeechEngine()
                    val pending = pendingWebSpeech
                    pendingWebSpeech = null
                    if (pending != null) speakWithWebSpeechEngine(pending)
                } else {
                    webSpeechTtsReady = false
                    pendingWebSpeech?.let { dispatchWebSpeechEvent("error", it.utteranceId) }
                    pendingWebSpeech = null
                }
            }
        }
    }

    private fun dispatchWebSpeechEvent(type: String, utteranceId: String) {
        if (!::webView.isInitialized) return
        val detail = JSONObject().put("type", type).put("id", utteranceId).toString()
        runOnUiThread {
            if (::webView.isInitialized) {
                webView.evaluateJavascript(
                    "window.dispatchEvent(new CustomEvent('remindo-native-speech', { detail: $detail }));",
                    null
                )
            }
        }
    }

    private fun speakWithWebSpeechEngine(request: PendingWebSpeech) {
        val engine = webSpeechTts
        if (engine == null || !webSpeechTtsReady) {
            pendingWebSpeech = request
            return
        }
        engine.setSpeechRate(request.rate)
        engine.setPitch(request.pitch)
        val result = engine.speak(
            request.text,
            TextToSpeech.QUEUE_FLUSH,
            null,
            request.utteranceId
        )
        if (result == TextToSpeech.ERROR) {
            dispatchWebSpeechEvent("error", request.utteranceId)
        }
    }

    private fun stopWebSpeechEngine() {
        pendingWebSpeech = null
        KittenVoiceEngine.stop()
        runOnUiThread { webSpeechTts?.stop() }
    }

    private fun showVoicePicker() {
        if (!KittenVoiceEngine.isModelReady(this)) {
            AlertDialog.Builder(this)
                .setTitle("Natural English voice")
                .setMessage(
                    "Download Remindo's English neural voice once. The model will be saved on this phone and speech will work offline afterwards."
                )
                .setPositiveButton("Download voice") { _, _ -> downloadKittenVoice() }
                .setNegativeButton("Not now", null)
                .show()
            return
        }

        val speakerIds = intArrayOf(0, 2, 4, 6)
        val labels = arrayOf(
            "Male voice 1",
            "Male voice 2",
            "Male voice 3",
            "Male voice 4"
        )
        val prefs = getSharedPreferences("call_reminder_settings", MODE_PRIVATE)
        val savedSid = prefs.getInt("kitten_voice_sid", 0)
        var selectedIndex = speakerIds.indexOf(savedSid).let { if (it >= 0) it else 0 }

        val dialog = AlertDialog.Builder(this)
            .setTitle("Choose a natural English voice")
            .setSingleChoiceItems(labels, selectedIndex) { _, which -> selectedIndex = which }
            .setNeutralButton("Preview", null)
            .setPositiveButton("Use voice", null)
            .setNegativeButton("Cancel", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                KittenVoiceEngine.speak(
                    this,
                    "Hello. This is a preview of your selected English voice. Remindo will use this voice for your reminders.",
                    speakerIds[selectedIndex],
                    speed = 0.96f,
                    usage = android.media.AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY,
                    onError = { message ->
                        runOnUiThread {
                            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                        }
                    }
                )
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val sid = speakerIds[selectedIndex]
                prefs.edit()
                    .putInt("kitten_voice_sid", sid)
                    .putString("english_voice_name", "kitten:$sid")
                    .putString("english_voice_label", "Natural English · Male voice ${selectedIndex + 1}")
                    .apply()
                dialog.dismiss()
                webView.evaluateJavascript(
                    "window.dispatchEvent(new Event('remindo-voice-updated'))", null
                )
                Toast.makeText(this, "Natural English voice selected", Toast.LENGTH_SHORT).show()
            }
        }
        dialog.show()
    }

    private fun downloadKittenVoice() {
        val progress = ProgressDialog(this).apply {
            setTitle("Preparing natural English voice")
            setMessage("Downloading voice model… 0%")
            setProgressStyle(ProgressDialog.STYLE_HORIZONTAL)
            max = 100
            progress = 0
            setCancelable(false)
            show()
        }

        KittenVoiceEngine.download(
            this,
            onProgress = { percent ->
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        progress.progress = percent
                        progress.setMessage("Downloading and installing voice… $percent%")
                    }
                }
            },
            onComplete = {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        progress.dismiss()
                        Toast.makeText(this, "English neural voice is ready for offline use", Toast.LENGTH_LONG).show()
                        showVoicePicker()
                    }
                }
            },
            onError = { message ->
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        progress.dismiss()
                        AlertDialog.Builder(this)
                            .setTitle("Voice download failed")
                            .setMessage(message)
                            .setPositiveButton("Try again") { _, _ -> downloadKittenVoice() }
                            .setNegativeButton("Cancel", null)
                            .show()
                    }
                }
            }
        )
    }

    private fun registerAccount(openSettings: Boolean) {
        try {
            val account = PhoneAccount.builder(accountHandle, "Call Reminder - Reminder Alerts")
                .setCapabilities(PhoneAccount.CAPABILITY_CALL_PROVIDER)
                .build()
            telecom.registerPhoneAccount(account)
            if (openSettings) openCallingAccountsSettings()
        } catch (error: Exception) {
            Toast.makeText(this, "Calling account setup error: ${error.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun openCallingAccountsSettings() {
        try {
            startActivity(Intent(TelecomManager.ACTION_CHANGE_PHONE_ACCOUNTS))
        } catch (_: Exception) {
            Toast.makeText(this, "Open Phone settings and find Calling Accounts.", Toast.LENGTH_LONG).show()
        }
    }

    private fun requestReminderCall(title: String, message: String): Boolean {
        return try {
            val extras = Bundle().apply {
                putString(ReminderConnectionService.EXTRA_REMINDER_TITLE, title.ifBlank { "Reminder" })
                putString(ReminderConnectionService.EXTRA_SPEECH_LANGUAGE, "en")
                putString(ReminderConnectionService.EXTRA_SPOKEN_MESSAGE, message)
            }
            telecom.addNewIncomingCall(accountHandle, extras)
            true
        } catch (error: Exception) {
            runOnUiThread {
                Toast.makeText(this, "Could not start reminder call: ${error.message}", Toast.LENGTH_LONG).show()
            }
            false
        }
    }

    inner class RemindoBridge {
        @JavascriptInterface
        fun getRequiredPermissionStatus(): String {
            val phoneStateGranted = android.os.Build.VERSION.SDK_INT < 23 ||
                checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            val notificationsGranted =
                android.os.Build.VERSION.SDK_INT < 33 ||
                    checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
            val exactAlarmsGranted =
                android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S ||
                    (getSystemService(android.app.AlarmManager::class.java)?.canScheduleExactAlarms() == true)
            // Check both Telecom status APIs independently. Some Android/OEM
            // builds deny getPhoneAccount() while still allowing the enabled
            // account list query. A single shared try/catch would skip the
            // second check and incorrectly keep the setup gate locked.
            val enabledByPhoneAccount = try {
                telecom.getPhoneAccount(accountHandle)?.isEnabled == true
            } catch (_: Exception) {
                false
            }
            val enabledByCallCapableList = try {
                telecom.callCapablePhoneAccounts.contains(accountHandle)
            } catch (_: Exception) {
                false
            }
            val callingAccountEnabled = enabledByPhoneAccount || enabledByCallCapableList
            return JSONObject()
                .put("notifications", notificationsGranted)
                .put("exactAlarms", exactAlarmsGranted)
                .put("phoneState", phoneStateGranted)
                .put("callingAccount", callingAccountEnabled)
                .toString()
        }

        @JavascriptInterface
        fun requestNotificationPermission(): Boolean {
            runOnUiThread {
                if (android.os.Build.VERSION.SDK_INT < 33 ||
                    checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
                ) {
                    notifyPermissionStatusChanged()
                    return@runOnUiThread
                }
                val prefs = getSharedPreferences("remindo_permission_setup", MODE_PRIVATE)
                if (!prefs.getBoolean("notification_prompt_attempted", false)) {
                    prefs.edit().putBoolean("notification_prompt_attempted", true).apply()
                    requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 913)
                } else {
                    try {
                        startActivity(
                            Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
                        )
                    } catch (_: Exception) {
                        openApplicationSettings()
                    }
                }
            }
            return true
        }

        @JavascriptInterface
        fun requestPhoneStatePermission(): Boolean {
            runOnUiThread {
                if (android.os.Build.VERSION.SDK_INT < 23 ||
                    checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
                ) {
                    notifyPermissionStatusChanged()
                } else {
                    requestPermissions(arrayOf(android.Manifest.permission.READ_PHONE_STATE), 914)
                }
            }
            return true
        }

        @JavascriptInterface
        fun openExactAlarmPermissionSettings(): Boolean {
            runOnUiThread {
                if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) {
                    notifyPermissionStatusChanged()
                    return@runOnUiThread
                }
                try {
                    startActivity(
                        Intent(
                            android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            Uri.parse("package:$packageName")
                        )
                    )
                } catch (_: Exception) {
                    openApplicationSettings()
                }
            }
            return true
        }

        @JavascriptInterface
        fun openCallingAccountSetup(): Boolean {
            runOnUiThread { registerAccount(openSettings = true) }
            return true
        }

        private fun openApplicationSettings() {
            try {
                startActivity(
                    Intent(
                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:$packageName")
                    )
                )
            } catch (error: Exception) {
                android.util.Log.e("RemindoPermissions", "Could not open app settings", error)
            }
        }

        @JavascriptInterface
        fun getInstallIdentity(): String {
            val identity = InstallIdentity.get(this@MainActivity)
            return JSONObject()
                .put("installationId", identity.installationId)
                .put("firstInstalledAt", identity.firstInstalledAt)
                .put("appVersion", identity.appVersion)
                .put("storageScope", "this-device-installation")
                .toString()
        }

        @JavascriptInterface
        fun getReminders(): String = JSONArray().also { array ->
            ReminderStore.all(this@MainActivity).forEach { item ->
                array.put(JSONObject().apply {
                    put("id", item.id); put("title", item.title); put("timeMillis", item.timeMillis)
                    put("language", item.language); put("repeat", item.repeat); put("enabled", item.enabled)
                    put("description", item.description)
                })
            }
        }.toString()

        @JavascriptInterface
        fun replaceReminders(raw: String): String {
            return try {
                val old = ReminderStore.all(this@MainActivity)
                val parsed = JSONArray(raw)
                val next = mutableListOf<ReminderItem>()
                for (i in 0 until parsed.length()) {
                    val o = parsed.getJSONObject(i)
                    next.add(ReminderItem(
                        id = o.optString("id"),
                        title = o.optString("title"),
                        timeMillis = o.optLong("timeMillis"),
                        language = o.optString("language", "en"),
                        repeat = o.optString("repeat", "None"),
                        enabled = o.optBoolean("enabled", true),
                        description = o.optString("description", "")
                    ))
                }
                ReminderStore.saveAll(this@MainActivity, next)
                old.filter { previous -> next.none { it.id == previous.id && it.enabled } }
                    .forEach { ReminderStore.cancel(this@MainActivity, it.id) }
                next.filter { it.enabled }.forEach { ReminderStore.schedule(this@MainActivity, it) }
                getReminders()
            } catch (error: Exception) {
                JSONObject().put("error", error.message ?: "Unable to save reminders").toString()
            }
        }

        @JavascriptInterface
        fun getTodos(): String = JSONArray().also { array ->
            TodoStore.all(this@MainActivity).forEach { item ->
                array.put(JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("completed", item.completed)
                    put("createdAt", item.createdAt)
                    if (item.dueAt != null) put("dueAt", item.dueAt)
                })
            }
        }.toString()

        @JavascriptInterface
        fun replaceTodos(raw: String): String {
            return try {
                val parsed = JSONArray(raw)
                val normalized = JSONArray()
                for (i in 0 until parsed.length()) {
                    val item = parsed.getJSONObject(i)
                    val id = item.optString("id").trim()
                    val title = item.optString("title").trim()
                    if (id.isNotBlank() && title.isNotBlank()) {
                        normalized.put(JSONObject().apply {
                            put("id", id)
                            put("title", title)
                            put("completed", item.optBoolean("completed", false))
                            put("createdAt", item.optLong("createdAt", System.currentTimeMillis()))
                            if (item.has("dueAt") && !item.isNull("dueAt")) put("dueAt", item.optLong("dueAt"))
                        })
                    }
                }
                DurableJsonStore.write(this@MainActivity, "todos", normalized.toString())
                getTodos()
            } catch (error: Exception) {
                JSONObject().put("error", error.message ?: "Unable to save tasks").toString()
            }
        }

        @JavascriptInterface
        fun getCallHistory(): String = DurableJsonStore.read(this@MainActivity, "call-history", "[]")

        @JavascriptInterface
        fun replaceCallHistory(raw: String): String {
            return try {
                val parsed = JSONArray(raw)
                val normalized = JSONArray()
                val start = (parsed.length() - 200).coerceAtLeast(0)
                for (i in start until parsed.length()) {
                    val item = parsed.getJSONObject(i)
                    val id = item.optString("id").trim()
                    if (id.isNotBlank()) {
                        normalized.put(JSONObject().apply {
                            put("id", id)
                            put("title", item.optString("title", "Reminder"))
                            put("message", item.optString("message", ""))
                            put("source", item.optString("source", "reminder"))
                            put("status", item.optString("status", "ringing"))
                            put("calledAt", item.optLong("calledAt", System.currentTimeMillis()))
                            if (item.has("durationSeconds") && !item.isNull("durationSeconds")) {
                                put("durationSeconds", item.optLong("durationSeconds").coerceAtLeast(0))
                            }
                        })
                    }
                }
                DurableJsonStore.write(this@MainActivity, "call-history", normalized.toString())
                getCallHistory()
            } catch (error: Exception) {
                JSONObject().put("error", error.message ?: "Unable to save call history").toString()
            }
        }

        @JavascriptInterface
        fun getAutomations(): String = JSONArray().also { array ->
            AutomationStore.all(this@MainActivity).forEach { item ->
                array.put(JSONObject().apply {
                    put("id", item.id); put("type", item.type); put("title", item.title)
                    put("city", item.city); put("hour", item.hour); put("minute", item.minute)
                    put("language", item.language); put("enabled", item.enabled)
                    put("category", item.category); put("subtitle", item.subtitle)
                    put("mealTiming", item.mealTiming)
                    put("days", JSONArray(item.days))
                })
            }
        }.toString()

        @JavascriptInterface
        fun replaceAutomations(raw: String): String {
            return try {
                val old = AutomationStore.all(this@MainActivity)
                val parsed = JSONArray(raw)
                val next = mutableListOf<AutomationItem>()
                for (i in 0 until parsed.length()) {
                    val o = parsed.getJSONObject(i)
                    val days = mutableListOf<Int>()
                    val dayArray = o.optJSONArray("days")
                    if (dayArray != null) for (j in 0 until dayArray.length()) {
                        val day = dayArray.optInt(j, -1)
                        if (day in 0..6 && day !in days) days.add(day)
                    }
                    next.add(AutomationItem(
                        id = o.optString("id"), type = o.optString("type", AutomationStore.TYPE_REMINDER),
                        title = o.optString("title"), city = o.optString("city"),
                        hour = o.optInt("hour", 8).coerceIn(0, 23),
                        minute = o.optInt("minute", 0).coerceIn(0, 59),
                        language = o.optString("language", "en"), enabled = o.optBoolean("enabled", true),
                        category = o.optString("category", "auto"),
                        subtitle = o.optString("subtitle", ""),
                        mealTiming = o.optString("mealTiming", ""),
                        days = days
                    ))
                }
                old.forEach { previous ->
                    if (next.none { it.id == previous.id }) AutomationStore.delete(this@MainActivity, previous.id)
                }
                next.forEach { AutomationStore.save(this@MainActivity, it) }
                getAutomations()
            } catch (error: Exception) {
                JSONObject().put("error", error.message ?: "Unable to save automations").toString()
            }
        }

        @JavascriptInterface
        fun getWeatherSettings(): String {
            val prefs = getSharedPreferences(WeatherAlarmReceiver.PREFS, MODE_PRIVATE)
            return JSONObject().put("city", prefs.getString(WeatherAlarmReceiver.KEY_CITY, "") ?: "")
                .put("language", prefs.getString(WeatherAlarmReceiver.KEY_LANGUAGE, "en") ?: "en")
                .put("enabled", prefs.getBoolean(WeatherAlarmReceiver.KEY_ENABLED, false)).toString()
        }

        @JavascriptInterface
        fun saveWeatherSettings(raw: String): String {
            return try {
                val o = JSONObject(raw)
                val city = o.optString("city", "").trim()
                val enabled = o.optBoolean("enabled", false)
                val prefs = getSharedPreferences(WeatherAlarmReceiver.PREFS, MODE_PRIVATE)
                prefs.edit().putString(WeatherAlarmReceiver.KEY_CITY, city)
                    .putString(WeatherAlarmReceiver.KEY_LANGUAGE, o.optString("language", "en"))
                    .putBoolean(WeatherAlarmReceiver.KEY_ENABLED, enabled).apply()
                if (enabled && city.isNotBlank()) WeatherAlarmReceiver.scheduleNext(this@MainActivity)
                else WeatherAlarmReceiver.cancelScheduled(this@MainActivity)
                getWeatherSettings()
            } catch (error: Exception) {
                JSONObject().put("error", error.message ?: "Unable to save weather settings").toString()
            }
        }

        @SuppressLint("MissingPermission")
        @JavascriptInterface
        fun isCallingAccountEnabled(): Boolean {
            return try {
                telecom.callCapablePhoneAccounts.contains(accountHandle)
            } catch (_: SecurityException) {
                // Some Android builds restrict this Telecom status query.
                // Do not let it prevent the React Settings screen from rendering.
                false
            } catch (_: Exception) {
                false
            }
        }

        @JavascriptInterface
        fun openVoicePicker(): Boolean {
            runOnUiThread { showVoicePicker() }
            return true
        }

        @JavascriptInterface
        fun getVoiceSettings(): String {
            val prefs = getSharedPreferences("call_reminder_settings", MODE_PRIVATE)
            val voiceName = prefs.getString("english_voice_name", null)
            return JSONObject().put("voiceName", voiceName ?: JSONObject.NULL)
                .put("voiceLabel", prefs.getString("english_voice_label", "Automatic device voice") ?: "Automatic device voice")
                .toString()
        }

        @JavascriptInterface
        fun saveVoiceSettings(raw: String): String {
            return try {
                val o = JSONObject(raw)
                getSharedPreferences("call_reminder_settings", MODE_PRIVATE).edit()
                    .putString("english_voice_name", if (o.isNull("voiceName")) null else o.optString("voiceName"))
                    .putString("english_voice_label", o.optString("voiceLabel", "Automatic device voice"))
                    .apply()
                getVoiceSettings()
            } catch (error: Exception) {
                JSONObject().put("error", error.message ?: "Unable to save voice settings").toString()
            }
        }

        @JavascriptInterface
        fun speakText(text: String, rate: Float, pitch: Float, utteranceId: String): Boolean {
            val cleanText = text.trim().take(4000)
            if (cleanText.isBlank()) return false
            val request = PendingWebSpeech(
                text = cleanText,
                rate = rate.coerceIn(0.5f, 2.0f),
                pitch = pitch.coerceIn(0.5f, 2.0f),
                utteranceId = utteranceId.ifBlank { "remindo-${System.currentTimeMillis()}" }.take(100)
            )
            val speakWithNeuralVoice = {
                val sid = getSharedPreferences("call_reminder_settings", MODE_PRIVATE)
                    .getInt("kitten_voice_sid", 0)
                val accepted = KittenVoiceEngine.speak(
                    this@MainActivity,
                    request.text,
                    sid,
                    speed = request.rate.coerceIn(0.8f, 1.2f),
                    usage = android.media.AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY,
                    onStart = { dispatchWebSpeechEvent("start", request.utteranceId) },
                    onComplete = { dispatchWebSpeechEvent("done", request.utteranceId) },
                    onError = { error ->
                        android.util.Log.e("RemindoKittenTTS", "Neural speech failed: $error")
                        dispatchWebSpeechEvent("error", request.utteranceId)
                    }
                )
                if (!accepted) {
                    android.util.Log.e("RemindoKittenTTS", "Neural voice engine rejected speech request")
                    dispatchWebSpeechEvent("error", request.utteranceId)
                }
            }

            if (KittenVoiceEngine.isModelReady(this@MainActivity)) {
                speakWithNeuralVoice()
            } else {
                KittenVoiceEngine.download(
                    this@MainActivity,
                    onProgress = {},
                    onComplete = { speakWithNeuralVoice() },
                    onError = { error ->
                        android.util.Log.e("RemindoKittenTTS", "Could not prepare neural voice: $error")
                        dispatchWebSpeechEvent("error", request.utteranceId)
                    }
                )
            }
            // Do not silently switch to Android/WebView's computer voice.
            return true
        }

        @JavascriptInterface
        fun stopSpeech() {
            stopWebSpeechEngine()
        }

        @JavascriptInterface
        fun requestIncomingCall(title: String, spokenMessage: String): Boolean =
            requestReminderCall(title, spokenMessage)

        @JavascriptInterface
        fun testWeatherCall(city: String): Boolean {
            val trimmed = city.trim()
            if (trimmed.isBlank()) return false
            WeatherAlarmReceiver.fetchAndCall(this@MainActivity, trimmed, "en")
            return true
        }

        @JavascriptInterface
        fun openCallingAccounts(): Boolean {
            runOnUiThread { openCallingAccountsSettings() }
            return true
        }

        @JavascriptInterface
        fun registerCallingAccount(): Boolean {
            runOnUiThread { registerAccount(openSettings = true) }
            return true
        }

        @JavascriptInterface
        fun getUserAccount(): String {
            // Migrate the previous SharedPreferences account exactly once.
            if (!DurableJsonStore.exists(this@MainActivity, "user-account")) {
                val legacy = getSharedPreferences("call_reminder_user_account", MODE_PRIVATE)
                val firstName = legacy.getString("first_name", "") ?: ""
                val phoneNumber = legacy.getString("phone_number", "") ?: ""
                val email = legacy.getString("email", "") ?: ""
                if (firstName.isNotBlank() && phoneNumber.isNotBlank() && email.isNotBlank()) {
                    val migrated = JSONObject()
                        .put("firstName", firstName.trim())
                        .put("phoneNumber", phoneNumber.trim())
                        .put("email", email.trim().lowercase(Locale.ROOT))
                        .put("createdAt", legacy.getLong("created_at", System.currentTimeMillis()))
                    DurableJsonStore.write(this@MainActivity, "user-account", migrated.toString())
                }
            }

            val raw = DurableJsonStore.read(this@MainActivity, "user-account", "")
            if (raw.isBlank()) return ""
            return try {
                val account = JSONObject(raw)
                val firstName = account.optString("firstName", "").trim()
                val phoneNumber = account.optString("phoneNumber", "").trim()
                val email = account.optString("email", "").trim().lowercase(Locale.ROOT)
                val city = account.optString("city", "").trim()
                if (firstName.isBlank() || phoneNumber.isBlank() || email.isBlank()) return ""
                JSONObject()
                    .put("firstName", firstName)
                    .put("phoneNumber", phoneNumber)
                    .put("email", email)
                    .put("city", city)
                    .put("createdAt", account.optLong("createdAt", System.currentTimeMillis()))
                    .toString()
            } catch (_: Exception) {
                ""
            }
        }

        @JavascriptInterface
        fun saveUserAccount(raw: String): String {
            return try {
                val o = JSONObject(raw)
                val firstName = o.optString("firstName", "").trim()
                val phoneNumber = o.optString("phoneNumber", "").trim()
                val email = o.optString("email", "").trim().lowercase(Locale.ROOT)
                val city = o.optString("city", "").trim()
                require(firstName.isNotBlank() && phoneNumber.isNotBlank() && email.isNotBlank() && city.isNotBlank()) {
                    "Name, phone number, email and city are required"
                }
                val createdAt = o.optLong("createdAt", System.currentTimeMillis())
                val account = JSONObject()
                    .put("firstName", firstName)
                    .put("phoneNumber", phoneNumber)
                    .put("email", email)
                    .put("city", city)
                    .put("createdAt", createdAt)
                // AtomicFile + fsync: do not report account creation until committed.
                DurableJsonStore.write(this@MainActivity, "user-account", account.toString())
                getUserAccount()
            } catch (error: Exception) {
                JSONObject().put("error", error.message ?: "Unable to save user account").toString()
            }
        }
    }
}
