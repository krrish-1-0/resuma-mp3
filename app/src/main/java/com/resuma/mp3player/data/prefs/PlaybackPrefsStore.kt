package com.resuma.mp3player.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "resuma_playback_prefs")

data class UserPrefs(
    val lastTrackId: Long = -1L,
    val lastPositionMs: Long = 0L,
    val skipSeconds: Int = 10,
    val autoRewindSeconds: Int = 2,
    val autoPlayOnLaunch: Boolean = false,
    val darkThemeMode: String = "DARK", // DARK, SYSTEM, LIGHT
    val autoCheckUpdates: Boolean = true,
    val customSafTreeUris: Set<String> = emptySet()
)

class PlaybackPrefsStore(private val context: Context) {

    private object Keys {
        val LAST_TRACK_ID = longPreferencesKey("last_track_id")
        val LAST_POSITION_MS = longPreferencesKey("last_position_ms")
        val SKIP_SECONDS = intPreferencesKey("skip_seconds")
        val AUTO_REWIND_SECONDS = intPreferencesKey("auto_rewind_seconds")
        val AUTO_PLAY_ON_LAUNCH = booleanPreferencesKey("auto_play_on_launch")
        val DARK_THEME_MODE = stringPreferencesKey("dark_theme_mode")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val CUSTOM_SAF_TREES = stringSetPreferencesKey("custom_saf_trees")
    }

    val prefsFlow: Flow<UserPrefs> = context.dataStore.data.map { p ->
        UserPrefs(
            lastTrackId = p[Keys.LAST_TRACK_ID] ?: -1L,
            lastPositionMs = p[Keys.LAST_POSITION_MS] ?: 0L,
            skipSeconds = p[Keys.SKIP_SECONDS] ?: 10,
            autoRewindSeconds = p[Keys.AUTO_REWIND_SECONDS] ?: 2,
            autoPlayOnLaunch = p[Keys.AUTO_PLAY_ON_LAUNCH] ?: false,
            darkThemeMode = p[Keys.DARK_THEME_MODE] ?: "DARK",
            autoCheckUpdates = p[Keys.AUTO_CHECK_UPDATES] ?: true,
            customSafTreeUris = p[Keys.CUSTOM_SAF_TREES] ?: emptySet()
        )
    }

    suspend fun getPrefsOnce(): UserPrefs = prefsFlow.first()

    suspend fun saveLastPlayed(trackId: Long, positionMs: Long) {
        context.dataStore.edit { p ->
            p[Keys.LAST_TRACK_ID] = trackId
            p[Keys.LAST_POSITION_MS] = positionMs
        }
    }

    suspend fun setSkipSeconds(seconds: Int) {
        context.dataStore.edit { it[Keys.SKIP_SECONDS] = seconds.coerceIn(5, 60) }
    }

    suspend fun setAutoRewindSeconds(seconds: Int) {
        context.dataStore.edit { it[Keys.AUTO_REWIND_SECONDS] = seconds.coerceIn(0, 10) }
    }

    suspend fun setAutoPlayOnLaunch(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_PLAY_ON_LAUNCH] = enabled }
    }

    suspend fun setDarkThemeMode(mode: String) {
        context.dataStore.edit { it[Keys.DARK_THEME_MODE] = mode }
    }

    suspend fun setAutoCheckUpdates(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_CHECK_UPDATES] = enabled }
    }

    suspend fun addCustomSafTreeUri(uriString: String) {
        context.dataStore.edit { p ->
            val current = p[Keys.CUSTOM_SAF_TREES] ?: emptySet()
            p[Keys.CUSTOM_SAF_TREES] = current + uriString
        }
    }
}
