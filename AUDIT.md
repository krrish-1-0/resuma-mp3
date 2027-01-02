# ResumaMP3 — Phase 1 Audit

## 1. Framework, Platforms & Build Configuration
- **App Name:** Resuma (Offline Audio & MP3 Resume Player)
- **Package ID:** `com.resuma.mp3player` (preserved — never changed)
- **Platform:** Native Android (`compileSdk = 35`, `targetSdk = 35`, `minSdk = 24`)
- **Version:** `versionCode = 3`, `versionName = "2.1.0"`
- **Stack:** Kotlin, Jetpack Compose Material 3 (BOM `2025.01.01`), Jetpack Media3 (`1.5.1` ExoPlayer + `MediaSessionService` + `MediaButtonReceiver`), Room (`2.6.1` with KSP), DataStore Preferences (`1.1.1`), Coil (`2.7.0`), Coroutines + Guava bridge.
- **Git & Auto-Update:** `https://github.com/krrish-1-0/resuma-mp3.git`. Uses `AppUpdater.kt` + root `version.json` + `.github/workflows/release-apk.yml` (builds `Resuma-${TAG}-debug.apk` on `v*` tag push and publishes GitHub Release).

## 2. Complete Inventory (Zero Feature Loss Contract)
### Screens & Flows
1. **Permission Gate (`MainActivity.kt`):** Requests `READ_MEDIA_AUDIO` (+ `POST_NOTIFICATIONS` on API 33+) or `READ_EXTERNAL_STORAGE` on API <= 32, plus SAF custom folder picker (`OpenDocumentTree`).
2. **Home Tab (`HomeTab` in `MainTabs.kt`):** Hero Resume Card with interactive `WaveformSeekBar`, quick play/pause/resume, recently played tracks, quick folders strip, library rescan action.
3. **Folders Tab (`FoldersTab` in `MainTabs.kt`):** Folder list with pin/hide controls, folder detail view, custom SAF folder import, per-folder resume.
4. **All Tracks Tab (`AllTracksTab` in `MainTabs.kt`):** Searchable/filterable track list with per-track progress indicators and completion badges.
5. **Settings Tab (`SettingsTab` in `MainTabs.kt`):** Theme mode (`DARK` / `LIGHT` / `SYSTEM`), skip interval, playback preferences, Check for Updates card with live download progress and one-tap APK installer.
6. **Now Playing Screen (`NowPlayingScreen.kt`):** Concentric ripple artwork, full `WaveformSeekBar`, skip back/forward (`SkipSecondsButton`), play/pause, previous/next, shuffle, repeat, playback speed dialog, sleep timer (minutes + end-of-track), A-B loop, timestamped bookmarks (add/list/delete), queue bottom sheet, audio format pill.
7. **Persistent Mini Player (`MiniPlayerBar` in `TrackComponents.kt`):** Docked above bottom navigation bar with progress indicator and quick controls.
8. **Background Service (`PlaybackService.kt`):** `MediaSessionService` with `foregroundServiceType="mediaPlayback"` and `MediaButtonReceiver` for lock-screen / headset controls.
9. **External Intent Handler (`MainActivity.kt`):** `ACTION_VIEW` for `audio/*` (`content://` / `file://`).

### Permissions (`AndroidManifest.xml`)
- `READ_MEDIA_AUDIO`, `READ_EXTERNAL_STORAGE` (maxSdk 32), `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `POST_NOTIFICATIONS`, `WAKE_LOCK`, `INTERNET`, `ACCESS_NETWORK_STATE`, `REQUEST_INSTALL_PACKAGES`. No new permissions will be added.

### Saved Data
- Room DB (`AppDatabase`: `AudioTrackEntity`, `BookmarkEntity`, folder metadata).
- DataStore (`PlaybackPrefsStore` / `UserPrefs`: theme mode, skip seconds, last track, playback speed).

## 3. Defects & UX/Accessibility Findings
1. **Critical Light Mode Contrast Failure (`MainTabs.kt`, `NowPlayingScreen.kt`, `TrackComponents.kt`, `WaveformComponents.kt`, `MainActivity.kt`):**
   - Although `ResumaTheme` defines both `TonalDarkPalette` and `TonalLightPalette`, all major UI surfaces hardcode dark-only `ResumaColors.Surface` (`#110E14`), `ResumaColors.Container` (`#211B28`), `ResumaColors.High` (`#2B2434`), `ResumaColors.Low` (`#18141D`), `ResumaColors.Outline` (`#352C40`), `ResumaColors.WaveformInactive` (`#473D54`), and raw dark hexes (`Color(0xFF282034)`, `Color(0xFF1A1522)`, `Color(0xFF1A1423)`, `Color(0xFF281E38)`, `Color(0xFF130F18)`).
   - In Light Mode, dark `onSurface` text (`#1A1520`) renders directly on top of hardcoded dark surfaces (`#211B28` / `#1A1423`), breaking legibility and failing WCAG 2.2 AA 4.5:1 contrast.
2. **State Loss on Rotation / Theme Switch (`MainActivity.kt`):**
   - `selectedTab`, `selectedFolderPath`, and `showNowPlaying` use `remember` instead of `rememberSaveable`, resetting navigation on configuration changes.
3. **Accessibility & TalkBack Gaps (`MainTabs.kt`, `TrackComponents.kt`, `NowPlayingScreen.kt`):**
   - Screen titles lack `semantics { heading() }`.
   - `TrackRowItem` and `MiniPlayerBar` lack `Role.Button` semantics and explicit `heightIn(min = 48.dp)` guarantees.
4. **Emulator / Live Device QA Gap:** No Android emulator or ADB-connected device is installed on this host.
