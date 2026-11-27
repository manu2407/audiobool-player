package com.book.player

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.book.player.download.BookDownloadManager
import com.book.player.entitlement.EntitlementRepository
import com.book.player.playback.AudioEngine
import com.book.player.playback.PlaybackManager
import com.book.player.repository.BookPlayerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class BookPlayerApp : Application(), ImageLoaderFactory {
    companion object {
        @Volatile
        private var sharedClient: OkHttpClient? = null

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

    lateinit var repository: BookPlayerRepository

    lateinit var entitlementRepository: EntitlementRepository
        private set

    // App-scoped so playback control survives Activity recreation (rotation, theme change).
    lateinit var playbackManager: PlaybackManager
        private set

    lateinit var downloadManager: BookDownloadManager
        private set

    // App-scoped fire-and-forget work; SupervisorJob keeps one failed task from cancelling siblings.
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        getOrCreateHttpClient()

        val dbPath = File(filesDir, "bookplayer.sqlite").absolutePath
        val cacheDir = File(filesDir, "covers").absolutePath
        if (!File(cacheDir).exists()) {
            File(cacheDir).mkdirs()
        }

        repository = BookPlayerRepository(dbPath, cacheDir, sharedHttpClient)
        entitlementRepository = EntitlementRepository(repository)
        appScope.launch { entitlementRepository.initializeOnFirstLaunch() }
        AudioEngine.init(this, repository)
        playbackManager = PlaybackManager(this)
        downloadManager = BookDownloadManager(this, repository)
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
