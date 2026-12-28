package com.resuma.mp3player

import android.app.Application
import com.resuma.mp3player.data.local.AppDatabase
import com.resuma.mp3player.data.prefs.PlaybackPrefsStore
import com.resuma.mp3player.data.repository.AudioRepository
import com.resuma.mp3player.data.scanner.MediaStoreAudioScanner

class AppContainer(app: Application) {
    val database: AppDatabase = AppDatabase.getInstance(app)
    val prefsStore: PlaybackPrefsStore = PlaybackPrefsStore(app)
    val scanner: MediaStoreAudioScanner = MediaStoreAudioScanner(app)
    val repository: AudioRepository = AudioRepository(database, prefsStore, scanner)
}

class ResumaApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
