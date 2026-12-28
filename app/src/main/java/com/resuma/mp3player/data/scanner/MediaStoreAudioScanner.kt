package com.resuma.mp3player.data.scanner

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.resuma.mp3player.data.local.AudioTrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MediaStoreAudioScanner(private val context: Context) {

    suspend fun scanDeviceAudio(
        existingById: Map<Long, AudioTrackEntity>,
        safTreeUris: Set<String>
    ): List<AudioTrackEntity> = withContext(Dispatchers.IO) {
        val result = LinkedHashMap<Long, AudioTrackEntity>()

        // 1. Scan standard MediaStore audio collection
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val pathColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.RELATIVE_PATH
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Audio.Media.DATA
        }

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_ADDED,
            pathColumn
        )

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.MIME_TYPE} LIKE 'audio/%'"
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

        context.contentResolver.query(
            collection,
            projection,
            selection,
            null,
            sortOrder
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val durIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val pathIdx = cursor.getColumnIndexOrThrow(pathColumn)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idIdx)
                val duration = cursor.getLong(durIdx)
                if (duration < 2000L) continue // Skip tiny UI notification sounds

                val displayName = cursor.getString(nameIdx) ?: "Unknown.mp3"
                val rawTitle = cursor.getString(titleIdx)?.takeIf { it.isNotBlank() }
                    ?: displayName.substringBeforeLast('.')
                val artist = cursor.getString(artistIdx)
                    ?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Unknown Artist"
                val album = cursor.getString(albumIdx)
                    ?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Unknown Album"
                val albumId = cursor.getLong(albumIdIdx)
                val size = cursor.getLong(sizeIdx)
                val dateAdded = cursor.getLong(dateIdx)
                val rawPath = cursor.getString(pathIdx) ?: "Internal/"

                val folderPath = normalizeFolderPath(rawPath, displayName)
                val folderName = folderPath.trimEnd('/').substringAfterLast('/').ifBlank { "Root Storage" }
                val uri = ContentUris.withAppendedId(collection, id).toString()

                // Preserve existing resume timestamp & completion state!
                val prev = existingById[id]
                result[id] = AudioTrackEntity(
                    trackId = id,
                    contentUri = uri,
                    title = rawTitle,
                    artist = artist,
                    album = album,
                    albumId = albumId,
                    folderPath = folderPath,
                    folderName = folderName,
                    fileName = displayName,
                    durationMs = duration,
                    sizeBytes = size,
                    dateAddedSec = dateAdded,
                    lastPositionMs = prev?.lastPositionMs ?: 0L,
                    isCompleted = prev?.isCompleted ?: false,
                    lastPlayedAt = prev?.lastPlayedAt ?: 0L
                )
            }
        }

        // 2. Scan optional user-added SAF folders (SD cards / custom directories)
        safTreeUris.forEach { treeUriStr ->
            runCatching {
                val treeUri = Uri.parse(treeUriStr)
                val rootDoc = DocumentFile.fromTreeUri(context, treeUri) ?: return@forEach
                val folderLabel = rootDoc.name ?: "Custom Folder"
                val folderPath = "SAF/$folderLabel/"
                scanSafFolderRecursive(rootDoc, folderPath, folderLabel, existingById, result)
            }
        }

        result.values.toList()
    }

    private fun scanSafFolderRecursive(
        dir: DocumentFile,
        folderPath: String,
        folderName: String,
        existingById: Map<Long, AudioTrackEntity>,
        out: MutableMap<Long, AudioTrackEntity>
    ) {
        dir.listFiles().forEach { file ->
            if (file.isDirectory) {
                val subName = file.name ?: "Folder"
                scanSafFolderRecursive(file, "$folderPath$subName/", subName, existingById, out)
            } else if (file.isFile) {
                val name = file.name ?: return@forEach
                val lower = name.lowercase()
                if (lower.endsWith(".mp3") || lower.endsWith(".m4a") || lower.endsWith(".ogg") ||
                    lower.endsWith(".wav") || lower.endsWith(".flac") || lower.endsWith(".opus")
                ) {
                    val uriStr = file.uri.toString()
                    val stableId = -kotlin.math.abs(uriStr.hashCode().toLong()) - 10_000L
                    val prev = existingById[stableId]
                    val durationMs = prev?.durationMs?.takeIf { it > 0L } ?: extractDuration(file.uri)
                    out[stableId] = AudioTrackEntity(
                        trackId = stableId,
                        contentUri = uriStr,
                        title = name.substringBeforeLast('.'),
                        artist = "Local Audio",
                        album = folderName,
                        albumId = -1L,
                        folderPath = folderPath,
                        folderName = folderName,
                        fileName = name,
                        durationMs = durationMs,
                        sizeBytes = file.length(),
                        dateAddedSec = file.lastModified() / 1000L,
                        lastPositionMs = prev?.lastPositionMs ?: 0L,
                        isCompleted = prev?.isCompleted ?: false,
                        lastPlayedAt = prev?.lastPlayedAt ?: 0L
                    )
                }
            }
        }
    }

    private fun extractDuration(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun normalizeFolderPath(rawPath: String, fileName: String): String {
        val cleaned = if (rawPath.endsWith(fileName)) {
            rawPath.removeSuffix(fileName)
        } else {
            rawPath
        }
        return if (cleaned.endsWith("/")) cleaned else "$cleaned/"
    }
}
