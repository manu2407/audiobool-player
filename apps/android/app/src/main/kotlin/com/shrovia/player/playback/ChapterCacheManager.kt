package com.shrovia.player.playback

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.PowerManager
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PriorityTaskManager
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.shrovia.player.kestrel.KestrelKeys
import com.shrovia.player.kestrel.KestrelPlugin
import com.shrovia.player.kestrel.StreamDeliveryMode
import com.shrovia.player.repository.ShroviaRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.io.File
import java.io.InterruptedIOException
import java.util.TreeSet
import kotlin.math.roundToLong

/**
 * Custom LRU [CacheEvictor] supporting:
 * - Runtime [maxBytes] resizing without tearing down [SimpleCache]
 * - Pinning active track's opening span `[0, 2 MB)` and EOF `moov` tail window
 *   `[fileSize - 20 MB, fileSize)` up to a 50% cap safety budget.
 */
@OptIn(UnstableApi::class)
class PinningLruCacheEvictor(initialMaxBytes: Long) : CacheEvictor {
    private val lock = Any()
    private val leastRecentlyUsed = TreeSet<CacheSpan>(::compareSpans)
    private var currentSize: Long = 0L

    @Volatile
    var maxBytes: Long = initialMaxBytes.coerceAtLeast(MIN_CAP_BYTES)
        private set

    @Volatile
    private var pinnedKey: String? = null

    @Volatile
    private var pinnedBookPrefix: String? = null

    @Volatile
    private var pinnedTailFloorBytes: Long = Long.MAX_VALUE

    @Volatile
    private var protectedWindowStartByte: Long = 0L

    @Volatile
    private var protectedWindowEndByte: Long = 0L

    override fun requiresCacheSpanTouches(): Boolean = true

    override fun onCacheInitialized() {}

    /**
     * Rebuilds [leastRecentlyUsed]/[currentSize] from spans already on disk
     * (SimpleCache does not replay onSpanAdded for pre-existing spans), so
     * the size cap is enforced after a process restart instead of counting
     * from zero while the cache keeps growing past the limit.
     */
    fun rebuildFrom(cache: Cache) {
        val snapshot = mutableListOf<CacheSpan>()
        for (key in cache.keys) {
            snapshot.addAll(cache.getCachedSpans(key))
        }
        synchronized(lock) {
            leastRecentlyUsed.clear()
            currentSize = 0L
            for (span in snapshot) {
                if (leastRecentlyUsed.add(span)) {
                    currentSize += span.length
                }
            }
        }
        evictCache(cache, 0L)
    }

    fun setPinnedTarget(cacheKey: String?, fileSizeBytes: Long) {
        pinnedKey = cacheKey
        pinnedBookPrefix = cacheKey?.substringBefore(":track:")?.takeIf { it.isNotBlank() }?.plus(":track:")
        pinnedTailFloorBytes = if (fileSizeBytes > 0L) {
            (fileSizeBytes - MOOV_TAIL_PIN_WINDOW_BYTES).coerceAtLeast(0L)
        } else {
            Long.MAX_VALUE
        }
        if (cacheKey == null) {
            protectedWindowStartByte = 0L
            protectedWindowEndByte = 0L
        }
    }

    /**
     * Protects unplayed bytes of the active segment `[startByte, endByte)` from LRU eviction
     * when downloading `Seg N+1`, so already-played spans `< startByte` are reclaimed first.
     */
    fun setProtectedSegmentWindow(startByte: Long, endByte: Long) {
        protectedWindowStartByte = startByte.coerceAtLeast(0L)
        protectedWindowEndByte = endByte.coerceAtLeast(protectedWindowStartByte)
    }

    fun updateMaxBytes(cache: Cache, newMaxBytes: Long) {
        maxBytes = newMaxBytes.coerceAtLeast(MIN_CAP_BYTES)
        evictCache(cache, 0L)
    }

    override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
        if (length != C.LENGTH_UNSET.toLong()) {
            evictCache(cache, length)
        }
    }

    override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        synchronized(lock) {
            if (leastRecentlyUsed.add(span)) {
                currentSize += span.length
            }
        }
        evictCache(cache, 0L)
    }

    override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
        synchronized(lock) {
            if (leastRecentlyUsed.remove(span)) {
                currentSize -= span.length
            }
        }
    }

    override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
        onSpanRemoved(cache, oldSpan)
        onSpanAdded(cache, newSpan)
    }

    internal fun isPinnedSpan(span: CacheSpan): Boolean {
        val active = pinnedKey ?: return false
        if (span.key != active) return false
        return span.position == 0L || span.position >= pinnedTailFloorBytes
    }

    internal fun isProtectedActiveSegmentSpan(span: CacheSpan): Boolean =
        isSpanInProtectedWindow(
            spanKey = span.key,
            spanPos = span.position,
            spanLength = span.length,
            activeKey = pinnedKey,
            winStart = protectedWindowStartByte,
            winEnd = protectedWindowEndByte
        )

    private fun evictCache(cache: Cache, requiredSpace: Long) {
        val targetCap = maxBytes
        // Strict 4-tier eviction order:
        // 1. Old/other books (LRU)
        // 2. Unpinned & already-played spans of active book (LRU, < playhead)
        // 3. Unplayed active segment remainder (only if cache cannot hold Seg N + MOOV)
        // 4. Pinned head + EOF moov spans (last resort).
        for (tier in 1..4) {
            while (true) {
                val victim: CacheSpan? = synchronized(lock) {
                    if (currentSize + requiredSpace <= targetCap || leastRecentlyUsed.isEmpty()) {
                        null
                    } else {
                        val bookPrefix = pinnedBookPrefix
                        when (tier) {
                            1 -> leastRecentlyUsed.firstOrNull { candidate ->
                                !isPinnedSpan(candidate) && (bookPrefix == null || !candidate.key.startsWith(bookPrefix))
                            }
                            2 -> leastRecentlyUsed.firstOrNull { candidate ->
                                !isPinnedSpan(candidate) && !isProtectedActiveSegmentSpan(candidate)
                            }
                            3 -> leastRecentlyUsed.firstOrNull { candidate -> !isPinnedSpan(candidate) }
                            else -> leastRecentlyUsed.firstOrNull()
                        }
                    }
                }
                if (victim == null) break
                cache.removeSpan(victim)
            }
        }
    }

    companion object {
        private const val MIN_CAP_BYTES = 16L * 1024L * 1024L
        private const val MOOV_TAIL_PIN_WINDOW_BYTES = 20L * 1024L * 1024L

        internal fun isSpanInProtectedWindow(
            spanKey: String,
            spanPos: Long,
            spanLength: Long,
            activeKey: String?,
            winStart: Long,
            winEnd: Long
        ): Boolean {
            if (activeKey == null || spanKey != activeKey) return false
            if (winEnd <= winStart) return false
            return spanPos + spanLength > winStart && spanPos < winEnd
        }

        private fun compareSpans(lhs: CacheSpan, rhs: CacheSpan): Int {
            val dt = lhs.lastTouchTimestamp - rhs.lastTouchTimestamp
            if (dt == 0L) return lhs.compareTo(rhs)
            return if (dt < 0L) -1 else 1
        }
    }
}

