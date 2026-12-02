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
import android.location.Criteria
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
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
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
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
    private var waitingForCityPermission = false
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

        // Draw the tan app window behind the visible Android status bar on every screen.
        // Edge-to-edge must be configured at the Window level (targetSdk 35).
        val remindoTan = android.graphics.Color.rgb(250, 223, 182)
        window.decorView.setBackgroundColor(remindoTan)
        window.statusBarColor = remindoTan
        if (android.os.Build.VERSION.SDK_INT >= 29) window.isStatusBarContrastEnforced = false
        window.navigationBarColor = android.graphics.Color.rgb(15, 15, 16)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            hide(WindowInsetsCompat.Type.navigationBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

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
        rootLayout.setBackgroundColor(android.graphics.Color.rgb(250, 223, 182))
        rootLayout.addView(
            webView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        setContentView(rootLayout)
        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { _, insets ->
            // Root background remains visible behind the status bar. Only the WebView
            // is offset, so React content starts below the clock/status icons.
            val topInset = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            val params = webView.layoutParams as FrameLayout.LayoutParams
            if (params.topMargin != topInset) {
                params.topMargin = topInset
                params.height = FrameLayout.LayoutParams.MATCH_PARENT
                webView.layoutParams = params
            }
            insets
        }
        ViewCompat.requestApplyInsets(rootLayout)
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
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            hide(WindowInsetsCompat.Type.navigationBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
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

    private fun dispatchCityError(message: String) {
        if (!::webView.isInitialized) return
        val detail = JSONObject().put("message", message).toString()
        webView.post {
            webView.evaluateJavascript(
                "window.dispatchEvent(new CustomEvent('remindo-city-error',{detail:$detail}));",
                null
            )
        }
    }

    private fun dispatchDetectedCity(city: String) {
        if (!::webView.isInitialized) return
        val detail = JSONObject().put("city", city).toString()
        webView.post {
            webView.evaluateJavascript(
                "window.dispatchEvent(new CustomEvent('remindo-city-detected',{detail:$detail}));",
                null
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun fetchCurrentCity() {
        try {
            val manager = getSystemService(LocationManager::class.java)
            val provider = manager.getBestProvider(Criteria().apply {
                accuracy = Criteria.ACCURACY_COARSE
                isCostAllowed = false
            }, true) ?: manager.getProviders(true).firstOrNull()
            if (provider == null) {
                dispatchCityError("Turn on device location and try again.")
                return
            }
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    try { manager.removeUpdates(this) } catch (_: Exception) {}
                    Thread {
                        try {
                            val addresses = Geocoder(this@MainActivity, Locale.getDefault())
                                .getFromLocation(location.latitude, location.longitude, 1)
                            val address = addresses?.firstOrNull()
                            val city = address?.locality
                                ?: address?.subLocality
                                ?: address?.subAdminArea
                                ?: address?.adminArea
                            runOnUiThread {
                                if (!city.isNullOrBlank()) dispatchDetectedCity(city)
                                else dispatchCityError("Could not identify the city. Please enter it manually.")
                            }
                        } catch (_: Exception) {
                            runOnUiThread {
                                dispatchCityError("Could not identify the city. Please enter it manually.")
                            }
                        }
                    }.start()
                }
                override fun onProviderDisabled(providerName: String) {
                    dispatchCityError("Turn on device location and try again.")
                }
            }
            manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
        } catch (_: SecurityException) {
            dispatchCityError("Location permission is required to detect your city.")
        } catch (_: Exception) {
            dispatchCityError("Unable to detect your location. Please enter your city manually.")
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
        if (requestCode == 915) {
            val granted = grantResults.isNotEmpty() && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (granted && waitingForCityPermission) fetchCurrentCity()
            else dispatchCityError("Location permission was not granted. You can enter your city manually.")
            waitingForCityPermission = false
        }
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
        fun requestCityLocation(): Boolean {
            runOnUiThread {
                val coarse = android.Manifest.permission.ACCESS_COARSE_LOCATION
                val fine = android.Manifest.permission.ACCESS_FINE_LOCATION
                val hasLocationPermission =
                    checkSelfPermission(coarse) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
                    checkSelfPermission(fine) == android.content.pm.PackageManager.PERMISSION_GRANTED
                if (hasLocationPermission) {
                    fetchCurrentCity()
                } else {
                    waitingForCityPermission = true
                    requestPermissions(arrayOf(coarse, fine), 915)
                }
            }
            return true
        }


        @JavascriptInterface
        fun setStatusBarBackground(colorHex: String) {
            val value = colorHex.trim()
            if (!Regex("^#[0-9A-Fa-f]{6}$").matches(value)) return
            val color = try { android.graphics.Color.parseColor(value) } catch (_: Exception) { return }
            runOnUiThread {
                if (::rootLayout.isInitialized) rootLayout.setBackgroundColor(color)
                window.statusBarColor = color
                WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars =
                    android.graphics.Color.luminance(color) > 0.5f
            }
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
                    if (item.completedOccurrenceAt != null) put("completedOccurrenceAt", item.completedOccurrenceAt)
                    put("hiddenFromHome", item.hiddenFromHome)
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
                        description = o.optString("description", ""),
                        completedOccurrenceAt = if (o.has("completedOccurrenceAt") && !o.isNull("completedOccurrenceAt")) o.optLong("completedOccurrenceAt") else null,
                        hiddenFromHome = o.optBoolean("hiddenFromHome", false)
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
        fun getProfileImage(): String {
            return try {
                DurableJsonStore.read(this@MainActivity, "profile-image", "")
            } catch (_: Exception) {
                ""
            }
        }

        @JavascriptInterface
        fun saveProfileImage(dataUrl: String): String {
            return try {
                require(dataUrl.startsWith("data:image/jpeg;base64,") && dataUrl.length <= 1_000_000) {
                    "Invalid or oversized profile photo"
                }
                DurableJsonStore.write(this@MainActivity, "profile-image", dataUrl)
                "saved"
            } catch (error: Exception) {
                android.util.Log.e("RemindoProfile", "Could not save profile photo", error)
                ""
            }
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
