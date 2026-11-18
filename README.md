# Call Reminder Prototype

A small Android experiment to test a **managed Android Telecom ConnectionService** on a Samsung phone.

## What this prototype tests

- Registers a managed phone account with `CAPABILITY_CALL_PROVIDER`.
- Requests one synthetic incoming-call connection through `TelecomManager.addNewIncomingCall()`.
- Uses the phone's configured calling experience if Android/Samsung accepts and routes this managed call.
- Records answer, decline, and disconnect callbacks in Android logs.

**No telephone call is placed.** This is a Telecom integration experiment, not a production reminder app.

## Build

GitHub Actions workflow: **Build Call Reminder Prototype APK**.

Download the `Call-Reminder-Prototype-APK` artifact and install `app-debug.apk`.

## First test

1. Open the app.
2. Tap **Register reminder call account**.
3. Check whether Android/Samsung requires enabling **Call Reminder Test** in phone account settings.
4. Return to the app and tap **Refresh account status**.
5. If the account is enabled, tap **Send test incoming call**.
6. Record exactly what Samsung displays.

## Important limitation

Android documentation requires a managed phone account to be registered and enabled by the user before Telecom can bind the app's `ConnectionService`. The exact UI Samsung chooses is an empirical device test. This prototype does not claim that Samsung will show its SIM-call screen.
