# Resuma — Offline Resume-First Android Audio Player

A Material 3 **Tonal Dark & Waveform UX** Android MP3/audio player built with Kotlin, Jetpack Compose, and Jetpack Media3, complete with a built-in **GitHub Releases + `version.json` Auto-Update System**.

## Highlights (v2.1.0)
- **Built-In Auto-Update System (Android 7–15 / API 24–35):** Silently checks `version.json` (with GitHub Releases API fallback) on launch, shows a Tonal Dark update dialog with release notes and live download progress, handles `REQUEST_INSTALL_PACKAGES` permission smoothly on Android 8+, and installs via `FileProvider`—plus a manual **Check for Updates** card in Settings and a `.github/workflows/release-apk.yml` auto-release workflow.
- **Material 3 Tonal Dark Design System (WCAG AA):** Crafted around `#110E14` Surface, `#18141D` Low, `#211B28` Container, `#2B2434` High, and `#D8B4FE` Lavender Primary tokens, paired with a custom concentric-ripple adaptive launcher icon.
- **Interactive Waveform UX:** Tap or drag directly on deterministic audio waveforms in both the Home Resume Hero card and the full-screen Now Playing view.
- **Concentric Ripple Now Playing:** Full-screen player with animated concentric acoustic ripple artwork, Shuffle, Repeat (Off / All / One), configurable ±10s/15s/30s/60s skip, and a bottom utility pill for Playback Speed, Sleep Timer, Bookmarks, and Up Next Queue.
- **Automatic Per-File & Per-Folder Resume:** Pick up any audio file from the exact millisecond you left off with configurable 0s / 2s / 5s smart auto-rewind and instant app-launch restore.
- **Screen-Off & Lock Screen Controls:** Powered by Media3 `MediaSessionService`, custom lock screen skip buttons, `WAKE_LOCK`, and `onPlaybackResumption()` for Bluetooth/headset cold-start resume.
- **Quick Folders & Scoped Storage Library:** Horizontal Quick Folders bar with smart icons, folder pinning & hiding, instant search, and optional custom SD card / SAF folder picker.

## Build & Install (Android Studio)
1. Open **Android Studio** -> **Open** -> select the `ResumaMP3` folder.
2. Wait for Gradle Sync (requires JDK 17 and Android SDK 35).
3. Build an installable APK via **Build -> Build Bundle(s) / APK(s) -> Build APK(s)**.
4. Output APK: `app/build/outputs/apk/debug/app-debug.apk`.
