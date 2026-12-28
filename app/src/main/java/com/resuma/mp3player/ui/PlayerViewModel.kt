package com.resuma.mp3player.ui

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.resuma.mp3player.BuildConfig
import com.resuma.mp3player.ResumaApp
import com.resuma.mp3player.data.local.AudioTrackEntity
import com.resuma.mp3player.data.local.BookmarkEntity
import com.resuma.mp3player.data.prefs.UserPrefs
import com.resuma.mp3player.data.repository.FolderSummary
import com.resuma.mp3player.player.CustomMediaCommands
import com.resuma.mp3player.player.PlaybackService
import com.resuma.mp3player.player.toMediaItem
import com.resuma.mp3player.update.AppUpdater
import com.resuma.mp3player.update.InstallTriggerResult
import com.resuma.mp3player.update.UpdateCheckResult
import com.resuma.mp3player.update.UpdateInfo
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class UpdateUiState(
    val isChecking: Boolean = false,
    val availableUpdate: UpdateInfo? = null,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val downloadedApk: File? = null,
    val needsInstallPermission: Boolean = false,
    val statusMessage: String? = null,
    val showDialog: Boolean = false
)

data class PlaybackUiState(
    val currentTrack: AudioTrackEntity? = null,
    val currentQueue: List<AudioTrackEntity> = emptyList(),
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val isShuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val sleepTimerRemainingSec: Int = 0,
    val sleepAtEndOfTrack: Boolean = false,
    val loopPointAMs: Long? = null,
    val loopPointBMs: Long? = null,
    val isScanning: Boolean = false
)

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = (application as ResumaApp).container.repository
    private var controller: MediaController? = null
    private var tickerJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var restoredOnLaunch = false
    private var checkedUpdatesOnLaunch = false

    val prefs: StateFlow<UserPrefs> = repo.prefsFlow.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPrefs()
    )

    val allTracks: StateFlow<List<AudioTrackEntity>> = repo.allTracksFlow.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList()
    )

    val folders: StateFlow<List<FolderSummary>> = repo.foldersFlow.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList()
    )

    val recentlyPlayed: StateFlow<List<AudioTrackEntity>> = repo.recentlyPlayedFlow.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList()
    )

    private val _playback = MutableStateFlow(PlaybackUiState())
    val playback: StateFlow<PlaybackUiState> = _playback.asStateFlow()

    private val _updateState = MutableStateFlow(UpdateUiState())
    val updateState: StateFlow<UpdateUiState> = _updateState.asStateFlow()

    private val currentTrackIdFlow = MutableStateFlow<Long?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val currentBookmarks: StateFlow<List<BookmarkEntity>> = currentTrackIdFlow
        .flatMapLatest { id -> if (id != null) repo.observeBookmarks(id) else flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        connectMediaController()
        viewModelScope.launch {
            if (!checkedUpdatesOnLaunch) {
                checkedUpdatesOnLaunch = true
                val p = repo.getPrefsOnce()
                if (p.autoCheckUpdates) {
                    checkForUpdates(manual = false)
                }
            }
        }
    }

    private fun connectMediaController() {
        viewModelScope.launch {
            val token = SessionToken(
                getApplication(),
                ComponentName(getApplication(), PlaybackService::class.java)
            )
            val mc = MediaController.Builder(getApplication(), token).buildAsync().await()
            controller = mc

            _playback.update {
                it.copy(
                    isShuffleEnabled = mc.shuffleModeEnabled,
                    repeatMode = mc.repeatMode
                )
            }

            mc.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _playback.update { it.copy(isPlaying = isPlaying) }
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    if (_playback.value.sleepAtEndOfTrack && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                        mc.pause()
                        _playback.update { it.copy(sleepAtEndOfTrack = false) }
                    }
                    syncCurrentMediaItem(mediaItem)
                }

                override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                    _playback.update { it.copy(playbackSpeed = playbackParameters.speed) }
                }

                override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                    _playback.update { it.copy(isShuffleEnabled = shuffleModeEnabled) }
                }

                override fun onRepeatModeChanged(repeatMode: Int) {
                    _playback.update { it.copy(repeatMode = repeatMode) }
                }
            })

            startUiTicker()

            // If service is already playing, sync UI immediately; otherwise restore last session
            if (mc.currentMediaItem != null) {
                syncCurrentMediaItem(mc.currentMediaItem)
            } else {
                restoreLastPlayedOnLaunch()
            }
        }
    }

    private fun startUiTicker() {
        tickerJob?.cancel()
        tickerJob = viewModelScope.launch {
            while (isActive) {
                val mc = controller
                if (mc != null && mc.currentMediaItem != null) {
                    val pos = mc.currentPosition.coerceAtLeast(0L)
                    val dur = mc.duration.takeIf { it > 0L } ?: _playback.value.durationMs

                    // Handle A-B loop repeat
                    val a = _playback.value.loopPointAMs
                    val b = _playback.value.loopPointBMs
                    if (a != null && b != null && b > a && pos >= b && mc.isPlaying) {
                        mc.seekTo(a)
                    }

                    _playback.update {
                        it.copy(
                            isPlaying = mc.isPlaying,
                            positionMs = pos,
                            durationMs = dur
                        )
                    }
                }
                delay(350L)
            }
        }
    }

    private fun syncCurrentMediaItem(item: MediaItem?) {
        val trackId = item?.mediaId?.toLongOrNull()
        currentTrackIdFlow.value = trackId
        if (trackId == null) return

        viewModelScope.launch {
            val track = repo.getTrackById(trackId)
            val queue = if (track != null && _playback.value.currentQueue.none { it.trackId == track.trackId }) {
                repo.getTracksInFolderOnce(track.folderPath)
            } else {
                _playback.value.currentQueue
            }
            _playback.update {
                it.copy(
                    currentTrack = track,
                    currentQueue = queue,
                    durationMs = track?.durationMs ?: it.durationMs,
                    loopPointAMs = null,
                    loopPointBMs = null
                )
            }
        }
    }

    fun scanLibrary() {
        viewModelScope.launch {
            _playback.update { it.copy(isScanning = true) }
            runCatching { repo.refreshLibrary() }
            _playback.update { it.copy(isScanning = false) }
            if (!restoredOnLaunch) {
                restoreLastPlayedOnLaunch()
            }
        }
    }

    private suspend fun restoreLastPlayedOnLaunch() {
        val mc = controller ?: return
        if (mc.currentMediaItem != null) return
        val p = repo.getPrefsOnce()
        if (p.lastTrackId == -1L) return
        val track = repo.getTrackById(p.lastTrackId) ?: return
        restoredOnLaunch = true

        val queue = repo.getTracksInFolderOnce(track.folderPath)
        val idx = queue.indexOfFirst { it.trackId == track.trackId }.coerceAtLeast(0)
        val startPos = if (track.isCompleted) 0L else (track.lastPositionMs - p.autoRewindSeconds * 1000L).coerceAtLeast(0L)
        val folderSpeed = repo.getFolderState(track.folderPath)?.customSpeed ?: 1.0f

        mc.setMediaItems(queue.map { it.toMediaItem() }, idx, startPos)
        mc.setPlaybackSpeed(folderSpeed)
        mc.prepare()
        if (p.autoPlayOnLaunch) {
            mc.play()
        }

        currentTrackIdFlow.value = track.trackId
        _playback.update {
            it.copy(
                currentTrack = track,
                currentQueue = queue,
                positionMs = startPos,
                durationMs = track.durationMs,
                playbackSpeed = folderSpeed
            )
        }
    }

    /**
     * Clicking ANY MP3 opens it immediately at the exact saved timestamp where you left off.
     */
    fun playTrack(track: AudioTrackEntity, queueOverride: List<AudioTrackEntity>? = null) {
        viewModelScope.launch {
            val mc = controller ?: return@launch
            val freshTrack = repo.getTrackById(track.trackId) ?: track
            val queue = queueOverride ?: repo.getTracksInFolderOnce(freshTrack.folderPath)
            val idx = queue.indexOfFirst { it.trackId == freshTrack.trackId }.coerceAtLeast(0)
            val p = repo.getPrefsOnce()

            // Smart auto-rewind (e.g., 2s) if resuming mid-track; restart from 0 if completed
            val resumeMs = when {
                freshTrack.isCompleted -> 0L
                freshTrack.lastPositionMs > 3_000L ->
                    (freshTrack.lastPositionMs - p.autoRewindSeconds * 1000L).coerceAtLeast(0L)
                else -> freshTrack.lastPositionMs
            }

            val folderSpeed = repo.getFolderState(freshTrack.folderPath)?.customSpeed ?: 1.0f

            mc.setMediaItems(queue.map { it.toMediaItem() }, idx, resumeMs)
            mc.setPlaybackSpeed(folderSpeed)
            mc.prepare()
            mc.play()

            currentTrackIdFlow.value = freshTrack.trackId
            _playback.update {
                it.copy(
                    currentTrack = freshTrack,
                    currentQueue = queue,
                    positionMs = resumeMs,
                    durationMs = freshTrack.durationMs,
                    playbackSpeed = folderSpeed,
                    loopPointAMs = null,
                    loopPointBMs = null
                )
            }
        }
    }

    fun openExternalUri(uri: Uri) {
        viewModelScope.launch {
            val match = repo.getTrackByUri(uri.toString())
            if (match != null) {
                playTrack(match)
            } else {
                val mc = controller ?: return@launch
                val item = MediaItem.fromUri(uri)
                mc.setMediaItem(item)
                mc.prepare()
                mc.play()
            }
        }
    }

    fun togglePlayPause() {
        val mc = controller ?: return
        if (mc.isPlaying) mc.pause() else mc.play()
    }

    fun ensurePlaying() {
        val mc = controller ?: return
        if (!mc.isPlaying) mc.play()
    }

    fun toggleShuffle() {
        val mc = controller ?: return
        val next = !mc.shuffleModeEnabled
        mc.shuffleModeEnabled = next
        _playback.update { it.copy(isShuffleEnabled = next) }
    }

    fun cycleRepeatMode() {
        val mc = controller ?: return
        val next = when (mc.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        mc.repeatMode = next
        _playback.update { it.copy(repeatMode = next) }
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        controller?.seekTo(clamped)
        _playback.update { it.copy(positionMs = clamped) }
    }

    fun skipBackward() {
        controller?.sendCustomCommand(CustomMediaCommands.CMD_SKIP_BACK, Bundle.EMPTY)
    }

    fun skipForward() {
        controller?.sendCustomCommand(CustomMediaCommands.CMD_SKIP_FORWARD, Bundle.EMPTY)
    }

    fun skipNextTrack() {
        controller?.seekToNextMediaItem()
    }

    fun skipPreviousTrack() {
        controller?.seekToPreviousMediaItem()
    }

    fun setPlaybackSpeed(speed: Float) {
        controller?.setPlaybackSpeed(speed)
        _playback.update { it.copy(playbackSpeed = speed) }
        val folderPath = _playback.value.currentTrack?.folderPath ?: return
        viewModelScope.launch { repo.setFolderSpeed(folderPath, speed) }
    }

    fun setSleepTimerMinutes(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            _playback.update { it.copy(sleepTimerRemainingSec = 0, sleepAtEndOfTrack = false) }
            return
        }
        _playback.update { it.copy(sleepTimerRemainingSec = minutes * 60, sleepAtEndOfTrack = false) }
        sleepTimerJob = viewModelScope.launch {
            var remaining = minutes * 60
            while (remaining > 0 && isActive) {
                delay(1_000L)
                remaining--
                _playback.update { it.copy(sleepTimerRemainingSec = remaining) }
            }
            if (remaining == 0) {
                controller?.pause()
            }
        }
    }

    fun setSleepAtEndOfTrack() {
        sleepTimerJob?.cancel()
        _playback.update { it.copy(sleepTimerRemainingSec = 0, sleepAtEndOfTrack = true) }
    }

    fun toggleAbLoopPoint() {
        val st = _playback.value
        when {
            st.loopPointAMs == null -> _playback.update { it.copy(loopPointAMs = st.positionMs) }
            st.loopPointBMs == null -> {
                if (st.positionMs > st.loopPointAMs + 1000L) {
                    _playback.update { it.copy(loopPointBMs = st.positionMs) }
                }
            }
            else -> _playback.update { it.copy(loopPointAMs = null, loopPointBMs = null) }
        }
    }

    fun addBookmark(label: String) {
        val track = _playback.value.currentTrack ?: return
        val pos = _playback.value.positionMs
        viewModelScope.launch { repo.addBookmark(track.trackId, pos, label) }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch { repo.deleteBookmark(id) }
    }

    fun toggleFolderPinned(folderPath: String, currentlyPinned: Boolean) {
        viewModelScope.launch { repo.setFolderPinned(folderPath, !currentlyPinned) }
    }

    fun toggleFolderHidden(folderPath: String, currentlyHidden: Boolean) {
        viewModelScope.launch { repo.setFolderHidden(folderPath, !currentlyHidden) }
    }

    fun updateSkipSeconds(seconds: Int) {
        viewModelScope.launch {
            repo.setSkipSeconds(seconds)
            val args = Bundle().apply { putInt(CustomMediaCommands.EXTRA_SKIP_SECONDS, seconds) }
            controller?.sendCustomCommand(
                SessionCommand(CustomMediaCommands.ACTION_UPDATE_SKIP_SECONDS, Bundle.EMPTY),
                args
            )
        }
    }

    fun updateAutoRewindSeconds(seconds: Int) {
        viewModelScope.launch { repo.setAutoRewindSeconds(seconds) }
    }

    fun updateAutoPlayOnLaunch(enabled: Boolean) {
        viewModelScope.launch { repo.setAutoPlayOnLaunch(enabled) }
    }

    fun updateDarkThemeMode(mode: String) {
        viewModelScope.launch { repo.setDarkThemeMode(mode) }
    }

    fun updateAutoCheckUpdates(enabled: Boolean) {
        viewModelScope.launch { repo.setAutoCheckUpdates(enabled) }
    }

    fun checkForUpdates(manual: Boolean = true) {
        if (_updateState.value.isChecking || _updateState.value.isDownloading) return
        viewModelScope.launch {
            _updateState.update {
                it.copy(
                    isChecking = true,
                    statusMessage = if (manual) "Checking GitHub Releases..." else it.statusMessage
                )
            }
            when (val res = AppUpdater.checkForUpdate(BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME)) {
                is UpdateCheckResult.Available -> {
                    _updateState.update {
                        it.copy(
                            isChecking = false,
                            availableUpdate = res.info,
                            showDialog = true,
                            statusMessage = "Update v${res.info.versionName} available"
                        )
                    }
                }
                UpdateCheckResult.UpToDate -> {
                    _updateState.update {
                        it.copy(
                            isChecking = false,
                            availableUpdate = null,
                            statusMessage = if (manual) "You're on the latest version (v${BuildConfig.VERSION_NAME})" else null
                        )
                    }
                }
                is UpdateCheckResult.Error -> {
                    _updateState.update {
                        it.copy(
                            isChecking = false,
                            statusMessage = if (manual) res.message else null
                        )
                    }
                }
            }
        }
    }

    fun downloadAndInstallUpdate() {
        val info = _updateState.value.availableUpdate ?: return
        if (_updateState.value.isDownloading) return
        viewModelScope.launch {
            _updateState.update {
                it.copy(
                    isDownloading = true,
                    downloadProgress = 0f,
                    needsInstallPermission = false,
                    statusMessage = "Downloading v${info.versionName}..."
                )
            }
            val result = runCatching {
                AppUpdater.downloadApk(getApplication(), info) { progress ->
                    _updateState.update { it.copy(downloadProgress = progress) }
                }
            }
            result.onSuccess { apkFile ->
                val installResult = AppUpdater.triggerApkInstall(getApplication(), apkFile)
                _updateState.update {
                    it.copy(
                        isDownloading = false,
                        downloadProgress = 1f,
                        downloadedApk = apkFile,
                        needsInstallPermission = installResult == InstallTriggerResult.NEEDS_PERMISSION,
                        statusMessage = when (installResult) {
                            InstallTriggerResult.STARTED -> "Installer opened for v${info.versionName}"
                            InstallTriggerResult.NEEDS_PERMISSION -> "Allow 'Install unknown apps' for Resuma, then tap Install."
                            InstallTriggerResult.FAILED -> "Couldn't open package installer."
                        }
                    )
                }
            }.onFailure { err ->
                _updateState.update {
                    it.copy(
                        isDownloading = false,
                        statusMessage = err.message ?: "Download failed."
                    )
                }
            }
        }
    }

    fun retryInstallDownloadedApk() {
        val apk = _updateState.value.downloadedApk ?: return
        val installResult = AppUpdater.triggerApkInstall(getApplication(), apk)
        _updateState.update {
            it.copy(
                needsInstallPermission = installResult == InstallTriggerResult.NEEDS_PERMISSION,
                statusMessage = when (installResult) {
                    InstallTriggerResult.STARTED -> "Installer opened."
                    InstallTriggerResult.NEEDS_PERMISSION -> "Enable 'Allow from this source' for Resuma."
                    InstallTriggerResult.FAILED -> "Couldn't open package installer."
                }
            )
        }
    }

    fun dismissUpdateDialog() {
        _updateState.update { it.copy(showDialog = false) }
    }

    fun openUpdateDialog() {
        if (_updateState.value.availableUpdate != null) {
            _updateState.update { it.copy(showDialog = true) }
        }
    }

    fun addCustomSafFolder(uri: Uri) {
        viewModelScope.launch { repo.addCustomSafTreeUri(uri.toString()) }
    }

    override fun onCleared() {
        tickerJob?.cancel()
        sleepTimerJob?.cancel()
        controller?.release()
        super.onCleared()
    }
}
