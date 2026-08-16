package com.book.player

import android.app.Application
import com.book.player.playback.AudioEngine
import com.book.player.repository.AudioboolRepository
import java.io.File

class BookPlayerApp : Application() {
    lateinit var repository: AudioboolRepository

    override fun onCreate() {
        super.onCreate()
        
        val dbPath = File(filesDir, "bookplayer.sqlite").absolutePath
        val cacheDir = File(filesDir, "covers").absolutePath
        if (!File(cacheDir).exists()) {
            File(cacheDir).mkdirs()
        }
        
        repository = AudioboolRepository(dbPath, cacheDir)
        AudioEngine.init(this, repository)
    }
}
