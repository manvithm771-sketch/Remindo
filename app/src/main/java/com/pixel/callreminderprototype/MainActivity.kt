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

        // Web contents debugging is available only in debug builds, never release builds.
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)

        val assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        webView = WebView(this).apply {
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true

            // The app is served through WebViewAssetLoader, not file:// or content://.
            // Keep direct local-file/provider access disabled to reduce WebView attack surface.
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.allowFileAccessFromFileURLs = false
            settings.allowUniversalAccessFromFileURLs = false
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.safeBrowsingEnabled = true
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
                    notifyWebInternetState()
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
                    val uri = request?.url ?: return true
                    val trustedLocalPage =
                        uri.scheme == "https" &&
                        uri.host == "appassets.androidplatform.net" &&
                        uri.path?.startsWith("/assets/www/") == true

                    // Only the bundled app may remain inside this WebView.
                    if (trustedLocalPage) return false

                    // Open HTTPS links only from top-level navigation in the external browser.
                    // Block HTTP, custom schemes, and all attempts to navigate subframes.
                    if (request.isForMainFrame && uri.scheme == "https") {
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW, uri))
                        } catch (_: Exception) {
                            // Keep the untrusted destination out of the app WebView.
                        }
                    }
                    return true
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
        setContentView(rootLayout)
        ReminderNotification.createChannel(this)
        initializeWebSpeechEngine()

        // The UI is bundled locally and must load even while offline. The React
        // app displays the existing offline page based on this native network state.
        appPageRequested = true
        webView.loadUrl("https://appassets.androidplatform.net/assets/www/index.html")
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
        if (!::webView.isInitialized) return
        notifyWebInternetState(available)
    }

    private fun notifyWebInternetState(available: Boolean = isValidatedInternetAvailable()) {
        if (!::webView.isInitialized) return
        webView.post {
            val value = if (available) "true" else "false"
            webView.evaluateJavascript(
                "window.dispatchEvent(new CustomEvent('remindo-network-changed',{detail:{available:$value}}));",
                null
            )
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
        val selected = voices.firstOrNull { it.name == savedName && hasMaleVoiceHint(it.name) }
            ?: voices.firstOrNull { hasMaleVoiceHint(it.name) }
            ?: voices.firstOrNull()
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
        runOnUiThread { webSpeechTts?.stop() }
    }

    private fun showVoicePicker() {
        val engine = webSpeechTts
        if (engine == null || !webSpeechTtsReady) {
            Toast.makeText(this, "Android Text-to-Speech is still initializing. Try again shortly.", Toast.LENGTH_LONG).show()
            initializeWebSpeechEngine()
            return
        }

        val voices = engine.voices
            ?.filter { it.locale.language == "en" }
            ?.sortedWith(
                compareByDescending<android.speech.tts.Voice> { hasMaleVoiceHint(it.name) }
                    .thenByDescending { !it.isNetworkConnectionRequired }
                    .thenByDescending { it.quality }
                    .thenByDescending { it.locale.country == "IN" }
                    .thenBy { it.name }
            )
            .orEmpty()
        if (voices.isEmpty()) {
            Toast.makeText(this, "No English voices are installed in Android Text-to-Speech. Install one in Android settings.", Toast.LENGTH_LONG).show()
            return
        }

        val prefs = getSharedPreferences("call_reminder_settings", MODE_PRIVATE)
        val savedName = prefs.getString("english_voice_name", null)
        var selectedIndex = voices.indexOfFirst { it.name == savedName && hasMaleVoiceHint(it.name) }
            .let { if (it >= 0) it else voices.indexOfFirst { voice -> hasMaleVoiceHint(voice.name) }.let { male -> if (male >= 0) male else 0 } }
        val labels = voices.map { voice ->
            val locale = voice.locale.getDisplayName(Locale.getDefault())
            val network = if (voice.isNetworkConnectionRequired) " · Online" else " · Offline"
            "${voice.name} ($locale)$network"
        }.toTypedArray()

        val dialog = AlertDialog.Builder(this)
            .setTitle("Choose Android English voice")
            .setSingleChoiceItems(labels, selectedIndex) { _, which -> selectedIndex = which }
            .setNeutralButton("Preview", null)
            .setPositiveButton("Use voice", null)
            .setNegativeButton("Cancel", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                val voice = voices[selectedIndex]
                engine.voice = voice
                engine.setLanguage(voice.locale)
                engine.setSpeechRate(0.96f)
                engine.setPitch(1.0f)
                engine.speak(
                    "Hello. This is a preview of your selected Android Text-to-Speech voice.",
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "remindo-voice-preview"
                )
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val voice = voices[selectedIndex]
                prefs.edit()
                    .putString("english_voice_name", voice.name)
                    .putString("english_voice_label", labels[selectedIndex])
                    .apply()
                configureWebSpeechEngine()
                dialog.dismiss()
                webView.evaluateJavascript(
                    "window.dispatchEvent(new Event('remindo-voice-updated'))", null
                )
                Toast.makeText(this, "Android Text-to-Speech voice selected", Toast.LENGTH_SHORT).show()
            }
        }
        dialog.show()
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
        if (title.length > 120 || message.isBlank() || message.length > 4000) return false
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
        // The bridge is an input boundary between the bundled React UI and Android.
        // Reject unexpectedly large payloads before parsing or writing them to disk.
        private fun requirePayloadSize(raw: String, maxChars: Int) {
            require(raw.length <= maxChars) { "Request is too large" }
        }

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
            // The enabled-account list is the authoritative user-enabled
            // state for a call-provider account. Query it only after the
            // required runtime permission has been granted; getPhoneAccount()
            // can require a different phone-number permission on newer Android.
            val callingAccountEnabled = if (!phoneStateGranted) {
                false
            } else {
                try {
                    telecom.callCapablePhoneAccounts.contains(accountHandle)
                } catch (_: SecurityException) {
                    false
                } catch (_: Exception) {
                    false
                }
            }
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
                requirePayloadSize(raw, 512 * 1024)
                val parsed = JSONArray(raw)
                require(parsed.length() <= 500) { "Too many reminders" }
                val next = mutableListOf<ReminderItem>()
                for (i in 0 until parsed.length()) {
                    val o = parsed.getJSONObject(i)
                    val id = o.optString("id")
                    val title = o.optString("title")
                    val language = o.optString("language", "en")
                    val repeat = o.optString("repeat", "None")
                    val description = o.optString("description", "")
                    require(id.isNotBlank() && id.length <= 128) { "Invalid reminder ID" }
                    require(title.isNotBlank() && title.length <= 160) { "Invalid reminder title" }
                    require(language.length <= 20 && repeat.length <= 32) { "Invalid reminder settings" }
                    require(description.length <= 1000) { "Reminder description is too long" }
                    next.add(ReminderItem(
                        id = id,
                        title = title,
                        timeMillis = o.optLong("timeMillis"),
                        language = language,
                        repeat = repeat,
                        enabled = o.optBoolean("enabled", true),
                        description = description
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
                requirePayloadSize(raw, 512 * 1024)
                val parsed = JSONArray(raw)
                require(parsed.length() <= 1000) { "Too many tasks" }
                val normalized = JSONArray()
                for (i in 0 until parsed.length()) {
                    val item = parsed.getJSONObject(i)
                    val id = item.optString("id").trim()
                    val title = item.optString("title").trim()
                    require(id.length <= 128 && title.length <= 500) { "Task fields are too long" }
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
                requirePayloadSize(raw, 512 * 1024)
                val old = AutomationStore.all(this@MainActivity)
                val parsed = JSONArray(raw)
                require(parsed.length() <= 250) { "Too many automations" }
                val next = mutableListOf<AutomationItem>()
                for (i in 0 until parsed.length()) {
                    val o = parsed.getJSONObject(i)
                    require(o.optString("id").isNotBlank() && o.optString("id").length <= 128) { "Invalid automation ID" }
                    require(o.optString("title").length <= 160) { "Automation title is too long" }
                    require(o.optString("city").length <= 120) { "City name is too long" }
                    require(o.optString("subtitle", "").length <= 500) { "Automation subtitle is too long" }
                    require(o.optString("mealTiming", "").length <= 40) { "Meal timing is too long" }
                    require(o.optString("type", AutomationStore.TYPE_REMINDER).length <= 40) { "Invalid automation type" }
                    require(o.optString("category", "auto").length <= 40) { "Invalid automation category" }
                    require(o.optString("language", "en").length <= 20) { "Invalid automation language" }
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
                requirePayloadSize(raw, 8 * 1024)
                val o = JSONObject(raw)
                val city = o.optString("city", "").trim()
                val language = o.optString("language", "en")
                require(city.length <= 120 && language.length <= 20) { "Invalid weather settings" }
                val enabled = o.optBoolean("enabled", false)
                val prefs = getSharedPreferences(WeatherAlarmReceiver.PREFS, MODE_PRIVATE)
                prefs.edit().putString(WeatherAlarmReceiver.KEY_CITY, city)
                    .putString(WeatherAlarmReceiver.KEY_LANGUAGE, language)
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
                requirePayloadSize(raw, 8 * 1024)
                val o = JSONObject(raw)
                val voiceName = if (o.isNull("voiceName")) null else o.optString("voiceName")
                val voiceLabel = o.optString("voiceLabel", "Automatic device voice")
                require((voiceName?.length ?: 0) <= 200 && voiceLabel.length <= 240) { "Voice settings are too long" }
                getSharedPreferences("call_reminder_settings", MODE_PRIVATE).edit()
                    .putString("english_voice_name", voiceName)
                    .putString("english_voice_label", voiceLabel)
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
            runOnUiThread {
                if (!webSpeechTtsReady) {
                    pendingWebSpeech = request
                    initializeWebSpeechEngine()
                } else {
                    speakWithWebSpeechEngine(request)
                }
            }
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
            if (trimmed.isBlank() || trimmed.length > 120) return false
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
                requirePayloadSize(raw, 16 * 1024)
                val o = JSONObject(raw)
                val firstName = o.optString("firstName", "").trim()
                val phoneNumber = o.optString("phoneNumber", "").trim()
                val email = o.optString("email", "").trim().lowercase(Locale.ROOT)
                val city = o.optString("city", "").trim()
                require(firstName.isNotBlank() && firstName.length <= 100 &&
                    phoneNumber.matches(Regex("^[0-9]{10}$")) &&
                    email.length <= 254 && email.contains("@") &&
                    city.isNotBlank() && city.length <= 120) {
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
