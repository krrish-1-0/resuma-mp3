# ResumaMP3 — Phase 2 Research

## 1. Best Offline Audiobook & MP3 Resume Players & User Complaints
- **Top Comparables:** Smart AudioBook Player, Voice Audiobook Player, Listen Audiobook Player, Tome, Sirin, Musicolet.
  - Sources:
    - [r/audiobooks — Best app for listening to audiobooks in 2026?](https://www.reddit.com/r/audiobooks/comments/1ry6aug/best_app_for_listening_to_audiobooks_in_2026/)
    - [r/audiobooks — Tome / Modern Offline Audiobook Player Feedback](https://www.reddit.com/r/audiobooks/comments/1yclofv/the_prettiest_audiobook_player_on_android_for_the/)
    - [r/androidapps — Best app for audiobooks I own](https://www.reddit.com/r/androidapps/comments/1m0fcvd/best_app_for_audiobooks_i_own_not_audible_etc_i/)
    - [r/audiobooks — Audiobook player for Android](https://www.reddit.com/r/audiobooks/comments/1o9rvih/audiobook_player_for_android/)
    - [Google Play — Smart AudioBook Player](https://play.google.com/store/apps/details?id=ak.alizandro.smartaudiobookplayer&hl=en_IN)
- **Key User Complaints & Expectations:**
  1. **Dated / Cluttered UI vs. Clean Modern Polish:** Smart AudioBook Player is praised for reliability but widely criticized for its dated, cluttered UI; users love clean Material 3 players (Voice, Tome) that still remember exact positions per file/folder.
  2. **Theme Contrast & Readability:** Both Dark (bedtime listening) and Light (daytime/driving) modes must maintain crisp contrast (>= 4.5:1) with zero dark-on-dark cards.
  3. **Driving & One-Handed Ergonomics:** Large (`>= 48dp`) skip/play targets and reliable state retention across screen rotation are essential when listening on the go.

## 2. Android Media3 & Play Store Guidelines
- **Media3 `MediaSessionService`:** Properly declares `foregroundServiceType="mediaPlayback"` and `MediaButtonReceiver` for lock-screen and Bluetooth headset resumption.
  - Source: [Android Developers — Background playback with a MediaSessionService](https://developer.android.com/media/media3/session/background-playback)
- **Material 3 & Accessibility (`Web-App-Builder-Skills`):** Use `MaterialTheme.colorScheme` semantic roles (`surfaceContainer`, `surfaceContainerLow`, `surfaceContainerHigh`, `outline`, `onSurface`, `onSurfaceVariant`) instead of raw dark hex constants, enforce `48dp` touch targets, and annotate headings for TalkBack.
