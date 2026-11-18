# Call Reminder Prototype

A minimal Android prototype that creates a **reminder-call experience through Android Telecom**.

## App purpose

This app's sole purpose is to present a reminder as an incoming-call-style alert on the device and, when answered, speak the reminder aloud.

**It does not place real telephone calls.** It does not dial phone numbers or connect to a mobile network call.

## Privacy and permissions

- The Android manifest intentionally declares **no runtime or dangerous permissions**.
- The app does not request access to contacts, call logs, SMS, location, camera, microphone, photos, or files.
- The app does not include internet permission or send user data to a server.
- The app registers a managed Android Telecom phone account so Android can present the reminder-call UI.
- Android's protected `BIND_TELECOM_CONNECTION_SERVICE` service binding is used so Telecom can bind to the app's `ConnectionService`. This is not a runtime permission prompt.

Do not add permissions unless a future, explicitly requested feature requires them. If permissions are ever added, document the exact feature that needs each one.

## What this prototype tests

- Registers a managed phone account with `CAPABILITY_CALL_PROVIDER`.
- Requests one synthetic incoming-call connection through `TelecomManager.addNewIncomingCall()`.
- Uses Android TextToSpeech to speak the reminder after the user answers.
- Lets the user decline or end the reminder call using the device's call interface.

## Build

GitHub Actions workflow: **Build Call Reminder Prototype APK**.

Download the `Call-Reminder-Prototype-APK` artifact and install `app-debug.apk`.

## First test

1. Open the app.
2. Tap **Register reminder call account**.
3. Enable **Call Reminder Test** in Android/Samsung calling account settings if prompted.
4. Return to the app and tap **Refresh account status**.
5. If the account is enabled, tap **Send test incoming call**.
6. Test answering, speech, declining, and ending the reminder call.

## Important limitation

The app uses Android's managed Telecom API. Samsung decides how that connection is presented on the device. This prototype does not claim that Android will present it exactly like a real SIM call.
