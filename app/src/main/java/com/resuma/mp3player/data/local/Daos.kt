package com.resuma.mp3player.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AudioTrackDao {

    @Query("SELECT * FROM audio_tracks ORDER BY title COLLATE NOCASE ASC")
    fun observeAllTracks(): Flow<List<AudioTrackEntity>>

    @Query("SELECT * FROM audio_tracks WHERE folderPath = :folderPath ORDER BY title COLLATE NOCASE ASC")
    fun observeTracksInFolder(folderPath: String): Flow<List<AudioTrackEntity>>

    @Query("SELECT * FROM audio_tracks WHERE lastPlayedAt > 0 ORDER BY lastPlayedAt DESC LIMIT 15")
    fun observeRecentlyPlayed(): Flow<List<AudioTrackEntity>>

    @Query("SELECT * FROM audio_tracks WHERE trackId = :trackId LIMIT 1")
    suspend fun getTrackById(trackId: Long): AudioTrackEntity?

    @Query("SELECT * FROM audio_tracks WHERE contentUri = :uri LIMIT 1")
    suspend fun getTrackByUri(uri: String): AudioTrackEntity?

    @Query("SELECT * FROM audio_tracks WHERE folderPath = :folderPath ORDER BY title COLLATE NOCASE ASC")
    suspend fun getTracksInFolderOnce(folderPath: String): List<AudioTrackEntity>

    @Query("SELECT * FROM audio_tracks")
    suspend fun getAllTracksOnce(): List<AudioTrackEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTracks(tracks: List<AudioTrackEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrack(track: AudioTrackEntity)

    @Query(
        "UPDATE audio_tracks SET lastPositionMs = :positionMs, isCompleted = :isCompleted, lastPlayedAt = :playedAt WHERE trackId = :trackId"
    )
    suspend fun updateProgress(
        trackId: Long,
        positionMs: Long,
        isCompleted: Boolean,
        playedAt: Long
    )

    @Query("DELETE FROM audio_tracks WHERE trackId IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)
}

@Dao
interface FolderStateDao {

    @Query("SELECT * FROM folder_state")
    fun observeAllFolderStates(): Flow<List<FolderStateEntity>>

    @Query("SELECT * FROM folder_state WHERE folderPath = :folderPath LIMIT 1")
    suspend fun getFolderState(folderPath: String): FolderStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFolderState(state: FolderStateEntity)

    @Query("UPDATE folder_state SET lastTrackId = :trackId WHERE folderPath = :folderPath")
    suspend fun updateLastTrack(folderPath: String, trackId: Long)

    @Query("UPDATE folder_state SET customSpeed = :speed WHERE folderPath = :folderPath")
    suspend fun updateFolderSpeed(folderPath: String, speed: Float)

    @Query("UPDATE folder_state SET isPinned = :pinned WHERE folderPath = :folderPath")
    suspend fun setPinned(folderPath: String, pinned: Boolean)

    @Query("UPDATE folder_state SET isHidden = :hidden WHERE folderPath = :folderPath")
    suspend fun setHidden(folderPath: String, hidden: Boolean)
}

@Dao
interface BookmarkDao {

    @Query("SELECT * FROM bookmarks WHERE trackId = :trackId ORDER BY positionMs ASC")
    fun observeBookmarksForTrack(trackId: Long): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE bookmarkId = :bookmarkId")
    suspend fun deleteBookmark(bookmarkId: Long)
}