/**
 * Process-wide singleton owner of Tier-1 [SimpleCache], shared [PriorityTaskManager]
 * playback-vs-prefetch arbitration, M4B seek-map indexing, and contiguous 20-40 minute
 * rolling disk prefetching.
 */
@OptIn(UnstableApi::class)
@kotlin.OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ChapterCacheManager(
    context: Context,
    private val repository: ShroviaRepository,
    private val streamingHttpClient: OkHttpClient,
    initialMaxBytes: Long = KestrelKeys.DEFAULT_STREAM_CACHE_CAP_MB * 1024L * 1024L
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    private val dbProvider = StandaloneDatabaseProvider(appContext)
    val evictor = PinningLruCacheEvictor(initialMaxBytes)
    val cacheDir = File(appContext.cacheDir, "kestrel_stream_cache").apply { mkdirs() }
    val simpleCache = SimpleCache(cacheDir, evictor, dbProvider)

    init {
        // Enforce the size cap against spans already on disk from prior runs
        // without blocking Application.onCreate() on SimpleCache initialization.
        scope.launch {
            evictor.rebuildFrom(simpleCache)
            _usedBytes.value = simpleCache.cacheSpace
        }
    }
    private val seekIndexStore = M4bSeekIndexStore(File(appContext.cacheDir, "kestrel_seek_index"))

    /**
     * Shared priority arbiter between ExoPlayer active playback (`C.PRIORITY_PLAYBACK = 0`)
     * and rolling/background caching (`PRIORITY_PRELOAD = -3000`).
     */
    val priorityTaskManager = PriorityTaskManager()

    private val _usedBytes = MutableStateFlow(0L)
    val usedBytes: StateFlow<Long> = _usedBytes.asStateFlow()

    @Volatile
    private var activeBookId: String? = null

    @Volatile
    private var activeTrackIndex: Int = 0

    @Volatile
    private var activeCacheKey: String? = null

    @Volatile
    private var activeFileSizeBytes: Long = 0L

    @Volatile
    private var activeBookTitle: String = ""

    @Volatile
    private var activeDurationMs: Long = 0L

    @Volatile
    private var activeFormat: String = "m4b"

    @Volatile
    private var activeBitrateKbps: Long = 128L

    @Volatile
    private var activeSpeed: Float = 1.0f

    @Volatile
    private var activeContentEtag: String? = null

    @Volatile
    private var isPlayingNow: Boolean = false

    @Volatile
    private var isBufferingPreempted: Boolean = false

    @Volatile
    var deliveryMode: StreamDeliveryMode = StreamDeliveryMode.SEGMENTED_30M
        private set

    fun setDeliveryMode(mode: StreamDeliveryMode) {
        if (deliveryMode == mode) return
        deliveryMode = mode
        NetworkSpeedometer.setDeliveryMode(mode)
        if (mode == StreamDeliveryMode.LIVE_STREAM) {
            cancelPrefetch()
            publishDiagnosticsSnapshot(activeSegmentLabelOverride = "Live Stream Mode")
        } else if (isPlayingNow && !isBufferingPreempted) {
            kickHorizonSchedulerIfNeeded()
        } else {
            publishDiagnosticsSnapshot()
        }
    }

    @Volatile
    private var latestPositionMs: Long = 0L

    @Volatile
    private var pendingNextTrack: NextTrackTarget? = null

    @Volatile
    private var activeSeekIndex: M4bTrackSeekIndex? = null

    @Volatile
    private var activeSegments: List<RollingSegment> = emptyList()

    @Volatile
    private var prewarmedNextKey: String? = null

    @Volatile
    private var forceRouteReprobeNextOpen: Boolean = false

    @Volatile
    private var activeWriter: CacheWriter? = null

    @Volatile
    private var prefetchJob: Job? = null

    @Volatile
    private var deferredRetryJob: Job? = null

    private data class NextTrackTarget(
        val trackIndex: Int,
        val contentEtag: String?,
        val fileSizeBytes: Long
    )

    /**
     * Guards against OkHttpDataSource splicing a `200 OK` response (when Kestrel's `If-Range`
     * validator detects a changed file) onto already-cached prefix fragments.
     */
    private val guardedStreamingClient = streamingHttpClient.newBuilder()
        .addInterceptor(buildIfRangeGuardInterceptor { failedUrl, staleIfRangeHeader ->
            val cleanStaleEtag = staleIfRangeHeader?.trim()?.trim('"')
            parseBookAndTrack(failedUrl)?.let { (bookId, trackIdx) ->
                invalidateStreamTrackCache(bookId, trackIdx, cleanStaleEtag)
            }
            StreamingDiagnostics.recordEvent(
                DiagnosticCategory.CACHE,
                "If-Range mismatch (HTTP 200); evicted stale cache",
                failedUrl.substringBefore('?')
            )
        })
        .build()

    private val okHttpUpstreamFactory = OkHttpDataSource.Factory(guardedStreamingClient)
        .setTransferListener(NetworkSpeedometer)

    private val resolvingUpstreamFactory = ResolvingDataSource.Factory(okHttpUpstreamFactory) { dataSpec ->
        resolveUpstreamDataSpec(dataSpec)
    }

    private val cacheKeyFactory = CacheKeyFactory { dataSpec ->
        dataSpec.key ?: deriveCacheKeyFromUri(dataSpec.uri)
    }

    private val cacheEventListener = object : CacheDataSource.EventListener {
        override fun onCachedBytesRead(cacheSizeBytes: Long, cachedBytesRead: Long) {
            StreamingDiagnostics.recordCacheHitBytes(cachedBytesRead)
        }

        override fun onCacheIgnored(reason: Int) {
            StreamingDiagnostics.recordEvent(
                DiagnosticCategory.CACHE,
                "Cache bypassed",
                "reason=$reason"
            )
        }
    }

    private val cacheDataSourceFactory = CacheDataSource.Factory()
        .setCache(simpleCache)
        .setUpstreamDataSourceFactory(resolvingUpstreamFactory)
        .setCacheWriteDataSinkFactory(
            CacheDataSink.Factory()
                .setCache(simpleCache)
                .setFragmentSize(FRAGMENT_SIZE_BYTES)
        )
        .setCacheKeyFactory(cacheKeyFactory)
        .setEventListener(cacheEventListener)
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    private val prefetchDataSourceFactory = CacheDataSource.Factory()
        .setCache(simpleCache)
        .setUpstreamDataSourceFactory(resolvingUpstreamFactory)
        .setUpstreamPriorityTaskManager(priorityTaskManager)
        .setUpstreamPriority(PRIORITY_PRELOAD)
        .setCacheWriteDataSinkFactory(
            CacheDataSink.Factory()
                .setCache(simpleCache)
                .setFragmentSize(FRAGMENT_SIZE_BYTES)
        )
        .setCacheKeyFactory(cacheKeyFactory)

    fun buildPlaybackDataSourceFactory(): DataSource.Factory {
        val localFactory = DefaultDataSource.Factory(appContext, resolvingUpstreamFactory)
        return DataSource.Factory {
            RoutingDataSource(
                cacheDataSource = cacheDataSourceFactory.createDataSource(),
                localDataSource = localFactory.createDataSource()
            )
        }
    }

    fun invalidateStreamTrackCache(bookId: String, trackIndex: Int, oldEtag: String? = null) {
        val cleanBook = bookId.removePrefix("kestrel-")
        val key = KestrelKeys.kestrelCacheKey(cleanBook, trackIndex, oldEtag)
        runCatching { simpleCache.removeResource(key) }
        if (!oldEtag.isNullOrBlank()) {
            runCatching { simpleCache.removeResource(KestrelKeys.kestrelCacheKey(cleanBook, trackIndex, null)) }
        }
        if (activeBookId?.removePrefix("kestrel-") == cleanBook && activeTrackIndex == trackIndex) {
            activeSeekIndex = null
            activeSegments = emptyList()
            prewarmedNextKey = null
        }
        repository.invalidateTrackMetaCache(cleanBook, trackIndex)
        _usedBytes.value = simpleCache.cacheSpace
    }

    fun notifyUpstreamIoFailure(failedUri: String?, isRouteFailure: Boolean = true) {
        if (!isRouteFailure) return
        repository.markKestrelUrlFailed(failedUri, invalidateRoute = true)
        forceRouteReprobeNextOpen = true
    }

    fun updateActiveStreamTarget(
        bookId: String?,
        trackIndex: Int,
        contentEtag: String?,
        fileSizeBytes: Long,
        bitrateKbps: Long,
        speed: Float,
        durationMs: Long = 0L,
        format: String = "m4b",
        bookTitle: String = ""
    ) {
        if (bookId == null || !bookId.startsWith("kestrel-")) {
            cancelPrefetch()
            activeBookId = null
            activeBookTitle = ""
            activeCacheKey = null
            activeFileSizeBytes = 0L
            activeDurationMs = 0L
            activeContentEtag = null
            activeSeekIndex = null
            activeSegments = emptyList()
            pendingNextTrack = null
            prewarmedNextKey = null
            evictor.setPinnedTarget(null, 0L)
            StreamingDiagnostics.updateSeekIndexStatus("Local playback")
            StreamingDiagnostics.updateDiskCacheHorizon(
                diskCachedAheadMs = 0L,
                contiguousEndMs = 0L,
                activeSegmentLabel = "Local",
                activeSegmentIndex = 0,
                readySegmentCount = 0,
                totalSegmentCount = 0,
                segments = emptyList(),
                audioStructure = StreamAudioStructure(),
                storageSummary = currentStorageSummary()
            )
            return
        }
        val key = KestrelKeys.kestrelCacheKey(bookId, trackIndex, contentEtag)
        if (key != activeCacheKey) {
            cancelPrefetch()
            isBufferingPreempted = false
            prewarmedNextKey = null
            pendingNextTrack = null
            activeSeekIndex = null
            activeSegments = emptyList()
            StreamingDiagnostics.updateSeekIndexStatus("Indexing pending")
        }
        activeBookId = bookId
        if (bookTitle.isNotBlank()) {
            activeBookTitle = bookTitle
        }
        activeTrackIndex = trackIndex
        activeCacheKey = key
        activeContentEtag = contentEtag
        activeFileSizeBytes = fileSizeBytes
        if (durationMs > 0L) {
            activeDurationMs = durationMs
        }
        if (format.isNotBlank()) {
            activeFormat = format
        }
        activeBitrateKbps = bitrateKbps.coerceAtLeast(32L)
        activeSpeed = speed.coerceIn(0.5f, 3.0f)
        evictor.setPinnedTarget(key, fileSizeBytes)
        _usedBytes.value = simpleCache.cacheSpace
        publishDiagnosticsSnapshot()
    }

    fun updatePlaybackState(isPlaying: Boolean, speed: Float) {
        isPlayingNow = isPlaying
        activeSpeed = speed.coerceIn(0.5f, 3.0f)
        if (!isPlaying) {
            cancelPrefetch()
        } else if (!isBufferingPreempted) {
            kickHorizonSchedulerIfNeeded()
        }
        _usedBytes.value = simpleCache.cacheSpace
    }

    /**
     * Pauses rolling prefetching when ExoPlayer enters `STATE_BUFFERING` so playback reads
     * take precedence, cancelling an in-flight writer only when the warm contiguous disk
     * runway is thin (< 3 min) rather than thrashing a warm horizon on brief stalls.
     */
    fun onPlaybackBufferingPreempt(reason: String = "Player STATE_BUFFERING") {
        val contiguousAheadMs = estimateCurrentContiguousAheadMs()
        val hadActiveWriter = activeWriter != null || prefetchJob?.isActive == true
        isBufferingPreempted = true
        if (hadActiveWriter && contiguousAheadMs < 180_000L) {
            cancelPrefetch()
            StreamingDiagnostics.recordPreemption(reason)
        } else if (hadActiveWriter) {
            StreamingDiagnostics.recordEvent(
                DiagnosticCategory.PREFETCH,
                "Paused horizon loop for buffering (${contiguousAheadMs / 1000L}s cached)",
                reason
            )
        }
        publishDiagnosticsSnapshot(
            contiguousAheadOverrideMs = contiguousAheadMs,
            activeSegmentLabelOverride = if (hadActiveWriter) "Yielded to playback" else "Paused"
        )
    }

    /**
     * Allows the rolling horizon scheduler to resume once playback stabilizes in `STATE_READY`.
     */
    fun onPlaybackReadyResume() {
        val wasPreempted = isBufferingPreempted
        isBufferingPreempted = false
        if (wasPreempted) {
            StreamingDiagnostics.recordEvent(
                DiagnosticCategory.PREFETCH,
                "Playback ready; resuming horizon check"
            )
        }
        if (isPlayingNow) {
            kickHorizonSchedulerIfNeeded()
        }
    }

    fun onNetworkRestored() {
        scope.launch {
            var resetAny = false
            mutateSegment(predicate = { it.state == SegmentCacheState.FAILED_RETRYING }) { seg ->
                resetAny = true
                seg.copy(retryCount = 0, nextRetryAtMs = 0L, state = SegmentCacheState.QUEUED)
            }
            if (resetAny || (isPlayingNow && !isBufferingPreempted)) {
                kickHorizonSchedulerIfNeeded()
            }
        }
    }

    /**
     * Called on every playback progress tick (~2s) to keep the rolling 20-40 minute disk horizon
     * topped up for single-file M4Bs and pre-warm Track N+1 once Track N reaches >= 50%.
     */
    fun onActiveTrackProgress(
        positionMs: Long,
        durationMs: Long,
        nextTrackIndex: Int?,
        nextTrackEtag: String?,
        nextTrackSizeBytes: Long
    ) {
        val bookId = activeBookId ?: return
        if (!bookId.startsWith("kestrel-")) return

        latestPositionMs = positionMs.coerceAtLeast(0L)
        if (durationMs > 0L) {
            activeDurationMs = durationMs
        }
        if (nextTrackIndex != null && nextTrackIndex >= 0) {
            val nextKey = KestrelKeys.kestrelCacheKey(bookId, nextTrackIndex, nextTrackEtag)
            pendingNextTrack = if (durationMs > 0L && isHalfwayCompleted(positionMs, durationMs) && nextKey != prewarmedNextKey) {
                NextTrackTarget(nextTrackIndex, nextTrackEtag, nextTrackSizeBytes)
            } else {
                null
            }
        } else {
            pendingNextTrack = null
        }

        if (!isPlayingNow || isBufferingPreempted) return
        kickHorizonSchedulerIfNeeded()
    }

    /**
     * True when the active network is unmetered (home Wi-Fi etc.). Fails open
     * (true) when ConnectivityManager/capabilities are unavailable so unknown
     * transports keep current behavior. Gates *automatic* prefetch only —
     * explicit playback and user-tapped downloads are never blocked by this.
     */
    private fun isOnUnmeteredNetwork(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    private fun kickHorizonSchedulerIfNeeded() {
        val bookId = activeBookId ?: return
        val cacheKey = activeCacheKey ?: return
        if (deliveryMode != StreamDeliveryMode.SEGMENTED_30M) return
        if (!bookId.startsWith("kestrel-") || !isPlayingNow || isBufferingPreempted) return
        if (prefetchJob?.isActive == true) return
        // Automatic horizon prefetch is unmetered-only: on cellular, playback
        // streams on demand instead of burning data on segments the listener
        // may never reach. Progress ticks / network-restore kicks resume
        // prefetch automatically once back on Wi-Fi.
        if (!isOnUnmeteredNetwork()) return

        prefetchJob = scope.launch {
            runHorizonCycle(
                bookId = bookId,
                trackIndex = activeTrackIndex,
                cacheKey = cacheKey,
                contentEtag = activeContentEtag,
                fileSizeBytes = activeFileSizeBytes,
                durationMs = activeDurationMs,
                format = activeFormat,
                bitrateKbps = activeBitrateKbps
            )
        }
    }

    fun cancelPrefetch() {
        activeWriter?.cancel()
        activeWriter = null
        deferredRetryJob?.cancel()
        deferredRetryJob = null
        prefetchJob?.cancel()
        prefetchJob = null
        mutateSegment(
            predicate = {
                it.state == SegmentCacheState.DOWNLOADING || it.state == SegmentCacheState.VERIFYING
            }
        ) { it.copy(state = SegmentCacheState.QUEUED) }
    }

    private fun scheduleDeferredHorizonRetry(delayMs: Long) {
        deferredRetryJob?.cancel()
        deferredRetryJob = scope.launch {
            delay(delayMs.coerceIn(500L, 60_000L))
            if (isPlayingNow && !isBufferingPreempted) {
                kickHorizonSchedulerIfNeeded()
            }
        }
    }

    fun updateMaxCapMb(capMb: Int) {
        val clampedMb = capMb.coerceIn(64, 256)
        scope.launch {
            cancelPrefetch()
            evictor.updateMaxBytes(simpleCache, clampedMb * 1024L * 1024L)
            _usedBytes.value = simpleCache.cacheSpace
            publishDiagnosticsSnapshot()
        }
    }

    fun clearCacheSafely(keepActiveTrack: Boolean = true) {
        scope.launch {
            cancelPrefetch()
            val keep = if (keepActiveTrack) activeCacheKey else null
            for (key in simpleCache.keys.toList()) {
                if (key != keep) {
                    try {
                        simpleCache.removeResource(key)
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed removing cache key $key", e)
                    }
                }
            }
            seekIndexStore.clearAll(
                exceptBookId = if (keepActiveTrack) activeBookId else null,
                exceptTrackIndex = if (keepActiveTrack) activeTrackIndex else null
            )
            if (!keepActiveTrack) {
                activeSegments = emptyList()
                activeSeekIndex = null
            }
            _usedBytes.value = simpleCache.cacheSpace
            publishDiagnosticsSnapshot(
                activeSegmentLabelOverride = if (!keepActiveTrack) "Cleared" else null
            )
        }
    }

    fun refreshUsageSnapshot(): Long {
        val space = simpleCache.cacheSpace
        _usedBytes.value = space
        publishDiagnosticsSnapshot()
        return space
    }

    private fun currentStorageSummary(): StreamStorageSummary {
        val key = activeCacheKey
        val activeCachedBytes = if (key != null) {
            runCatching { simpleCache.getCachedSpans(key).sumOf { it.length } }.getOrDefault(0L)
        } else 0L
        return StreamStorageSummary(
            cacheDirectoryPath = cacheDir.absolutePath,
            indexDirectoryPath = seekIndexStore.directoryPath,
            activeTrackCachedBytes = activeCachedBytes,
            activeTrackTotalBytes = activeFileSizeBytes,
            totalStreamCacheBytes = simpleCache.cacheSpace,
            maxStreamCacheBytes = evictor.maxBytes
        )
    }

    private fun currentAudioStructure(): StreamAudioStructure {
        val idx = activeSeekIndex
        val firstDurMs = idx?.serverSegments?.firstOrNull()?.let { (it.endMs - it.startMs).coerceAtLeast(1L) }
            ?: activeSegments.firstOrNull()?.let { (it.endMs - it.startMs).coerceAtLeast(1L) }
            ?: RollingSegmentPlanner.SEGMENT_DURATION_MS
        val sourceLabel = when (idx?.kind) {
            SeekIndexKind.SERVER_MANIFEST -> "Server 30m Index"
            SeekIndexKind.EXACT_SEEK_MAP -> "Device MP4 Index"
            SeekIndexKind.BITRATE_ESTIMATE -> "Bitrate Estimate"
            null -> if (deliveryMode == StreamDeliveryMode.LIVE_STREAM) "Live HTTP Range" else "Pending Index"
        }
        val codecRaw = idx?.codec?.takeIf { it.isNotBlank() }
            ?: if (activeFormat.equals("mp3", ignoreCase = true)) "mp3" else "aac"
        return StreamAudioStructure(
            bookTitle = activeBookTitle,
            containerFormat = activeFormat.uppercase(),
            codecLabel = codecRaw.uppercase(),
            sampleRateHz = idx?.sampleRateHz ?: 0L,
            channels = idx?.channels ?: 0,
            bitrateKbps = activeBitrateKbps,
            durationMs = idx?.durationMs ?: activeDurationMs,
            segmentDurationMs = firstDurMs,
            sourceKindLabel = sourceLabel
        )
    }

    private fun publishDiagnosticsSnapshot(
        segmentsOverride: List<RollingSegment>? = null,
        contiguousAheadOverrideMs: Long? = null,
        activeSegmentLabelOverride: String? = null
    ) {
        val segs = segmentsOverride ?: activeSegments
        val key = activeCacheKey
        val eval = if (segs.isNotEmpty()) {
            RollingSegmentPlanner.evaluateHorizon(segs, latestPositionMs)
        } else null
        if (eval != null && segs.isNotEmpty()) {
            val curSeg = segs.getOrNull(eval.currentSegmentIndex)
            if (curSeg != null) {
                val segEndByte = curSeg.effectiveRanges.maxOfOrNull { it.endExclusive } ?: (curSeg.byteStart + curSeg.byteLength)
                val segStartByte = curSeg.effectiveRanges.minOfOrNull { it.startByte } ?: curSeg.byteStart
                val segDur = (curSeg.endMs - curSeg.startMs).coerceAtLeast(1L)
                val fracPlayed = ((latestPositionMs - curSeg.startMs).toDouble() / segDur.toDouble()).coerceIn(0.0, 1.0)
                val spanLen = (segEndByte - segStartByte).coerceAtLeast(0L)
                // Keep 2 MB behind the playhead protected, while allowing earlier played audio to be evicted first.
                val playheadByte = segStartByte + (spanLen * fracPlayed).toLong()
                val winStart = (playheadByte - FRAGMENT_SIZE_BYTES).coerceAtLeast(segStartByte)
                evictor.setProtectedSegmentWindow(winStart, segEndByte)
            }
        }
        val aheadMs = contiguousAheadOverrideMs ?: eval?.contiguousAheadMs ?: 0L
        val endMs = if (contiguousAheadOverrideMs != null) {
            latestPositionMs + contiguousAheadOverrideMs
        } else {
            eval?.contiguousEndMs ?: latestPositionMs
        }
        val targetIdx = eval?.nextSegmentToFetch?.index ?: -1
        val curIdx = eval?.currentSegmentIndex ?: 0

        val segmentSnapshots = if (segs.isEmpty()) {
            emptyList()
        } else {
            segs.map { seg ->
                val ranges = seg.effectiveRanges
                val expectedBytes = ranges.sumOf { it.lengthBytes }.coerceAtLeast(0L)
                val cachedBytes = if (key != null) {
                    runCatching {
                        ranges.sumOf { r -> simpleCache.getCachedBytes(key, r.startByte, r.lengthBytes) }
                    }.getOrDefault(0L)
                } else 0L
                val displayState = when (seg.state) {
                    SegmentCacheState.READY -> SegmentDisplayState.READY
                    SegmentCacheState.DOWNLOADING, SegmentCacheState.VERIFYING -> SegmentDisplayState.DOWNLOADING
                    SegmentCacheState.FAILED_RETRYING -> SegmentDisplayState.FAILED
                    SegmentCacheState.QUEUED -> SegmentDisplayState.NEXT_QUEUED
                    SegmentCacheState.NOT_CACHED -> if (seg.index == targetIdx) {
                        SegmentDisplayState.NEXT_QUEUED
                    } else {
                        SegmentDisplayState.NOT_CACHED
                    }
                }
                SegmentSnapshot(
                    index = seg.index,
                    startMs = seg.startMs,
                    endMs = seg.endMs,
                    cachedBytes = cachedBytes.coerceAtMost(expectedBytes),
                    totalBytes = expectedBytes,
                    state = displayState,
                    isCurrent = seg.index == curIdx
                )
            }
        }

        val label = activeSegmentLabelOverride ?: when {
            deliveryMode == StreamDeliveryMode.LIVE_STREAM -> "Live Stream Mode"
            eval == null -> "Waiting for playback"
            eval.nextSegmentToFetch != null -> "Seg #${eval.nextSegmentToFetch.index + 1}/${eval.totalSegmentCount} · QUEUED"
            else -> "Horizon ${aheadMs / 60_000L}m READY"
        }

        StreamingDiagnostics.updateDiskCacheHorizon(
            diskCachedAheadMs = aheadMs,
            contiguousEndMs = endMs,
            activeSegmentLabel = label,
            activeSegmentIndex = curIdx,
            readySegmentCount = eval?.readySegmentCount ?: 0,
            totalSegmentCount = eval?.totalSegmentCount ?: 0,
            segments = segmentSnapshots,
            audioStructure = currentAudioStructure(),
            storageSummary = currentStorageSummary()
        )
    }

    private fun runHorizonCycle(
        bookId: String,
        trackIndex: Int,
        cacheKey: String,
        contentEtag: String?,
        fileSizeBytes: Long,
        durationMs: Long,
        format: String,
        bitrateKbps: Long
    ) {
        val trackUri = KestrelPlugin.buildLogicalStreamUri(bookId.removePrefix("kestrel-"), trackIndex)
        val seekIndex = ensureSeekIndex(
            trackUri = trackUri,
            cacheKey = cacheKey,
            bookId = bookId,
            trackIndex = trackIndex,
            contentEtag = contentEtag,
            fileSizeBytes = fileSizeBytes,
            durationMs = durationMs,
            format = format,
            bitrateKbps = bitrateKbps
        )
        if (seekIndex == null || isBufferingPreempted || !isPlayingNow) {
            return
        }

        // Rebuild segment list on track/index change, otherwise refresh disk verification truth
        // and recover any orphaned DOWNLOADING/VERIFYING segment back to QUEUED.
        var segments = if (activeSegments.isEmpty() || activeSeekIndex != seekIndex) {
            activeSeekIndex = seekIndex
            RollingSegmentPlanner.buildSegments(seekIndex) { byteStart, byteLen ->
                simpleCache.getCachedBytes(cacheKey, byteStart, byteLen) >= byteLen
            }
        } else {
            RollingSegmentPlanner.refreshVerificationFromDisk(
                activeSegments,
                resetStaleActiveStates = true
            ) { byteStart, byteLen ->
                simpleCache.getCachedBytes(cacheKey, byteStart, byteLen) >= byteLen
            }
        }
        activeSegments = segments

        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "shrovia:prefetch")
            ?.apply { setReferenceCounted(false) }

        var locksHeld = false
        var lastWakeLockRenewAtMs = 0L
        fun acquireLocksOnce(forceRenew: Boolean = false) {
            val now = System.currentTimeMillis()
            if (!locksHeld || forceRenew || now - lastWakeLockRenewAtMs >= 30_000L) {
                lastWakeLockRenewAtMs = now
                try {
                    wakeLock?.acquire(PREFETCH_LOCK_TIMEOUT_MS)
                    locksHeld = wakeLock != null
                } catch (e: SecurityException) {
                    locksHeld = false
                    Log.w(TAG, "Failed to acquire prefetch wake lock", e)
                }
            }
        }

        try {
            while (scope.isActive && isPlayingNow && !isBufferingPreempted && cacheKey == activeCacheKey) {
                val eval = RollingSegmentPlanner.evaluateHorizon(
                    segments = segments,
                    currentPosMs = latestPositionMs
                )
                val target = eval.nextSegmentToFetch
                publishDiagnosticsSnapshot(segmentsOverride = segments)

                if (target == null) {
                    // Horizon filled up to 40m (or end of track): pre-warm Track N+1 if >= 50%.
                    val next = pendingNextTrack
                    if (next != null) {
                        acquireLocksOnce()
                        executePrewarmNextTrack(bookId, next)
                    }
                    break
                }

                // If urgent (< 20m) is covered and Track N+1 is eligible at 50%, prewarm head+moov too.
                if (!eval.isUrgent && pendingNextTrack != null) {
                    val next = pendingNextTrack
                    if (next != null) {
                        acquireLocksOnce()
                        executePrewarmNextTrack(bookId, next)
                    }
                }

                acquireLocksOnce()

                // QUEUED -> DOWNLOADING
                segments = mutateSegment(target.index) {
                    it.copy(state = SegmentCacheState.DOWNLOADING)
                }
                publishDiagnosticsSnapshot(
                    segmentsOverride = segments,
                    contiguousAheadOverrideMs = eval.contiguousAheadMs,
                    activeSegmentLabelOverride = "Seg #${target.index + 1}/${eval.totalSegmentCount} · DOWNLOADING"
                )

                var outcomePreempted = false
                var outcomeError: Exception? = null
                var lastProgressEmitAtMs = 0L
                val progressListener = CacheWriter.ProgressListener { _, _, _ ->
                    val nowMs = System.currentTimeMillis()
                    if (nowMs - lastProgressEmitAtMs >= 500L) {
                        lastProgressEmitAtMs = nowMs
                        acquireLocksOnce()
                        _usedBytes.value = simpleCache.cacheSpace
                        publishDiagnosticsSnapshot(
                            segmentsOverride = segments,
                            contiguousAheadOverrideMs = eval.contiguousAheadMs,
                            activeSegmentLabelOverride = "Seg #${target.index + 1}/${eval.totalSegmentCount} · DOWNLOADING"
                        )
                    }
                }
                try {
                    priorityTaskManager.add(PRIORITY_PRELOAD)
                    for (range in target.effectiveRanges) {
                        if (!scope.isActive || !isPlayingNow || isBufferingPreempted || cacheKey != activeCacheKey) {
                            outcomePreempted = true
                            break
                        }
                        if (simpleCache.getCachedBytes(cacheKey, range.startByte, range.lengthBytes) >= range.lengthBytes) {
                            continue
                        }
                        val dataSpec = DataSpec.Builder()
                            .setUri(trackUri)
                            .setKey(cacheKey)
                            .setPosition(range.startByte)
                            .setLength(range.lengthBytes)
                            .build()
                        val writer = CacheWriter(
                            prefetchDataSourceFactory.createDataSourceForDownloading(),
                            dataSpec,
                            null,
                            progressListener
                        )
                        activeWriter = writer
                        writer.cache()
                    }
                } catch (e: PriorityTaskManager.PriorityTooLowException) {
                    outcomePreempted = true
                } catch (e: InterruptedIOException) {
                    outcomePreempted = true
                } catch (e: Exception) {
                    if (isBufferingPreempted || !isPlayingNow) {
                        outcomePreempted = true
                    } else {
                        outcomeError = e
                    }
                } finally {
                    activeWriter = null
                    priorityTaskManager.remove(PRIORITY_PRELOAD)
                }

                if (outcomePreempted) {
                    segments = mutateSegment(target.index) {
                        it.copy(state = SegmentCacheState.QUEUED)
                    }
                    publishDiagnosticsSnapshot(segmentsOverride = segments)
                    if (isPlayingNow && !isBufferingPreempted) {
                        scheduleDeferredHorizonRetry(1_500L)
                    }
                    break
                }

                if (outcomeError == null) {
                    // DOWNLOADING -> VERIFYING -> READY
                    segments = mutateSegment(target.index) {
                        it.copy(state = SegmentCacheState.VERIFYING)
                    }
                    val ranges = target.effectiveRanges
                    val allVerified = ranges.all { r ->
                        simpleCache.getCachedBytes(cacheKey, r.startByte, r.lengthBytes) >= r.lengthBytes
                    }
                    if (allVerified) {
                        val totalSpanBytes = ranges.sumOf { it.lengthBytes }
                        segments = mutateSegment(target.index) {
                            it.copy(
                                state = SegmentCacheState.READY,
                                retryCount = 0,
                                nextRetryAtMs = 0L,
                                lastError = null
                            )
                        }
                        val afterEval = RollingSegmentPlanner.evaluateHorizon(segments, latestPositionMs)
                        StreamingDiagnostics.recordEvent(
                            DiagnosticCategory.PREFETCH,
                            "Seg #${target.index + 1} verified (${StreamingDiagnostics.formatBytesCompact(totalSpanBytes)})",
                            "contiguousAhead=${afterEval.contiguousAheadMs / 1000L}s"
                        )
                    } else {
                        val verifiedBytes = ranges.sumOf { r ->
                            simpleCache.getCachedBytes(cacheKey, r.startByte, r.lengthBytes)
                        }
                        val expectedBytes = ranges.sumOf { it.lengthBytes }
                        val nextRetry = target.retryCount + 1
                        val backoffMs = RollingSegmentPlanner.retryBackoffMs(nextRetry)
                        segments = mutateSegment(target.index) {
                            it.copy(
                                state = SegmentCacheState.FAILED_RETRYING,
                                retryCount = nextRetry,
                                nextRetryAtMs = System.currentTimeMillis() + backoffMs,
                                lastError = "Verified $verifiedBytes/$expectedBytes bytes"
                            )
                        }
                        publishDiagnosticsSnapshot(segmentsOverride = segments)
                        scheduleDeferredHorizonRetry(backoffMs)
                        break
                    }
                } else {
                    val nextRetry = target.retryCount + 1
                    val backoffMs = RollingSegmentPlanner.retryBackoffMs(nextRetry)
                    val errMsg = outcomeError.message ?: outcomeError::class.java.simpleName
                    segments = mutateSegment(target.index) {
                        it.copy(
                            state = SegmentCacheState.FAILED_RETRYING,
                            retryCount = nextRetry,
                            nextRetryAtMs = System.currentTimeMillis() + backoffMs,
                            lastError = errMsg
                        )
                    }
                    StreamingDiagnostics.recordEvent(
                        DiagnosticCategory.PREFETCH,
                        "Seg #${target.index + 1} retry #$nextRetry",
                        errMsg
                    )
                    publishDiagnosticsSnapshot(segmentsOverride = segments)
                    scheduleDeferredHorizonRetry(backoffMs)
                    break
                }

                publishDiagnosticsSnapshot(segmentsOverride = segments)
            }
        } finally {
            activeWriter = null
            _usedBytes.value = simpleCache.cacheSpace
            if (locksHeld) {
                try { if (wakeLock?.isHeld == true) wakeLock.release() } catch (_: Exception) {}
            }
        }
    }

    private fun ensureSeekIndex(
        trackUri: String,
        cacheKey: String,
        bookId: String,
        trackIndex: Int,
        contentEtag: String?,
        fileSizeBytes: Long,
        durationMs: Long,
        format: String,
        bitrateKbps: Long
    ): M4bTrackSeekIndex? {
        activeSeekIndex?.takeIf {
            it.bookId == bookId.removePrefix("kestrel-") &&
                it.trackIndex == trackIndex &&
                it.matchesVersion(contentEtag, fileSizeBytes)
        }?.let { return it }

        seekIndexStore.loadCached(bookId, trackIndex, contentEtag, fileSizeBytes)?.let { loaded ->
            val label = if (loaded.kind == SeekIndexKind.SERVER_MANIFEST) {
                val segMins = loaded.serverSegments.firstOrNull()?.let { ((it.endMs - it.startMs) / 60_000L).coerceAtLeast(1L) } ?: 30L
                "Server Index (${loaded.serverSegments.size} × ${segMins}m)"
            } else {
                "Exact SeekMap (${loaded.anchors.size} pts)"
            }
            StreamingDiagnostics.updateSeekIndexStatus(label)
            return loaded
        }

        val isMp4 = format.equals("m4b", ignoreCase = true) ||
            format.equals("m4a", ignoreCase = true) ||
            format.equals("mp4", ignoreCase = true) ||
            format.isBlank()

        if (isMp4 && !isBufferingPreempted) {
            if (!repository.hasActiveKestrelEndpoint()) {
                repository.triggerAsyncKestrelReprobe("seek_index")
            }
            val endpoint = repository.getEffectiveKestrelEndpoint(null)
            val token = repository.getCachedKestrelTokenSync()
            if (endpoint.isNotBlank()) {
                val manifest = KestrelPlugin.fetchStreamIndexSync(
                    client = streamingHttpClient,
                    endpoint = endpoint,
                    token = token,
                    bookId = bookId,
                    trackIndex = trackIndex
                )
                if (manifest != null) {
                    val serverIndex = M4bTrackSeekIndex.fromServerManifest(
                        manifest = manifest,
                        expectedBookId = bookId,
                        expectedTrackIndex = trackIndex,
                        expectedEtag = contentEtag,
                        expectedFileSize = fileSizeBytes
                    )
                    if (serverIndex != null) {
                        seekIndexStore.save(serverIndex)
                        val segMins = serverIndex.serverSegments.firstOrNull()
                            ?.let { ((it.endMs - it.startMs) / 60_000L).coerceAtLeast(1L) } ?: 30L
                        StreamingDiagnostics.updateSeekIndexStatus("Server Index (${serverIndex.serverSegments.size} × ${segMins}m)")
                        StreamingDiagnostics.recordEvent(
                            DiagnosticCategory.INDEX,
                            "Loaded Kestrel stream-index (${serverIndex.serverSegments.size} × ${segMins}m)",
                            "codec=${manifest.codec} size=${StreamingDiagnostics.formatBytesCompact(serverIndex.fileSizeBytes)}"
                        )
                        return serverIndex
                    }
                }
            }

            StreamingDiagnostics.updateSeekIndexStatus("Indexing moov…")
            val extracted = M4bSeekIndexStore.buildFromDataSource(
                dataSourceFactory = DataSource.Factory {
                    prefetchDataSourceFactory.createDataSourceForDownloading()
                },
                uri = Uri.parse(trackUri),
                cacheKey = cacheKey,
                bookId = bookId,
                trackIndex = trackIndex,
                contentEtag = contentEtag,
                fileSizeBytes = fileSizeBytes,
                durationHintMs = durationMs,
                priorityTaskManager = priorityTaskManager,
                taskPriority = PRIORITY_PRELOAD
            )
            if (extracted != null) {
                seekIndexStore.save(extracted)
                StreamingDiagnostics.updateSeekIndexStatus("Exact SeekMap (${extracted.anchors.size} pts)")
                StreamingDiagnostics.recordEvent(
                    DiagnosticCategory.INDEX,
                    "Indexed M4B SeekMap (${extracted.anchors.size} anchors)",
                    "duration=${extracted.durationMs / 1000L}s size=${StreamingDiagnostics.formatBytesCompact(extracted.fileSizeBytes)}"
                )
                return extracted
            }
        }

        val fallback = M4bTrackSeekIndex.createBitrateFallback(
            bookId = bookId,
            trackIndex = trackIndex,
            contentEtag = contentEtag,
            fileSizeBytes = fileSizeBytes,
            durationMs = durationMs,
            bitrateKbps = bitrateKbps
        )
        if (fallback != null) {
            StreamingDiagnostics.updateSeekIndexStatus("Bitrate fallback (~$bitrateKbps kbps)")
            StreamingDiagnostics.recordEvent(
                DiagnosticCategory.INDEX,
                "Using bitrate fallback index ($format)",
                "duration=${durationMs / 1000L}s"
            )
        } else {
            StreamingDiagnostics.updateSeekIndexStatus("Unavailable (missing duration)")
        }
        return fallback
    }

    private fun executePrewarmNextTrack(bookId: String, next: NextTrackTarget) {
        val nextKey = KestrelKeys.kestrelCacheKey(bookId, next.trackIndex, next.contentEtag)
        if (nextKey == prewarmedNextKey || isBufferingPreempted || !isPlayingNow) return
        if (!isOnUnmeteredNetwork()) return
        val trackUri = KestrelPlugin.buildLogicalStreamUri(bookId.removePrefix("kestrel-"), next.trackIndex)
        val trackSizeBytes = next.fileSizeBytes

        try {
            priorityTaskManager.add(PRIORITY_PRELOAD)
            val headLen = if (trackSizeBytes > 0L) minOf(PREFETCH_BURST_BYTES, trackSizeBytes) else PREFETCH_BURST_BYTES
            if (simpleCache.getCachedBytes(nextKey, 0L, headLen) < headLen) {
                val headSpec = DataSpec.Builder()
                    .setUri(trackUri)
                    .setKey(nextKey)
                    .setPosition(0L)
                    .setLength(headLen)
                    .build()
                val writer = CacheWriter(
                    prefetchDataSourceFactory.createDataSourceForDownloading(),
                    headSpec,
                    null,
                    null
                )
                activeWriter = writer
                writer.cache()
            }

            if (trackSizeBytes > PREFETCH_BURST_BYTES * 2L && !isBufferingPreempted && isPlayingNow) {
                val tailStart = (trackSizeBytes - PREFETCH_BURST_BYTES).coerceAtLeast(PREFETCH_BURST_BYTES)
                val tailLen = trackSizeBytes - tailStart
                if (simpleCache.getCachedBytes(nextKey, tailStart, tailLen) < tailLen) {
                    val tailSpec = DataSpec.Builder()
                        .setUri(trackUri)
                        .setKey(nextKey)
                        .setPosition(tailStart)
                        .setLength(tailLen)
                        .build()
                    val tailWriter = CacheWriter(
                        prefetchDataSourceFactory.createDataSourceForDownloading(),
                        tailSpec,
                        null,
                        null
                    )
                    activeWriter = tailWriter
                    tailWriter.cache()
                }
            }
            prewarmedNextKey = nextKey
            pendingNextTrack = null
            StreamingDiagnostics.recordEvent(
                DiagnosticCategory.PREFETCH,
                "Pre-warmed Track ${next.trackIndex + 1} header + moov"
            )
        } catch (_: Exception) {
            // Cancelled/preempted cleanly; on-demand playback handles misses.
        } finally {
            activeWriter = null
            priorityTaskManager.remove(PRIORITY_PRELOAD)
            _usedBytes.value = simpleCache.cacheSpace
        }
    }

    /**
     * Single funnel for segment-state transitions on [activeSegments]: applies
     * [transform] to segments matching [predicate] (by default the segment whose
     * `index` field equals [index], as the former `updateSegmentState` did),
     * stores the result, and refreshes [_usedBytes] from `simpleCache.cacheSpace`
     * (the mechanism this class already uses; state copies do not change segment
     * byte lengths, so a per-segment size delta would not track whole-cache usage).
     * Returns the stored list so callers holding a local mirror stay in sync.
     * Wholesale replacement (clear/rebuild) does not go through here.
     */
    private fun mutateSegment(
        index: Int? = null,
        predicate: (RollingSegment) -> Boolean = { seg -> index == null || seg.index == index },
        transform: (RollingSegment) -> RollingSegment
    ): List<RollingSegment> {
        activeSegments = activeSegments.map { seg ->
            if (predicate(seg)) transform(seg) else seg
        }
        _usedBytes.value = simpleCache.cacheSpace
        return activeSegments
    }

    private fun estimateCurrentContiguousAheadMs(): Long {
        val segments = activeSegments
        if (segments.isEmpty()) return 0L
        return RollingSegmentPlanner.evaluateHorizon(segments, latestPositionMs).contiguousAheadMs
    }

    private fun resolveUpstreamDataSpec(dataSpec: DataSpec): DataSpec {
        val rawUri = dataSpec.uri.toString()
        if (!KestrelPlugin.isKestrelLogicalUri(rawUri) && !rawUri.contains("/api/v1/")) {
            return dataSpec
        }
        if (forceRouteReprobeNextOpen || !repository.hasActiveKestrelEndpoint()) {
            forceRouteReprobeNextOpen = false
            // Never block ExoPlayer's loader thread: refresh routes asynchronously and use best known endpoint now.
            repository.triggerAsyncKestrelReprobe("stream_open")
        }
        val token = repository.getCachedKestrelTokenSync()
        val resolvedHttp = repository.resolveKestrelUrlSync(rawUri, null, token)
        StreamingDiagnostics.updateActiveEndpoint(resolvedHttp.substringBefore("/api/"))
        val parsedTarget = parseBookAndTrack(rawUri)
        val etag = parsedTarget?.let { (bookId, idx) ->
            repository.getCachedTrackMetaSync(bookId, idx)?.contentEtag?.trim()?.trim('"')
        }
        val headers = HashMap(dataSpec.httpRequestHeaders)
        if (!etag.isNullOrBlank()) {
            headers["If-Range"] = "\"$etag\""
        }
        val effectiveKey = dataSpec.key ?: deriveCacheKeyFromUri(dataSpec.uri)
        return dataSpec.buildUpon()
            .setUri(resolvedHttp)
            .setKey(effectiveKey)
            .setHttpRequestHeaders(headers)
            .build()
    }

    private fun deriveCacheKeyFromUri(uri: Uri): String {
        val parsed = parseBookAndTrack(uri.toString()) ?: return uri.toString()
        val curBook = activeBookId?.removePrefix("kestrel-")
        val curKey = activeCacheKey
        if (curKey != null && curBook == parsed.first && activeTrackIndex == parsed.second) {
            return curKey
        }
        val meta = repository.getCachedTrackMetaSync(parsed.first, parsed.second)
        return KestrelKeys.kestrelCacheKey(parsed.first, parsed.second, meta?.contentEtag)
    }

    private fun parseBookAndTrack(rawUri: String): Pair<String, Int>? {
        val m = BOOK_TRACK_URI_RE.find(rawUri) ?: return null
        val id = m.groupValues[1]
        val idx = m.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
        return id to idx
    }

    /**
     * Routes Kestrel streaming specs through [CacheDataSource], while sending
     * local `file://` / `content://` URIs straight to [DefaultDataSource] with zero duplication.
     */
    private class RoutingDataSource(
        private val cacheDataSource: DataSource,
        private val localDataSource: DataSource
    ) : DataSource {
        private var activeDelegate: DataSource? = null

        override fun addTransferListener(transferListener: TransferListener) {
            cacheDataSource.addTransferListener(transferListener)
            localDataSource.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            val raw = dataSpec.uri.toString()
            val isKestrelStream = dataSpec.uri.scheme == "kestrel" || raw.contains("/api/v1/")
            activeDelegate = if (isKestrelStream) cacheDataSource else localDataSource
            return activeDelegate!!.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            val delegate = activeDelegate ?: return C.RESULT_END_OF_INPUT
            return delegate.read(buffer, offset, length)
        }

        override fun getUri(): Uri? = activeDelegate?.uri

        override fun getResponseHeaders(): Map<String, List<String>> =
            activeDelegate?.responseHeaders ?: emptyMap()

        override fun close() {
            try {
                activeDelegate?.close()
            } finally {
                activeDelegate = null
            }
        }
    }

    companion object {
        private const val TAG = "ChapterCacheManager"
        const val PRIORITY_PLAYBACK = C.PRIORITY_PLAYBACK
        const val PRIORITY_PRELOAD = -3000
        const val PRIORITY_DOWNLOAD = -4000

        private const val FRAGMENT_SIZE_BYTES = 2L * 1024L * 1024L // 2 MB lock granularity
        private const val PREFETCH_BURST_BYTES = 2L * 1024L * 1024L
        private const val PREFETCH_LOCK_TIMEOUT_MS = 180_000L
        private val BOOK_TRACK_URI_RE = Regex("""books/([^/]+)/stream(?:.*?[?&]track=(\d+))?""")

        internal fun isHalfwayCompleted(positionMs: Long, durationMs: Long): Boolean =
            durationMs > 0L && positionMs * 2L >= durationMs

        internal fun buildIfRangeGuardInterceptor(
            onMismatch: ((url: String, staleIfRange: String?) -> Unit)? = null
        ): Interceptor = Interceptor { chain ->
            val req = chain.request()
            val resp = chain.proceed(req)
            val ifRange = req.header("If-Range")?.takeIf { it.isNotBlank() }
            val hasRange = !req.header("Range").isNullOrBlank()
            if (ifRange != null && hasRange && resp.code == 200) {
                val url = req.url.toString()
                resp.close()
                onMismatch?.invoke(url, ifRange)
                throw IfRangeMismatchException(url)
            }
            resp
        }

        internal fun computeRunwayBytes(bitrateKbps: Long, speed: Float): Long {
            val bytesPerSec = (bitrateKbps.coerceAtLeast(32L) * 1000.0) / 8.0
            val targetSeconds = 90.0 * speed.coerceIn(0.5f, 3.0f)
            return (bytesPerSec * targetSeconds).roundToLong()
                .coerceIn(512L * 1024L, 10L * 1024L * 1024L)
        }
    }
}
