package com.resuma.mp3player.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "audio_tracks",
    indices = [
        Index(value = ["folderPath"]),
        Index(value = ["lastPlayedAt"]),
        Index(value = ["contentUri"], unique = true)
    ]
)
data class AudioTrackEntity(
    @PrimaryKey val trackId: Long,
    val contentUri: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val folderPath: String,
    val folderName: String,
    val fileName: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val lastPositionMs: Long = 0L,
    val isCompleted: Boolean = false,
    val lastPlayedAt: Long = 0L
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (lastPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    val remainingMs: Long
        get() = (durationMs - lastPositionMs).coerceAtLeast(0L)
}

@Entity(tableName = "folder_state")
data class FolderStateEntity(
    @PrimaryKey val folderPath: String,
    val displayName: String,
    val lastTrackId: Long? = null,
    val customSpeed: Float = 1.0f,
    val isPinned: Boolean = false,
    val isHidden: Boolean = false,
    val sortOrder: String = "NAME_ASC"
)

@Entity(
    tableName = "bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = AudioTrackEntity::class,
            parentColumns = ["trackId"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["trackId"])]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val bookmarkId: Long = 0L,
    val trackId: Long,
    val positionMs: Long,
    val noteLabel: String,
    val createdAt: Long = System.currentTimeMillis()
)
