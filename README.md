# Live TV — Native Android Stremio Live TV Player

A native Android Live TV application built with **Kotlin**, **Jetpack Compose**, **AndroidX Media3 ExoPlayer**, **Room**, **DataStore**, **OkHttp**, **Moshi**, and **Coil** for connecting to Stremio-compatible Live TV add-ons.

## Highlights

- **Real Stremio Add-on Protocol**: Validates `manifest.json` (and legacy `stremio://` links), discovers Live TV catalogs (`tv`, `channel`), fetches optional `/meta/` details, and resolves `/stream/` sources on demand.
- **Built-in Media3 Video Player**: Direct HLS, DASH, MP4, and compatible HTTP/HTTPS playback with custom request headers, stream switching, audio/subtitle track pickers, aspect ratio modes, real EPG overlay (only when real `startTime`/`endTime` data exists), and error diagnostics.
- **Conservative Classification Engine**: Classifies country, language, quality, and genre independently using explicit evidence, routes uncertain channels to **Review Required**, and locks user-confirmed classifications across refreshes.
- **Android TV & Mobile Ready**: Left-side navigation rail with D-pad / channel-button remote support on TV, and compact bottom navigation + full drawer with swipe & landscape full-screen playback on mobile.

## Automatic APK Builds (GitHub Actions)

Every push to `main`/`master`, pull request, manual **Run workflow** dispatch, or version tag (`v*`) automatically runs `.github/workflows/android-build.yml`:

1. Sets up **JDK 21 (Temurin)**, **Gradle**, and **Android SDK Platform 37.0 + Build Tools 37.0.0**.
2. Restores `debug.keystore` from `debug.keystore.base64` (or generates a standard debug keystore automatically if absent).
3. Runs all unit and Robolectric tests (`:app:testDebugUnitTest`).
4. Builds and uploads **`LiveTV-debug.apk`** as a downloadable workflow artifact (`LiveTV-debug-apk`) — **no secrets required**.
5. If release signing secrets are configured, also builds and uploads **`LiveTV-release.apk`** (`LiveTV-release-apk`).
6. On `v*` tags (e.g., `v1.0.0`), automatically attaches built APKs to a **GitHub Release**.

### Optional: Signed Release APK Secrets

To enable automatic signed release APKs in GitHub Actions, go to **Settings → Secrets and variables → Actions** and add:

- `RELEASE_KEYSTORE_BASE64` — Base64-encoded contents of your upload `.jks` keystore (alias: `upload`).
- `RELEASE_STORE_PASSWORD` — Keystore password.
- `RELEASE_KEY_PASSWORD` — Key password.

## Local Build

```bash
# Restore or generate debug.keystore if needed, then:
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

Output APK: `app/build/outputs/apk/debug/app-debug.apk`
