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
2. **At-rest encryption:** app-owned JSON documents are now encrypted with AES-256-GCM using a non-exportable Android Keystore key. Existing plaintext JSON and legacy reminder, task, automation, account, weather and voice preferences migrate when first read; legacy preferences are cleared only after the encrypted copy is read back successfully. Authentication failures are surfaced instead of returning empty data. Physical-device migration and key-loss tests are still required.
3. **JavaScript bridge validation:** continue reviewing every `@JavascriptInterface` method. Enforce payload size limits, field length limits, valid identifiers, supported enum values, and safe scheduling ranges at the native boundary.
4. **Release pipeline:** create and protect a dedicated release-signing process. Keep signing keys outside the repository and never place passwords or keystore files in source control.
5. **Dependency and static analysis:** add dependency vulnerability checks, secret scanning, and Android static analysis to CI. Review findings before upgrading dependencies.
6. **Device testing:** verify WebView loading, weather requests, Google Sheets registration, file selection (if used), reminder calls, and offline behaviour on a physical Android device after each security change.



## Encrypted local storage implementation

- `DurableJsonStore` keeps documents in the app-private `filesDir/remindo-data/` directory and uses Android `AtomicFile` with file sync for crash-safe replacement.
- Each document is encrypted with AES-256-GCM (`AES/GCM/NoPadding`), a fresh 96-bit IV and a 128-bit authentication tag.
- The AES key is generated and held by Android Keystore; the key is not stored in the repository or alongside the encrypted documents.
- The document name is authenticated as GCM additional authenticated data, preventing a valid encrypted file from being silently substituted for a different document.
- Encrypted files carry a versioned header. Existing plaintext JSON is encrypted on first read. A failed decrypt or authentication check does not overwrite the source file or return an empty document.
- Reminder, to-do, automation, account, weather and voice settings use this encrypted store. Legacy SharedPreferences values are removed only after a successful encrypted write and read-back verification.
- The app remains local-first. Encryption and decryption occur on-device; no cloud storage or recurring service is introduced.
- Android app backup remains disabled. Users should understand that uninstalling Remindo or clearing its app data removes local records and the Keystore key; there is no cloud recovery mechanism.
- Non-sensitive installation identity and permission-onboarding flags remain in their existing app-private locations. They are not used as encryption keys.

## Security change boundaries

This baseline intentionally does not change reminder logic, account fields, UI layout, data formats, or permissions. Security is layered; a passing build is not a penetration test or proof that the app is secure.
