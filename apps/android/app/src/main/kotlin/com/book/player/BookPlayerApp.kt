package com.book.player

import android.app.Application
import com.book.player.entitlement.EntitlementRepository
import com.book.player.playback.AudioEngine
import com.book.player.playback.PlaybackManager
import com.book.player.repository.BookPlayerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class BookPlayerApp : Application() {
    lateinit var repository: BookPlayerRepository

    lateinit var entitlementRepository: EntitlementRepository
        private set

    // App-scoped so playback control survives Activity recreation (rotation, theme change).
    lateinit var playbackManager: PlaybackManager
        private set

    // App-scoped fire-and-forget work; SupervisorJob keeps one failed task from cancelling siblings.
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()

        val dbPath = File(filesDir, "bookplayer.sqlite").absolutePath
        val cacheDir = File(filesDir, "covers").absolutePath
        if (!File(cacheDir).exists()) {
            File(cacheDir).mkdirs()
        }

        repository = BookPlayerRepository(dbPath, cacheDir)
        entitlementRepository = EntitlementRepository(repository)
        appScope.launch { entitlementRepository.initializeOnFirstLaunch() }
        AudioEngine.init(this, repository)
        playbackManager = PlaybackManager(this)
    }
}
