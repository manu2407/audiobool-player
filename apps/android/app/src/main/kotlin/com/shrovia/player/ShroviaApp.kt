package com.shrovia.player

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.shrovia.player.download.BookDownloadManager
import com.shrovia.player.playback.AudioEngine
import com.shrovia.player.playback.PlaybackManager
import com.shrovia.player.repository.ShroviaRepository
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class ShroviaApp : Application(), ImageLoaderFactory {
    companion object {
        @Volatile
        private var sharedClient: OkHttpClient? = null

        fun migrateLegacyDatabaseIfNeeded(filesDir: File): File {
            val target = File(filesDir, "shrovia.sqlite")
            val legacy = File(filesDir, "bookplayer.sqlite")
            if (legacy.exists() && !target.exists()) {
                legacy.renameTo(target)
                listOf("-wal", "-shm").forEach { suffix ->
                    val oldSidecar = File(filesDir, "bookplayer.sqlite$suffix")
                    val newSidecar = File(filesDir, "shrovia.sqlite$suffix")
                    if (oldSidecar.exists() && !newSidecar.exists()) {
                        oldSidecar.renameTo(newSidecar)
                    }
                }
            }
            return target
        }

        fun getOrCreateHttpClient(): OkHttpClient {
            return sharedClient ?: synchronized(this) {
                sharedClient ?: OkHttpClient.Builder()
                    .connectTimeout(10, TimeUnit.SECONDS)
                    .readTimeout(20, TimeUnit.SECONDS)
                    .retryOnConnectionFailure(true)
                    .build()
                    .also { sharedClient = it }
            }
        }
    }

    val sharedHttpClient: OkHttpClient
        get() = getOrCreateHttpClient()

    lateinit var repository: ShroviaRepository

    // App-scoped so playback control survives Activity recreation (rotation, theme change).
    lateinit var playbackManager: PlaybackManager
        private set

    lateinit var downloadManager: BookDownloadManager
        private set

    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        getOrCreateHttpClient()

        val dbPath = migrateLegacyDatabaseIfNeeded(filesDir).absolutePath
        val cacheDir = File(filesDir, "covers").absolutePath
        if (!File(cacheDir).exists()) {
            File(cacheDir).mkdirs()
        }

        repository = ShroviaRepository(dbPath, cacheDir, sharedHttpClient)
        AudioEngine.init(this, repository)
        playbackManager = PlaybackManager(this)
        downloadManager = BookDownloadManager(this, repository)
        graph = AppGraph(this, repository, playbackManager, downloadManager, sharedHttpClient)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient { sharedHttpClient }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.15)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizePercent(0.05)
                    .build()
            }
            .crossfade(true)
            .respectCacheHeaders(false)
            .build()
    }
}
