# Remindo security baseline

## Controls implemented in the WebView security change

- WebView local file and content-provider access are disabled. The frontend is loaded through AndroidX WebViewAssetLoader.
- File-URL cross-origin access is disabled.
- Mixed HTTP/HTTPS content is blocked.
- Android WebView Safe Browsing is enabled.
- WebView debugging follows the build type: enabled for debug builds, disabled for release builds.
- WebView navigation stays on the bundled `https://appassets.androidplatform.net/assets/www/` origin. Top-level HTTPS links open outside the app; HTTP, custom schemes, and subframe navigations are blocked.
- A Content Security Policy restricts scripts to the bundled origin, disables frames and plugins, and permits only the required weather and registration service origins for network connections.
- Android cleartext traffic is disabled at the application level.
- The APK workflow uses read-only repository contents permission.
- Native JavaScript bridge write methods enforce request-size and collection-count limits, with field-length checks for reminder, task, automation, weather, voice, and account data. Incoming call text is bounded before Android Telecom receives it.

## Existing protections verified

- Android app backup is disabled.
- User data files are stored in the app-private internal files directory.
- Installation identity is stored in `noBackupFilesDir` and is a random app-generated identifier, not a hardware identifier.
- Weather API calls use HTTPS.

## Important remaining work

1. **Registration data privacy:** the account form sends name, email, phone number, and city to a Google Apps Script endpoint over HTTPS. The endpoint URL is present in the frontend and is not a secret or an authentication mechanism. Add clear consent and a privacy notice, restrict access to the destination Sheet, define retention/deletion procedures, and add server-side abuse controls.
2. **At-rest encryption:** local files are app-private and protected by Android's application sandbox/device encryption, but the JSON documents are not individually encrypted by Remindo. Evaluate Android Keystore-backed encryption for the account record and other sensitive fields, with a tested migration path.
3. **JavaScript bridge validation:** continue reviewing every `@JavascriptInterface` method. Enforce payload size limits, field length limits, valid identifiers, supported enum values, and safe scheduling ranges at the native boundary.
4. **Release pipeline:** create and protect a dedicated release-signing process. Keep signing keys outside the repository and never place passwords or keystore files in source control.
5. **Dependency and static analysis:** add dependency vulnerability checks, secret scanning, and Android static analysis to CI. Review findings before upgrading dependencies.
6. **Device testing:** verify WebView loading, weather requests, Google Sheets registration, file selection (if used), reminder calls, and offline behaviour on a physical Android device after each security change.

## Security change boundaries

This baseline intentionally does not change reminder logic, account fields, UI layout, data formats, or permissions. Security is layered; a passing build is not a penetration test or proof that the app is secure.
