package com.audiobool.player

import android.app.Application
import com.audiobool.player.repository.AudioboolRepository
import java.io.File

class AudioboolApp : Application() {
    lateinit var repository: AudioboolRepository

    override fun onCreate() {
        super.onCreate()
        
        val dbPath = File(filesDir, "audiobool.sqlite").absolutePath
        val cacheDir = File(cacheDir, "covers").absolutePath
        if (!File(cacheDir).exists()) {
            File(cacheDir).mkdirs()
        }
        
        repository = AudioboolRepository(dbPath, cacheDir)
    }
}
