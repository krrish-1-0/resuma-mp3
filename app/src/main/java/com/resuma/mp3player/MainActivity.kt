package com.resuma.mp3player

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.resuma.mp3player.ui.PlayerViewModel
import com.resuma.mp3player.ui.components.ConcentricRippleArtwork
import com.resuma.mp3player.ui.components.MiniPlayerBar
import com.resuma.mp3player.ui.screens.AllTracksTab
import com.resuma.mp3player.ui.screens.FoldersTab
import com.resuma.mp3player.ui.screens.HomeTab
import com.resuma.mp3player.ui.screens.NowPlayingScreen
import com.resuma.mp3player.ui.screens.SettingsTab
import com.resuma.mp3player.ui.theme.ResumaTheme

class MainActivity : ComponentActivity() {

    private val viewModel: PlayerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingAudioIntent(intent)

        setContent {
            val prefs by viewModel.prefs.collectAsStateWithLifecycle()
            ResumaTheme(themeMode = prefs.darkThemeMode) {
                ResumaRootApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingAudioIntent(intent)
    }

    private fun handleIncomingAudioIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            intent.data?.let { uri -> viewModel.openExternalUri(uri) }
        }
    }
}

@Composable
private fun ResumaRootApp(viewModel: PlayerViewModel) {
    val context = LocalContext.current
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val allTracks by viewModel.allTracks.collectAsStateWithLifecycle()
    val recentlyPlayed by viewModel.recentlyPlayed.collectAsStateWithLifecycle()
    val bookmarks by viewModel.currentBookmarks.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()

    val requiredPermissions = remember {
        buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.READ_MEDIA_AUDIO)
                add(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }.toTypedArray()
    }

    val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasAudioPermission = grants[audioPermission] == true
        if (hasAudioPermission) {
            viewModel.scanLibrary()
        }
    }

    val safFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.addCustomSafFolder(treeUri)
        }
    }

    LaunchedEffect(hasAudioPermission) {
        if (hasAudioPermission) {
            viewModel.scanLibrary()
        }
    }

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var selectedFolderPath by rememberSaveable { mutableStateOf<String?>(null) }
    var showNowPlaying by rememberSaveable { mutableStateOf(false) }

    if (!hasAudioPermission) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ConcentricRippleArtwork(
                isPlaying = false,
                modifier = Modifier.size(136.dp)
            )
            Spacer(Modifier.height(24.dp))
            Text(
                text = "Access Your Offline Audio",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Grant audio permission so Resuma can organize your folders, remember where you left off in every file, and show lock screen controls.",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(26.dp))
            Button(
                onClick = { permissionLauncher.launch(requiredPermissions) },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp)
            ) {
                Text("Grant Permission", fontWeight = FontWeight.SemiBold)
            }
        }
        return
    }

    if (showNowPlaying && playback.currentTrack != null) {
        BackHandler { showNowPlaying = false }
        NowPlayingScreen(
            state = playback,
            skipSeconds = prefs.skipSeconds,
            bookmarks = bookmarks,
            onClose = { showNowPlaying = false },
            onPlayPause = { viewModel.togglePlayPause() },
            onSeekTo = { viewModel.seekTo(it) },
            onSkipBack = { viewModel.skipBackward() },
            onSkipForward = { viewModel.skipForward() },
            onPrevious = { viewModel.skipPreviousTrack() },
            onNext = { viewModel.skipNextTrack() },
            onToggleShuffle = { viewModel.toggleShuffle() },
            onCycleRepeat = { viewModel.cycleRepeatMode() },
            onSpeedChange = { viewModel.setPlaybackSpeed(it) },
            onSleepMinutes = { viewModel.setSleepTimerMinutes(it) },
            onSleepEndOfTrack = { viewModel.setSleepAtEndOfTrack() },
            onToggleAbLoop = { viewModel.toggleAbLoopPoint() },
            onAddBookmark = { viewModel.addBookmark(it) },
            onDeleteBookmark = { viewModel.deleteBookmark(it) },
            onPlayQueueTrack = { track -> viewModel.playTrack(track, playback.currentQueue) }
        )
        return
    }

    val quickFolders = remember(folders) {
        val visible = folders.filter { !it.isHidden }
        val pinned = visible.filter { it.isPinned }
        if (pinned.isNotEmpty()) pinned else visible.take(6)
    }

    val navItemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = MaterialTheme.colorScheme.primary,
        selectedTextColor = MaterialTheme.colorScheme.primary,
        indicatorColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Column(modifier = Modifier.background(MaterialTheme.colorScheme.background)) {
                MiniPlayerBar(
                    state = playback,
                    skipSeconds = prefs.skipSeconds,
                    onExpand = { showNowPlaying = true },
                    onPlayPause = { viewModel.togglePlayPause() },
                    onSkipBack = { viewModel.skipBackward() },
                    onSkipForward = { viewModel.skipForward() }
                )
                HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.surfaceContainerHigh)
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 0.dp
                ) {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                        label = { Text("Home") },
                        colors = navItemColors
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                        label = { Text("Folders") },
                        colors = navItemColors
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Rounded.LibraryMusic, contentDescription = null) },
                        label = { Text("MP3s") },
                        colors = navItemColors
                    )
                    NavigationBarItem(
                        selected = selectedTab == 3,
                        onClick = { selectedTab = 3 },
                        icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                        label = { Text("Settings") },
                        colors = navItemColors
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (selectedTab) {
                0 -> HomeTab(
                    playback = playback,
                    recentlyPlayed = recentlyPlayed,
                    quickFolders = quickFolders,
                    onResumeCurrent = {
                        viewModel.ensurePlaying()
                        showNowPlaying = true
                    },
                    onTogglePlayPause = { viewModel.togglePlayPause() },
                    onOpenNowPlaying = { showNowPlaying = true },
                    onSeekTo = { viewModel.seekTo(it) },
                    onPlayTrack = { track -> viewModel.playTrack(track) },
                    onOpenFolder = { folder ->
                        selectedFolderPath = folder.folderPath
                        selectedTab = 1
                    },
                    onRescan = { viewModel.scanLibrary() }
                )

                1 -> FoldersTab(
                    folders = folders,
                    selectedFolderPath = selectedFolderPath,
                    playback = playback,
                    onSelectFolder = { selectedFolderPath = it },
                    onPlayTrack = { track, queue -> viewModel.playTrack(track, queue) },
                    onTogglePin = { path, pinned -> viewModel.toggleFolderPinned(path, pinned) },
                    onToggleHide = { path, hidden -> viewModel.toggleFolderHidden(path, hidden) },
                    onAddSafFolder = { safFolderLauncher.launch(null) }
                )

                2 -> AllTracksTab(
                    tracks = allTracks,
                    playback = playback,
                    onPlayTrack = { track, queue -> viewModel.playTrack(track, queue) }
                )

                3 -> SettingsTab(
                    prefs = prefs,
                    updateState = updateState,
                    hiddenFolders = folders.filter { it.isHidden },
                    onSkipSecondsChange = { viewModel.updateSkipSeconds(it) },
                    onAutoRewindChange = { viewModel.updateAutoRewindSeconds(it) },
                    onAutoPlayChange = { viewModel.updateAutoPlayOnLaunch(it) },
                    onThemeModeChange = { viewModel.updateDarkThemeMode(it) },
                    onAutoCheckUpdatesChange = { viewModel.updateAutoCheckUpdates(it) },
                    onCheckForUpdates = { viewModel.checkForUpdates(manual = true) },
                    onOpenUpdateDialog = { viewModel.openUpdateDialog() },
                    onUnhideFolder = { path -> viewModel.toggleFolderHidden(path, true) }
                )
            }
        }
    }

    val availableUpdate = updateState.availableUpdate
    if (updateState.showDialog && availableUpdate != null) {
        AlertDialog(
            onDismissRequest = {
                if (!availableUpdate.mandatory && !updateState.isDownloading) {
                    viewModel.dismissUpdateDialog()
                }
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = {
                Text(
                    text = "Resuma v${availableUpdate.versionName} Available",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = availableUpdate.releaseNotes,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (updateState.isDownloading) {
                        if (updateState.downloadProgress >= 0f) {
                            LinearProgressIndicator(
                                progress = { updateState.downloadProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                strokeCap = StrokeCap.Round
                            )
                            Text(
                                text = "Downloading ${(updateState.downloadProgress * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            )
                        }
                    } else if (!updateState.statusMessage.isNullOrBlank()) {
                        Text(
                            text = updateState.statusMessage!!,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (updateState.downloadedApk != null) {
                            viewModel.retryInstallDownloadedApk()
                        } else {
                            viewModel.downloadAndInstallUpdate()
                        }
                    },
                    enabled = !updateState.isDownloading,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    val btnText = when {
                        updateState.isDownloading -> "Downloading..."
                        updateState.needsInstallPermission -> "Open Installer"
                        updateState.downloadedApk != null -> "Install Now"
                        else -> "Update Now"
                    }
                    Text(btnText, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                if (!availableUpdate.mandatory && !updateState.isDownloading) {
                    TextButton(onClick = { viewModel.dismissUpdateDialog() }) {
                        Text("Later", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        )
    }
}
