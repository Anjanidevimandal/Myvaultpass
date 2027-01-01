# MyVault
Password and finance manager. Works offline; optional encrypted cloud sync.

## Build
Open in Android Studio, or run `sh gradlew assembleDebug` (needs Android SDK 36).
APK: app/build/outputs/apk/debug/app-debug.apk

## Firebase setup (needed only for cloud sync)
1. Authentication > Sign-in method: enable Google.
2. Project settings > your app (com.myvault.app): add the SHA-1 from `sh gradlew signingReport`.
3. Download the new google-services.json into app/.
4. Create a Firestore database and publish firestore.rules.

## Security notes
- AES-256-GCM, key derived with PBKDF2-HMAC-SHA256 (600,000 iterations).
- A forgotten master password cannot be recovered.
- Sync is manual. The vault must stay under Firestore's 1 MB document limit.
- Not independently audited. Do not rely on it for important passwords until tested.
