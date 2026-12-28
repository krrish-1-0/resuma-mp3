package com.resuma.mp3player.data.repository

import com.resuma.mp3player.data.local.AppDatabase
import com.resuma.mp3player.data.local.AudioTrackEntity
import com.resuma.mp3player.data.local.BookmarkEntity
import com.resuma.mp3player.data.local.FolderStateEntity
import com.resuma.mp3player.data.prefs.PlaybackPrefsStore
import com.resuma.mp3player.data.prefs.UserPrefs
import com.resuma.mp3player.data.scanner.MediaStoreAudioScanner
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

data class FolderSummary(
    val folderPath: String,
    val folderName: String,
    val tracks: List<AudioTrackEntity>,
    val completedCount: Int,
    val totalDurationMs: Long,
    val lastTrackId: Long?,
    val customSpeed: Float,
    val isPinned: Boolean,
    val isHidden: Boolean
) {
    val trackCount: Int get() = tracks.size
    val progressFraction: Float
        get() = if (tracks.isEmpty()) 0f else completedCount.toFloat() / tracks.size.toFloat()
}

class AudioRepository(
    private val db: AppDatabase,
    private val prefsStore: PlaybackPrefsStore,
    private val scanner: MediaStoreAudioScanner
) {
    private val trackDao = db.audioTrackDao()
    private val folderDao = db.folderStateDao()
    private val bookmarkDao = db.bookmarkDao()

    val prefsFlow: Flow<UserPrefs> = prefsStore.prefsFlow
    val allTracksFlow: Flow<List<AudioTrackEntity>> = trackDao.observeAllTracks()
    val recentlyPlayedFlow: Flow<List<AudioTrackEntity>> = trackDao.observeRecentlyPlayed()

    val foldersFlow: Flow<List<FolderSummary>> = combine(
        trackDao.observeAllTracks(),
        folderDao.observeAllFolderStates()
    ) { tracks, states ->
        val stateMap = states.associateBy { it.folderPath }
        tracks.groupBy { it.folderPath }.map { (path, folderTracks) ->
            val st = stateMap[path]
            FolderSummary(
                folderPath = path,
                folderName = st?.displayName ?: folderTracks.first().folderName,
                tracks = folderTracks,
                completedCount = folderTracks.count { it.isCompleted },
                totalDurationMs = folderTracks.sumOf { it.durationMs },
                lastTrackId = st?.lastTrackId,
                customSpeed = st?.customSpeed ?: 1.0f,
                isPinned = st?.isPinned ?: false,
                isHidden = st?.isHidden ?: false
            )
        }.sortedWith(
            compareByDescending<FolderSummary> { it.isPinned }
                .thenBy { it.folderName.lowercase() }
        )
    }

    suspend fun refreshLibrary() {
        val existing = trackDao.getAllTracksOnce().associateBy { it.trackId }
        val prefs = prefsStore.getPrefsOnce()
        val scanned = scanner.scanDeviceAudio(existing, prefs.customSafTreeUris)
        trackDao.upsertTracks(scanned)

        // Ensure every discovered folder has a state row
        scanned.map { it.folderPath to it.folderName }.distinct().forEach { (path, name) ->
            if (folderDao.getFolderState(path) == null) {
                folderDao.upsertFolderState(
                    FolderStateEntity(folderPath = path, displayName = name)
                )
            }
        }

        // Remove stale deleted files
        val scannedIds = scanned.map { it.trackId }.toSet()
        val removedIds = existing.keys.filter { it !in scannedIds }
        if (removedIds.isNotEmpty()) {
            trackDao.deleteByIds(removedIds)
        }
    }

    suspend fun getTrackById(trackId: Long): AudioTrackEntity? = trackDao.getTrackById(trackId)

    suspend fun getTrackByUri(uri: String): AudioTrackEntity? = trackDao.getTrackByUri(uri)

    suspend fun getTracksInFolderOnce(folderPath: String): List<AudioTrackEntity> =
        trackDao.getTracksInFolderOnce(folderPath)

    suspend fun getFolderState(folderPath: String): FolderStateEntity? =
        folderDao.getFolderState(folderPath)

    suspend fun savePlaybackProgress(
        trackId: Long,
        folderPath: String,
        positionMs: Long,
        durationMs: Long
    ) {
        val safePos = positionMs.coerceAtLeast(0L)
        val completed = durationMs > 5_000L && safePos >= (durationMs * 0.98).toLong()
        val now = System.currentTimeMillis()
        trackDao.updateProgress(
            trackId = trackId,
            positionMs = if (completed) 0L else safePos,
            isCompleted = completed,
            playedAt = now
        )
        folderDao.updateLastTrack(folderPath, trackId)
        prefsStore.saveLastPlayed(trackId, if (completed) 0L else safePos)
    }

    suspend fun setFolderPinned(folderPath: String, pinned: Boolean) =
        folderDao.setPinned(folderPath, pinned)

    suspend fun setFolderHidden(folderPath: String, hidden: Boolean) =
        folderDao.setHidden(folderPath, hidden)

    suspend fun setFolderSpeed(folderPath: String, speed: Float) =
        folderDao.updateFolderSpeed(folderPath, speed)

    fun observeBookmarks(trackId: Long): Flow<List<BookmarkEntity>> =
        bookmarkDao.observeBookmarksForTrack(trackId)

    suspend fun addBookmark(trackId: Long, positionMs: Long, label: String) {
        bookmarkDao.insertBookmark(
            BookmarkEntity(
                trackId = trackId,
                positionMs = positionMs,
                noteLabel = label.ifBlank { "Bookmark" }
            )
        )
    }

    suspend fun deleteBookmark(bookmarkId: Long) = bookmarkDao.deleteBookmark(bookmarkId)

    suspend fun getPrefsOnce(): UserPrefs = prefsStore.getPrefsOnce()
    suspend fun setSkipSeconds(seconds: Int) = prefsStore.setSkipSeconds(seconds)
    suspend fun setAutoRewindSeconds(seconds: Int) = prefsStore.setAutoRewindSeconds(seconds)
    suspend fun setAutoPlayOnLaunch(enabled: Boolean) = prefsStore.setAutoPlayOnLaunch(enabled)
    suspend fun setDarkThemeMode(mode: String) = prefsStore.setDarkThemeMode(mode)
    suspend fun setAutoCheckUpdates(enabled: Boolean) = prefsStore.setAutoCheckUpdates(enabled)
    suspend fun addCustomSafTreeUri(uriString: String) {
        prefsStore.addCustomSafTreeUri(uriString)
        refreshLibrary()
    }
}
