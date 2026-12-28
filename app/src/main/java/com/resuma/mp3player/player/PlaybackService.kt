package com.resuma.mp3player.player

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.resuma.mp3player.MainActivity
import com.resuma.mp3player.R
import com.resuma.mp3player.ResumaApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

object CustomMediaCommands {
    const val ACTION_SKIP_BACK = "com.resuma.mp3player.ACTION_SKIP_BACK"
    const val ACTION_SKIP_FORWARD = "com.resuma.mp3player.ACTION_SKIP_FORWARD"
    const val ACTION_UPDATE_SKIP_SECONDS = "com.resuma.mp3player.ACTION_UPDATE_SKIP_SECONDS"
    const val EXTRA_SKIP_SECONDS = "extra_skip_seconds"
    const val EXTRA_TRACK_ID = "extra_track_id"
    const val EXTRA_FOLDER_PATH = "extra_folder_path"

    val CMD_SKIP_BACK = SessionCommand(ACTION_SKIP_BACK, Bundle.EMPTY)
    val CMD_SKIP_FORWARD = SessionCommand(ACTION_SKIP_FORWARD, Bundle.EMPTY)
}

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var saveProgressJob: Job? = null
    private var currentSkipMs: Long = 10_000L

    private val repo by lazy { (application as ResumaApp).container.repository }

    override fun onCreate() {
        super.onCreate()

        val initialPrefs = runBlocking { repo.getPrefsOnce() }
        currentSkipMs = initialPrefs.skipSeconds * 1000L

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val exoPlayer = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, true) // Auto audio focus & call ducking
            .setHandleAudioBecomingNoisy(true)         // Auto pause when earbuds unplug
            .setWakeMode(C.WAKE_MODE_LOCAL)            // Reliable playback when screen is off
            .setSeekBackIncrementMs(currentSkipMs)
            .setSeekForwardIncrementMs(currentSkipMs)
            .build()

        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    startPeriodicProgressSaver()
                } else {
                    persistCurrentPositionNow()
                    saveProgressJob?.cancel()
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                persistCurrentPositionNow()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED || playbackState == Player.STATE_READY) {
                    persistCurrentPositionNow()
                }
            }
        })

        player = exoPlayer

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val customButtons = buildLockScreenButtons(initialPrefs.skipSeconds)

        mediaSession = MediaSession.Builder(this, exoPlayer)
            .setSessionActivity(openAppIntent)
            .setCustomLayout(customButtons)
            .setCallback(object : MediaSession.Callback {

                override fun onConnect(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo
                ): MediaSession.ConnectionResult {
                    val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                        .buildUpon()
                        .add(CustomMediaCommands.CMD_SKIP_BACK)
                        .add(CustomMediaCommands.CMD_SKIP_FORWARD)
                        .add(SessionCommand(CustomMediaCommands.ACTION_UPDATE_SKIP_SECONDS, Bundle.EMPTY))
                        .build()

                    return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                        .setAvailableSessionCommands(sessionCommands)
                        .setCustomLayout(buildLockScreenButtons((currentSkipMs / 1000L).toInt()))
                        .build()
                }

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle
                ): ListenableFuture<SessionResult> {
                    val p = session.player
                    when (customCommand.customAction) {
                        CustomMediaCommands.ACTION_SKIP_BACK -> {
                            val target = (p.currentPosition - currentSkipMs).coerceAtLeast(0L)
                            p.seekTo(target)
                            persistCurrentPositionNow()
                        }

                        CustomMediaCommands.ACTION_SKIP_FORWARD -> {
                            val dur = p.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                            val target = (p.currentPosition + currentSkipMs).coerceAtMost(dur)
                            p.seekTo(target)
                            persistCurrentPositionNow()
                        }

                        CustomMediaCommands.ACTION_UPDATE_SKIP_SECONDS -> {
                            val secs = args.getInt(CustomMediaCommands.EXTRA_SKIP_SECONDS, 10)
                            currentSkipMs = secs * 1000L
                            session.setCustomLayout(buildLockScreenButtons(secs))
                        }
                    }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }

                // Restores the exact last MP3 and timestamp when user taps Play on lock screen
                // or Bluetooth headset even after the app was closed!
                override fun onPlaybackResumption(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo
                ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                    return serviceScope.future(Dispatchers.IO) {
                        val prefs = repo.getPrefsOnce()
                        val track = if (prefs.lastTrackId != -1L) {
                            repo.getTrackById(prefs.lastTrackId)
                        } else null

                        if (track != null) {
                            val folderTracks = repo.getTracksInFolderOnce(track.folderPath)
                            val items = folderTracks.map { it.toMediaItem() }
                            val index = folderTracks.indexOfFirst { it.trackId == track.trackId }.coerceAtLeast(0)
                            val rewindMs = prefs.autoRewindSeconds * 1000L
                            val startPos = (track.lastPositionMs - rewindMs).coerceAtLeast(0L)
                            MediaSession.MediaItemsWithStartPosition(items, index, startPos)
                        } else {
                            MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0L)
                        }
                    }
                }
            })
            .build()
    }

    private fun buildLockScreenButtons(skipSeconds: Int): List<CommandButton> {
        val backBtn = CommandButton.Builder()
            .setDisplayName("Rewind ${skipSeconds}s")
            .setIconResId(R.drawable.ic_skip_back_10)
            .setSessionCommand(CustomMediaCommands.CMD_SKIP_BACK)
            .build()

        val forwardBtn = CommandButton.Builder()
            .setDisplayName("Forward ${skipSeconds}s")
            .setIconResId(R.drawable.ic_skip_forward_10)
            .setSessionCommand(CustomMediaCommands.CMD_SKIP_FORWARD)
            .build()

        return listOf(backBtn, forwardBtn)
    }

    private fun startPeriodicProgressSaver() {
        saveProgressJob?.cancel()
        saveProgressJob = serviceScope.launch {
            while (isActive) {
                delay(3_000L)
                persistCurrentPositionNow()
            }
        }
    }

    private fun persistCurrentPositionNow() {
        val p = player ?: return
        val item = p.currentMediaItem ?: return
        val extras = item.mediaMetadata.extras ?: return
        val trackId = extras.getLong(CustomMediaCommands.EXTRA_TRACK_ID, -1L)
        val folderPath = extras.getString(CustomMediaCommands.EXTRA_FOLDER_PATH).orEmpty()
        if (trackId == -1L || folderPath.isBlank()) return

        val pos = p.currentPosition.coerceAtLeast(0L)
        val dur = p.duration.takeIf { it > 0L } ?: 0L

        serviceScope.launch(Dispatchers.IO) {
            repo.savePlaybackProgress(
                trackId = trackId,
                folderPath = folderPath,
                positionMs = pos,
                durationMs = dur
            )
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        persistCurrentPositionNow()
        val p = player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        persistCurrentPositionNow()
        saveProgressJob?.cancel()
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        player = null
        serviceScope.cancel()
        super.onDestroy()
    }
}

fun com.resuma.mp3player.data.local.AudioTrackEntity.toMediaItem(): MediaItem {
    val artworkUri = if (albumId > 0L) {
        Uri.parse("content://media/external/audio/albumart/$albumId")
    } else null

    val extras = Bundle().apply {
        putLong(CustomMediaCommands.EXTRA_TRACK_ID, trackId)
        putString(CustomMediaCommands.EXTRA_FOLDER_PATH, folderPath)
    }

    val metadata = MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(artist)
        .setAlbumTitle(album)
        .setArtworkUri(artworkUri)
        .setExtras(extras)
        .build()

    return MediaItem.Builder()
        .setMediaId(trackId.toString())
        .setUri(contentUri)
        .setMediaMetadata(metadata)
        .build()
}
