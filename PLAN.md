# ResumaMP3 — Phase 3 Redesign Plan

Ranked by highest user benefit while preserving 100% of existing playback, Media3, Room, DataStore, SAF, bookmark, A-B loop, sleep timer, and auto-update functionality.

## Priority 1 — Full Light & Dark Mode Tokenization Across All Screens & Components
- Replace every hardcoded dark `ResumaColors.*` and raw dark hex (`Color(0xFF282034)`, `Color(0xFF1A1522)`, `Color(0xFF1A1423)`, `Color(0xFF281E38)`, `Color(0xFF130F18)`) across:
  - `MainActivity.kt` (bottom nav, update dialog)
  - `MainTabs.kt` (Hero Resume card, Folders tab cards, All Tracks search/chips, Settings cards)
  - `NowPlayingScreen.kt` (backdrop gradient, overflow dropdown menu, control surfaces, dialogs/sheets)
  - `TrackComponents.kt` (`TrackRowItem` thumbnail/progress track, `MiniPlayerBar` container/border)
  - `WaveformComponents.kt` (`WaveformSeekBar` inactive bar color, `ConcentricRippleArtwork` gradient/border)
- Use semantic `MaterialTheme.colorScheme` roles (`surface`, `surfaceContainerLowest`, `surfaceContainerLow`, `surfaceContainer`, `surfaceContainerHigh`, `outline`, `outlineVariant`, `primary`, `onSurface`, `onSurfaceVariant`) so Light, Dark, and System themes all achieve crisp WCAG 2.2 AA contrast.

## Priority 2 — Configuration-Change State Retention (`MainActivity.kt`)
- Upgrade `selectedTab`, `selectedFolderPath`, and `showNowPlaying` from `remember` to `rememberSaveable` so rotating the device or switching Light/Dark mode never loses the user's current tab, folder, or Now Playing view.

## Priority 3 — Accessibility & TalkBack Semantics
- Add `semantics { heading() }` to primary tab headings (`"Listen"`, `"Folders"`, `"Tracks"`, `"Settings"`).
- Add `Role.Button` and `heightIn(min = 48.dp)` to `TrackRowItem` and `MiniPlayerBar`.

## Priority 4 — Release & GitHub Auto-Update (`v2.2.0`)
- Bump `app/build.gradle.kts` to `versionCode = 4`, `versionName = "2.2.0"`.
- Sync `version.json` to `versionCode: 4`, `versionName: "2.2.0"`, `tag: "v2.2.0"`, `apkFileName: "Resuma-v2.2.0-debug.apk"`.
- Push `main` and push tag `v2.2.0` to trigger `.github/workflows/release-apk.yml` and publish the live GitHub Release matching `version.json`.
