package com.shrovia.player

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.shrovia.player.download.BookDownloadManager
import com.shrovia.player.kestrel.KestrelKeys
import com.shrovia.player.playback.AudioEngine
import com.shrovia.player.playback.ChapterCacheManager
import com.shrovia.player.playback.PlaybackManager
import com.shrovia.player.playback.StreamingDiagnostics
import com.shrovia.player.repository.ShroviaRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class ShroviaApp : Application(), ImageLoaderFactory {
    companion object {
        @Volatile
        private var sharedClient: OkHttpClient? = null

        @Volatile
        private var streamingClient: OkHttpClient? = null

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
                sharedClient ?: run {
                    val dispatcher = Dispatcher().apply {
                        maxRequests = 32
                        maxRequestsPerHost = 12
                    }
                    OkHttpClient.Builder()
                        .dispatcher(dispatcher)
                        .connectTimeout(10, TimeUnit.SECONDS)
                        .readTimeout(20, TimeUnit.SECONDS)
                        .retryOnConnectionFailure(true)
                        .build()
                }.also { sharedClient = it }
            }
        }

        /**
         * Streaming child client derived via `.newBuilder()` so it shares the exact
         * ConnectionPool and Dispatcher while failing fast on dead Wi-Fi/VPN sockets.
         */
        fun getOrCreateStreamingHttpClient(): OkHttpClient {
            return streamingClient ?: synchronized(this) {
                streamingClient ?: getOrCreateHttpClient().newBuilder()
                    .callTimeout(0, TimeUnit.SECONDS)
                    .connectTimeout(4, TimeUnit.SECONDS)
                    .readTimeout(10, TimeUnit.SECONDS)
                    .build()
                    .also { streamingClient = it }
            }
        }

        /** Evicts idle/half-open pooled sockets immediately across network handoffs. */
        fun evictHttpConnections() {
            try {
                sharedClient?.connectionPool?.evictAll()
                streamingClient?.connectionPool?.evictAll()
            } catch (_: Exception) {}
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

    lateinit var chapterCacheManager: ChapterCacheManager
        private set

    lateinit var graph: AppGraph
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        getOrCreateHttpClient()

        val dbPath = migrateLegacyDatabaseIfNeeded(filesDir).absolutePath
        val cacheDir = File(filesDir, "covers").absolutePath
        if (!File(cacheDir).exists()) {
            File(cacheDir).mkdirs()
        }

        repository = ShroviaRepository(dbPath, cacheDir, sharedHttpClient, applicationContext = this)
        StreamingDiagnostics.init(File(filesDir, "streaming_diagnostics.jsonl"))
        chapterCacheManager = ChapterCacheManager(
            context = this,
            repository = repository,
            streamingHttpClient = getOrCreateStreamingHttpClient()
        )
        appScope.launch {
            val savedCapMb = repository.getSetting(KestrelKeys.STREAM_CACHE_CAP_MB_KEY)?.toIntOrNull()
            if (savedCapMb != null && savedCapMb != KestrelKeys.DEFAULT_STREAM_CACHE_CAP_MB) {
                chapterCacheManager.updateMaxCapMb(savedCapMb)
            }
            val savedMode = KestrelKeys.parseDeliveryMode(
                repository.getSetting(KestrelKeys.STREAM_DELIVERY_MODE_KEY)
            )
            chapterCacheManager.setDeliveryMode(savedMode)
        }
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
