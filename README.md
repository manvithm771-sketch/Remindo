# Call Reminder Prototype

A minimal Android prototype that creates a **local reminder-call interface through Android Telecom**.

## App purpose

This app's sole purpose is to present a reminder as an incoming-call-style alert on the device and, when answered, speak the reminder aloud.

**It does not place real telephone calls.** It does not dial phone numbers or connect to a mobile network call. The reminder is a local simulated Telecom connection.

## Privacy and permissions

- The app manifest declares no `uses-permission` entries.
- The app does not request contacts, call logs, SMS, location, camera, microphone, photos, or file access.
- The app has no internet permission and does not send app data to a server.
- Speech uses an installed offline Android TextToSpeech voice. The app does not select network-dependent TTS voices.
- The app registers a managed Android Telecom phone account so Android can present the reminder-call UI.
- Android's protected `BIND_TELECOM_CONNECTION_SERVICE` service binding allows Telecom to bind to the app's `ConnectionService`. It is not a runtime permission prompt.

Do not add permissions unless a future, explicitly requested feature genuinely requires them. Document the exact feature for any permission added.

## What this prototype tests

- Registers a managed phone account with `CAPABILITY_CALL_PROVIDER`.
- Requests one local simulated incoming-call connection through `TelecomManager.addNewIncomingCall()`.
- Supplies a reminder display name, not a fabricated telephone number.
- Uses an installed offline Android TextToSpeech voice to speak after the user answers.
- Lets the user decline or end the reminder connection using the device's call interface.

## Build

GitHub Actions workflow: **Build Call Reminder Prototype APK**.

Download the `Call-Reminder-Prototype-APK` artifact and install `app-debug.apk`.

## First test

1. Open the app.
2. Tap **Register reminder call account**.
3. Enable **Call Reminder - Reminder Alerts** in Android/Samsung calling account settings if prompted.
4. Return to the app and tap **Refresh account status**.
5. If the account is enabled, tap **Send test incoming call**.
6. Test answering, speech, declining, and ending the reminder connection.

## Important limitation

The app uses Android's managed Telecom API to report a simulated incoming reminder connection. Samsung decides how that connection is presented. It is not a real SIM/mobile-network call. This Telecom behavior is necessary for the prototype's call-style interface and may still be reviewed by device security software.
