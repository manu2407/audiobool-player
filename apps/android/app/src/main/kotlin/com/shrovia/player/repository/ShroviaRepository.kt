package com.shrovia.player.repository

import android.content.Context
import android.util.Log
import com.shrovia.player.bridge.JsonResponse
import com.shrovia.player.bridge.NativeBridge
import com.shrovia.player.kestrel.ActiveRouteSnapshot
import com.shrovia.player.kestrel.KestrelKeys
import com.shrovia.player.kestrel.KestrelPlugin
import com.shrovia.player.kestrel.KestrelRouteResolver
import com.shrovia.player.model.*
import com.shrovia.player.playback.NetworkSpeedometer
import com.shrovia.player.playback.PlaybackPrepCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

@Serializable
data class BookDownloadRecord(
    val local_dir: String,
    val tracks_json: String,
    val total_bytes: Long,
    val downloaded_at: Long
)

@Serializable
data class BookDownloadEntry(
    val book_id: String,
    val local_dir: String,
    val total_bytes: Long,
    val downloaded_at: Long
)

data class PlaybackProgress(
    val bookId: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long
)

class ShroviaRepository(
    private val dbPath: String,
    private val cacheDir: String,
    baseHttpClient: OkHttpClient = com.shrovia.player.ShroviaApp.getOrCreateHttpClient(),
    private val applicationContext: Context? = null
) : LibraryRepository, PlaybackStore {

    private val httpClient = baseHttpClient.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val json = Json { 
        ignoreUnknownKeys = true 
        coerceInputValues = true
        encodeDefaults = true
    }

    private val _books = MutableStateFlow<List<BookSummary>>(emptyList())
    override val books: StateFlow<List<BookSummary>> = _books.asStateFlow()

    private val _libraryRevision = MutableStateFlow(0L)
    val libraryRevision: StateFlow<Long> = _libraryRevision.asStateFlow()

    private val _playbackProgress = MutableStateFlow<Map<String, PlaybackProgress>>(emptyMap())
    val playbackProgress: StateFlow<Map<String, PlaybackProgress>> = _playbackProgress.asStateFlow()

    @Volatile
    private var hasPendingProgressSync: Boolean = false

    private val _downloadedBookIds = MutableStateFlow<Set<String>>(emptySet())
    val downloadedBookIds: StateFlow<Set<String>> = _downloadedBookIds.asStateFlow()

    private val _scanStatus = MutableStateFlow(ScanStatus())
    override val scanStatus: StateFlow<ScanStatus> = _scanStatus.asStateFlow()

    @Volatile
    var onRouteRecoveredListener: (() -> Unit)? = null

    @Volatile
    var onConnectivitySignalListener: (() -> Unit)? = null

    @Volatile
    private var lastEvictionAtMs: Long = 0L

    private val routeResolver: KestrelRouteResolver = KestrelRouteResolver(
        context = applicationContext,
        httpClient = baseHttpClient,
        readSetting = { key -> getSetting(key) },
        writeSetting = { key, value -> setSetting(key, value) },
        onRouteChanged = {
            activeKestrelEndpoint = routeResolver.currentEndpointOrFallback(activeKestrelEndpoint)
        },
        onDefaultNetworkChanged = {
            evictHttpConnectionsThrottled(force = true)
            NetworkSpeedometer.resetForEndpointChange()
        },
        onRouteRecovered = {
            activeKestrelEndpoint = routeResolver.currentEndpointOrFallback(activeKestrelEndpoint)
            onRouteRecoveredListener?.invoke()
        },
        onConnectivityEvent = {
            onConnectivitySignalListener?.invoke()
        }
    )

    private fun evictHttpConnectionsThrottled(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastEvictionAtMs < 2_500L) return
        lastEvictionAtMs = now
        com.shrovia.player.ShroviaApp.evictHttpConnections()
    }

    val activeRouteSnapshot: StateFlow<ActiveRouteSnapshot>
        get() = routeResolver.snapshot

    @Volatile
    private var activeKestrelEndpoint: String? = null

    private val trackMetaCache = java.util.concurrent.ConcurrentHashMap<String, KestrelPlugin.KestrelTrack>()
    @Volatile
    private var cachedApiToken: String? = null

    fun hasActiveKestrelEndpoint(): Boolean = routeResolver.hasActiveEndpoint()

    fun setScreenInteractive(interactive: Boolean) {
        routeResolver.isScreenInteractive = interactive
    }

    fun triggerAsyncKestrelReprobe(reason: String = "stream") {
        routeResolver.triggerAsyncReprobe(reason)
    }

    fun markKestrelUrlFailed(failedUrl: String?, invalidateRoute: Boolean = true) {
        if (!invalidateRoute) return
        evictHttpConnectionsThrottled()
        routeResolver.invalidateEndpoint(failedUrl)
        NetworkSpeedometer.resetForEndpointChange()
        routeResolver.triggerAsyncReprobe("upstream_io_failure")
    }

    fun getEffectiveKestrelEndpoint(fallback: String?): String {
        val resolved = routeResolver.currentEndpointOrFallback(
            activeKestrelEndpoint?.takeIf { it.isNotBlank() } ?: fallback
        )
        return resolved.takeIf { it.isNotBlank() } ?: KestrelPlugin.DEFAULT_ENDPOINT
    }

    fun isCurrentRouteDirectLan(): Boolean = routeResolver.isCurrentRouteDirectLan()

    suspend fun probeAllKestrelRoutes() = routeResolver.probeAllRoutes()

    suspend fun warmSpeedProbe(bytes: Long = 1_048_576L): Pair<Long, Long>? = withContext(Dispatchers.IO) {
        val ep = resolveFastestKestrelEndpoint() ?: getEffectiveKestrelEndpoint(null)
        val token = getSetting(KestrelKeys.KESTREL_API_KEY_KEY)?.takeIf { it.isNotBlank() }
        val url = "${KestrelPlugin.cleanEndpoint(ep)}/api/v1/probe?bytes=$bytes"
        val reqBuilder = Request.Builder().url(url).get()
        if (!token.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer $token")
        }
        try {
            val t0 = System.nanoTime()
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val received = resp.body?.bytes()?.size?.toLong() ?: 0L
                val elapsedMs = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
                if (received <= 0L) return@withContext null
                val bps = (received * 1000L) / elapsedMs
                NetworkSpeedometer.recordTransferSample(received, elapsedMs)
                elapsedMs to bps
            }
        } catch (_: Exception) {
            null
        }
    }

    fun invalidateTrackMetaCache(bookId: String, trackIndex: Int) {
        val realId = bookId.removePrefix("kestrel-")
        trackMetaCache.remove("$realId:$trackIndex")
    }

    suspend fun refreshKestrelTrackMetadata(bookId: String, trackIndex: Int): KestrelPlugin.KestrelTrack? =
        withContext(Dispatchers.IO) {
            val realId = bookId.removePrefix("kestrel-")
            val token = getSetting(KestrelKeys.KESTREL_API_KEY_KEY) ?: KestrelPlugin.DEFAULT_API_KEY
            val endpoint = resolveFastestKestrelEndpoint(forceReprobe = false)
                ?: getEffectiveKestrelEndpoint(null)
            when (val res = KestrelPlugin.fetchTracksResult(httpClient, endpoint, token, realId)) {
                is KestrelPlugin.KestrelTracksResult.Success -> {
                    cacheKestrelTracks("kestrel-$realId", res.tracks)
                    res.tracks.firstOrNull { it.index == trackIndex } ?: res.tracks.firstOrNull()
                }
                else -> {
                    val cond = KestrelPlugin.fetchBooksConditional(
                        client = httpClient,
                        endpoint = endpoint,
                        token = token,
                        knownLibraryVersion = null,
                        useLogicalUris = true
                    )
                    if (cond is KestrelPlugin.KestrelBooksResult.Success) {
                        val raw = cond.rawBooks.firstOrNull { it.id == realId } ?: return@withContext null
                        if (raw.trackCount <= 1) {
                            val single = KestrelPlugin.KestrelTrack(
                                index = 0,
                                path = raw.filePath,
                                format = raw.format,
                                sizeBytes = raw.fileSizeBytes,
                                durationSec = raw.durationSec,
                                contentEtag = raw.contentEtag
                            )
                            cacheKestrelTracks("kestrel-$realId", listOf(single))
                            return@withContext single
                        }
                    }
                    null
                }
            }
        }

    fun getCachedTrackMetaSync(bookId: String, trackIndex: Int): KestrelPlugin.KestrelTrack? {
        val realId = bookId.removePrefix("kestrel-")
        trackMetaCache["$realId:$trackIndex"]?.let { return it }
        // Cold-start fallback (e.g., lockscreen resume or 304 startup): hydrate from SQLite settings.
        return try {
            val raw = when (val r = parseResult<String>(
                NativeBridge.setting(KestrelKeys.kestrelTracksKey("kestrel-$realId"))
            )) {
                is JniResult.Success -> r.data ?: null
                is JniResult.TransportError -> { Log.w("ShroviaJNI", "getCachedTrackMetaSync: transport error", r.cause); null }
                is JniResult.RustError -> { Log.w("ShroviaJNI", "getCachedTrackMetaSync: rust error ${r.message}"); null }
            }?.takeIf { it.isNotBlank() } ?: return null
            val list = json.decodeFromString<List<KestrelPlugin.KestrelTrack>>(raw)
            list.forEach { t -> trackMetaCache["$realId:${t.index}"] = t }
            trackMetaCache["$realId:$trackIndex"]
        } catch (_: Exception) {
            null
        }
    }

    fun getCachedKestrelTokenSync(): String? {
        cachedApiToken?.let { return it }
        return try {
            val raw = when (val r = parseResult<String>(NativeBridge.setting(KestrelKeys.KESTREL_API_KEY_KEY))) {
                is JniResult.Success -> r.data ?: null
                is JniResult.TransportError -> { Log.w("ShroviaJNI", "getCachedKestrelTokenSync: transport error", r.cause); null }
                is JniResult.RustError -> { Log.w("ShroviaJNI", "getCachedKestrelTokenSync: rust error ${r.message}"); null }
            }
            if (raw != null) {
                cachedApiToken = raw
            }
            raw
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Local-first auto-download gate: automatically downloads active books across BOTH
     * home LAN and Tailscale (not just ultra-fast LAN) whenever enabled and disk headroom permits.
     */
    suspend fun isLanAutoCacheEligible(trackSizeBytes: Long): Boolean {
        val enabled = getSetting(KestrelKeys.AUTO_CACHE_LAN_ENABLED_KEY)?.toBooleanStrictOrNull() ?: true
        if (!enabled) return false
        if (trackSizeBytes > 2_500_000_000L) return false
        val freeBytes = applicationContext?.filesDir?.usableSpace ?: return false
        val expectedNeed = trackSizeBytes.coerceAtLeast(0L) + 1024L * 1024L * 1024L
        return freeBytes > expectedNeed
    }

    suspend fun resolveKestrelUrl(rawUri: String): String {
        val fallbackEp = getSetting(KestrelKeys.KESTREL_ENDPOINT_KEY)
        val token = getSetting(KestrelKeys.KESTREL_API_KEY_KEY)?.takeIf { it.isNotBlank() }
        val endpoint = routeResolver.currentEndpointOrFallback(fallbackEp)
        return KestrelPlugin.resolveToHttpUrl(rawUri, endpoint, token)
    }

    fun resolveKestrelUrlSync(rawUri: String, fallbackEndpoint: String?, token: String?): String {
        val endpoint = routeResolver.currentEndpointOrFallback(fallbackEndpoint)
        return KestrelPlugin.resolveToHttpUrl(rawUri, endpoint, token)
    }

    fun getCachedKestrelCoverFile(bookId: String): File {
        val cleanId = bookId.removePrefix("kestrel-")
        return File(cacheDir, "kestrel_cover_$cleanId.jpg")
    }

    /**
     * Returns the best Coil model for [book]: durable local cover file if cached,
     * resolved HTTP cover URL for streaming, or raw local path.
     */
    fun resolveCoverModel(book: BookSummary, token: String? = null): String? {
        if (book.book_id.startsWith("kestrel-")) {
            val cached = getCachedKestrelCoverFile(book.book_id)
            if (cached.exists() && cached.length() > 0L) {
                return cached.absolutePath
            }
        }
        val raw = book.cover_art_path?.takeIf { it.isNotBlank() } ?: return null
        if (KestrelPlugin.isKestrelLogicalUri(raw) || raw.contains("/api/v1/")) {
            val ep = routeResolver.currentEndpointOrFallback(activeKestrelEndpoint)
            return KestrelPlugin.resolveToHttpUrl(raw, ep, token)
        }
        return raw
    }

    fun savePlaybackStateBlocking(bookId: String, positionMs: Long, durationMs: Long) {
        try {
            val now = System.currentTimeMillis()
            NativeBridge.savePlaybackState(bookId, positionMs, durationMs, now)
            // Every persisted change must drop the prep snapshot, or the next
            // in-app load resumes from a stale position/speed.
            PlaybackPrepCache.invalidate(bookId)
        } catch (_: Exception) {
        }
    }

    suspend fun cacheKestrelTracks(bookId: String, tracks: List<KestrelPlugin.KestrelTrack>) {
        if (tracks.isEmpty()) return
        val realId = bookId.removePrefix("kestrel-")
        tracks.forEach { t ->
            trackMetaCache["$realId:${t.index}"] = t
        }
        try {
            val raw = json.encodeToString(tracks)
            setSetting(KestrelKeys.kestrelTracksKey(bookId), raw)
        } catch (_: Exception) {
        }
    }

    suspend fun getCachedKestrelTracks(bookId: String): List<KestrelPlugin.KestrelTrack>? {
        val raw = getSetting(KestrelKeys.kestrelTracksKey(bookId))?.takeIf { it.isNotBlank() } ?: return null
        return try {
            val list = withContext(Dispatchers.IO) {
                json.decodeFromString<List<KestrelPlugin.KestrelTrack>>(raw)
            }
            val realId = bookId.removePrefix("kestrel-")
            list.forEach { t -> trackMetaCache["$realId:${t.index}"] = t }
            list
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Races mDNS (`MX.local`), NSD `_kestrel._tcp`, saved LAN bookmark, and Tailscale MagicDNS
     * in parallel with `serverId` verification, updates [activeRouteSnapshot], and seeds [NetworkSpeedometer].
     */
    suspend fun resolveFastestKestrelEndpoint(forceReprobe: Boolean = false): String? = withContext(Dispatchers.IO) {
        val resolved = routeResolver.resolveFastestEndpoint(forceReprobe)
        if (!resolved.isNullOrBlank()) {
            activeKestrelEndpoint = resolved
        }
        resolved ?: activeKestrelEndpoint
    }

    init {
        val result = NativeBridge.openLibraryStore(dbPath)
        when (val r = parseResult<String>(result)) {
            is JniResult.Success -> r.data ?: null
            is JniResult.TransportError -> { Log.w("ShroviaJNI", "init: transport error", r.cause); null }
            is JniResult.RustError -> { Log.w("ShroviaJNI", "init: rust error ${r.message}"); null }
        }
        
        scope.launch {
            refreshDownloadedBookIds()
            fetchBooks()
            startWatcher()
        }
    }

    private suspend fun refreshDownloadedBookIds(): Set<String> = withContext(Dispatchers.IO) {
        val result = NativeBridge.listDownloadedBookIds()
        return@withContext when (val r = parseResult<List<String>>(result)) {
            is JniResult.Success -> r.data?.toSet() ?: emptySet()
            is JniResult.TransportError -> { Log.w("ShroviaJNI", "refreshDownloadedBookIds: transport error", r.cause); emptySet() }
            is JniResult.RustError -> { Log.w("ShroviaJNI", "refreshDownloadedBookIds: rust error ${r.message}"); emptySet() }
        }
    }

    override suspend fun fetchBooks() {
        withContext(Dispatchers.IO) {
            val kestrelEnabled = KestrelKeys.isEnabled(
                getSetting(KestrelKeys.pluginKey(KestrelKeys.PLUGIN_KESTREL))
            )
            val downloadedIds = refreshDownloadedBookIds()

            // 1. Instantly load local books from DB without waiting for network,
            // normalizing any legacy hardcoded-IP URLs to route-independent `kestrel://` URIs.
            val localResult = NativeBridge.listBooks()
            val rawExistingBooks = when (val r = parseResult<List<BookSummary>>(localResult)) {
                is JniResult.Success -> r.data ?: emptyList()
                is JniResult.TransportError -> { Log.w("ShroviaJNI", "fetchBooks: transport error", r.cause); emptyList() }
                is JniResult.RustError -> { Log.w("ShroviaJNI", "fetchBooks: rust error ${r.message}"); emptyList() }
            }
            val existingBooks = normalizeLegacyKestrelRows(rawExistingBooks, downloadedIds)
            val filtered = if (kestrelEnabled) {
                existingBooks
            } else {
                existingBooks.filter { !it.book_id.startsWith("kestrel-") || it.book_id in downloadedIds }
            }
            _books.value = filtered
            _libraryRevision.update { it + 1 }
            hasPendingProgressSync = false
            healMissingCovers(filtered)
            Log.i("Shrovia", "fetchBooks: fast-loaded ${_books.value.size} books into repository state")

            // 2. Sync Kestrel books in background if enabled (using If-None-Match -> 304 when unchanged)
            if (kestrelEnabled) {
                val rawStoredEndpoint = getSetting(KestrelKeys.KESTREL_ENDPOINT_KEY)
                val token = (getSetting(KestrelKeys.KESTREL_API_KEY_KEY)
                    ?: KestrelPlugin.DEFAULT_API_KEY).also { cachedApiToken = it }

                val probedEndpoint = resolveFastestKestrelEndpoint()
                var remoteBooks: List<BookSummary> = emptyList()
                var rawKestrelBooks: List<KestrelPlugin.KestrelBook> = emptyList()
                var workingEndpoint: String? = null
                var notModified304 = false
                var returnedVersion: Long? = null

                val hasCachedRemoteBooks = existingBooks.any { it.book_id.startsWith("kestrel-") }
                val storedLibVersion = if (hasCachedRemoteBooks) {
                    getSetting(KestrelKeys.KESTREL_LIBRARY_VERSION_KEY)?.trim()?.toLongOrNull()
                } else null

                val tryList = linkedSetOf<String>()
                if (!probedEndpoint.isNullOrBlank()) tryList.add(probedEndpoint)
                rawStoredEndpoint?.trim()?.takeIf { it.isNotBlank() }?.let { cleanRaw ->
                    if (!cleanRaw.contains("192.168.1.58") && !cleanRaw.contains("192.168.1.144")) {
                        tryList.add(cleanRaw)
                    }
                }
                tryList.add(KestrelPlugin.DEFAULT_ENDPOINT)

                for (candidate in tryList) {
                    when (
                        val cond = KestrelPlugin.fetchBooksConditional(
                            client = httpClient,
                            endpoint = candidate,
                            token = token,
                            knownLibraryVersion = storedLibVersion,
                            useLogicalUris = true
                        )
                    ) {
                        is KestrelPlugin.KestrelBooksResult.NotModified -> {
                            workingEndpoint = candidate
                            notModified304 = true
                            break
                        }
                        is KestrelPlugin.KestrelBooksResult.Success -> {
                            if (cond.books.isNotEmpty() || storedLibVersion != null) {
                                remoteBooks = cond.books
                                rawKestrelBooks = cond.rawBooks
                                workingEndpoint = candidate
                                returnedVersion = cond.libraryVersion
                                break
                            }
                        }
                        is KestrelPlugin.KestrelBooksResult.Error -> {
                            Log.d("Shrovia", "Kestrel endpoint candidate $candidate failed")
                        }
                    }
                }

                if (workingEndpoint != null) {
                    activeKestrelEndpoint = workingEndpoint
                    KestrelPlugin.lastResolvedEndpoint = workingEndpoint
                    if (rawStoredEndpoint.isNullOrBlank() ||
                        rawStoredEndpoint.contains("192.168.1.58") ||
                        rawStoredEndpoint.contains("192.168.1.144")
                    ) {
                        Log.i("Shrovia", "Updating stored Kestrel endpoint to: $workingEndpoint")
                        setSetting(KestrelKeys.KESTREL_ENDPOINT_KEY, workingEndpoint)
                    }
                    if (returnedVersion != null && returnedVersion != storedLibVersion) {
                        setSetting(KestrelKeys.KESTREL_LIBRARY_VERSION_KEY, returnedVersion.toString())
                    }

                    if (notModified304) {
                        Log.i("Shrovia", "fetchBooks: Kestrel returned 304 Not Modified ($workingEndpoint), skipped SQLite upsert")
                        val currentBooks = _books.value
                        scope.launch(Dispatchers.IO) {
                            ensureKestrelCoversCached(currentBooks, workingEndpoint, token)
                        }
                        return@withContext
                    }

                    Log.i("Shrovia", "fetchBooks: fetched ${remoteBooks.size} remote books from Kestrel ($workingEndpoint)")
                    val remoteBookIds = remoteBooks.map { it.book_id }.toSet()

                    pruneStaleStreamBooks(existingBooks, remoteBookIds, downloadedIds)

                    for (rawBook in rawKestrelBooks) {
                        if (rawBook.trackCount <= 1) {
                            val track = KestrelPlugin.KestrelTrack(
                                index = 0,
                                path = rawBook.filePath,
                                format = rawBook.format,
                                sizeBytes = rawBook.fileSizeBytes,
                                durationSec = rawBook.durationSec,
                                contentEtag = rawBook.contentEtag
                            )
                            cacheKestrelTracks("kestrel-${rawBook.id}", listOf(track))
                        }
                    }

                    for (remoteBook in remoteBooks) {
                        val localCover = getCachedKestrelCoverFile(remoteBook.book_id)
                        val adjusted = if (localCover.exists() && localCover.length() > 0L) {
                            remoteBook.copy(cover_art_path = localCover.absolutePath)
                        } else {
                            remoteBook
                        }
                        upsertBook(adjusted)
                    }

                    val refreshedResult = NativeBridge.listBooks()
                    val refreshed = when (val r = parseResult<List<BookSummary>>(refreshedResult)) {
                        is JniResult.Success -> r.data ?: emptyList()
                        is JniResult.TransportError -> { Log.w("ShroviaJNI", "fetchBooks: transport error", r.cause); emptyList() }
                        is JniResult.RustError -> { Log.w("ShroviaJNI", "fetchBooks: rust error ${r.message}"); emptyList() }
                    }
                    val merged = if (refreshed.none { it.book_id.startsWith("kestrel-") } && remoteBooks.isNotEmpty()) {
                        Log.w("Shrovia", "fetchBooks: DB did not return Kestrel books after upsert; using in-memory fallback")
                        val localOnly = refreshed.filter { !it.book_id.startsWith("kestrel-") }
                        localOnly + remoteBooks
                    } else {
                        refreshed
                    }
                    healMissingCovers(merged)
                    _books.value = merged
                    _libraryRevision.update { it + 1 }
                    hasPendingProgressSync = false

                    scope.launch(Dispatchers.IO) {
                        ensureKestrelCoversCached(merged, workingEndpoint, token)
                        warmMultiTrackMetadata(rawKestrelBooks, workingEndpoint, token)
                    }
                } else {
                    Log.w("Shrovia", "fetchBooks: unable to reach any Kestrel endpoint")
                }
            }
        }
    }

    suspend fun latestPlayedBook(): BookSummary? {
        if (books.value.isEmpty()) fetchBooks()
        val all = books.value
        return all.filter { (it.last_played_at ?: 0L) > 0L }.maxByOrNull { it.last_played_at ?: 0L }
            ?: all.maxByOrNull { it.added_at }
            ?: all.firstOrNull()
    }

    private suspend fun normalizeLegacyKestrelRows(
        books: List<BookSummary>,
        downloadedIds: Set<String>
    ): List<BookSummary> {
        return books.map { book ->
            if (!book.book_id.startsWith("kestrel-")) return@map book
            val realId = book.book_id.removePrefix("kestrel-")
            val localCover = getCachedKestrelCoverFile(book.book_id)
            val normalizedFilePath = if (book.book_id in downloadedIds && !KestrelPlugin.isStreamingUri(book.file_path)) {
                book.file_path
            } else {
                KestrelPlugin.normalizeStreamUri(book.file_path, realId)
            }
            val normalizedCover = when {
                localCover.exists() && localCover.length() > 0L -> localCover.absolutePath
                else -> KestrelPlugin.normalizeCoverUri(book.cover_art_path, realId)
            }
            if (normalizedFilePath != book.file_path || normalizedCover != book.cover_art_path) {
                val updated = book.copy(
                    file_path = normalizedFilePath,
                    cover_art_path = normalizedCover
                )
                try {
                    upsertBook(updated)
                } catch (_: Exception) {}
                updated
            } else {
                book
            }
        }
    }

    private suspend fun warmMultiTrackMetadata(
        rawBooks: List<KestrelPlugin.KestrelBook>,
        endpoint: String,
        token: String?
    ) {
        for (rawBook in rawBooks) {
            if (rawBook.trackCount <= 1) continue
            val bookId = "kestrel-${rawBook.id}"
            val existing = getCachedKestrelTracks(bookId)
            if (existing != null && existing.size == rawBook.trackCount && existing.all { it.sizeBytes > 0L && !it.contentEtag.isNullOrBlank() }) {
                continue
            }
            val fetched = KestrelPlugin.getTracks(httpClient, endpoint, token.orEmpty(), rawBook.id)
            if (fetched.isNotEmpty()) {
                cacheKestrelTracks(bookId, fetched)
            }
        }
    }

    private suspend fun ensureKestrelCoversCached(
        books: List<BookSummary>,
        endpoint: String,
        token: String?
    ) {
        var updatedAny = false
        for (book in books) {
            if (!book.book_id.startsWith("kestrel-")) continue
            val dest = getCachedKestrelCoverFile(book.book_id)
            if (dest.exists() && dest.length() > 0L) {
                if (book.cover_art_path != dest.absolutePath) {
                    try {
                        upsertBook(book.copy(cover_art_path = dest.absolutePath))
                        updatedAny = true
                    } catch (_: Exception) {}
                }
                continue
            }
            val realId = book.book_id.removePrefix("kestrel-")
            val coverUrl = KestrelPlugin.buildCoverUrl(endpoint, realId, token)
            val tmp = File(dest.parentFile, "${dest.name}.part")
            try {
                val req = Request.Builder().url(coverUrl).get().build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val bytes = resp.body?.bytes()
                        if (bytes != null && bytes.isNotEmpty()) {
                            FileOutputStream(tmp).use { it.write(bytes) }
                            if (tmp.renameTo(dest)) {
                                upsertBook(book.copy(cover_art_path = dest.absolutePath))
                                updatedAny = true
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                tmp.delete()
            }
        }
        if (updatedAny) {
            val refreshed = when (val r = parseResult<List<BookSummary>>(NativeBridge.listBooks())) {
                is JniResult.Success -> r.data ?: null
                is JniResult.TransportError -> { Log.w("ShroviaJNI", "ensureKestrelCoversCached: transport error", r.cause); null }
                is JniResult.RustError -> { Log.w("ShroviaJNI", "ensureKestrelCoversCached: rust error ${r.message}"); null }
            }
            if (!refreshed.isNullOrEmpty()) {
                _books.value = refreshed
            }
        }
    }

    private fun pruneStaleStreamBooks(
        existingBooks: List<BookSummary>,
        validStreamIds: Set<String>,
        downloadedIds: Set<String>
    ) {
        val staleBooks = existingBooks.filter {
            it.book_id.startsWith("kestrel-") &&
                it.book_id !in validStreamIds &&
                it.book_id !in downloadedIds
        }
        if (staleBooks.isEmpty()) return
        for (book in staleBooks) {
            try {
                NativeBridge.removeFile(book.file_path)
            } catch (e: Exception) {
                Log.w("Shrovia", "pruneStaleStreamBooks error for ${book.book_id}", e)
            }
        }
        Log.i("Shrovia", "pruneStaleStreamBooks: removed ${staleBooks.size} stale stream books")
    }

    override suspend fun searchBooks(
        query: String?,
        sort: String,
        desc: Boolean,
        limit: Long,
        offset: Long
    ): List<BookSummary> {
        return withContext(Dispatchers.IO) {
            val kestrelEnabled = KestrelKeys.isEnabled(
                getSetting(KestrelKeys.pluginKey(KestrelKeys.PLUGIN_KESTREL))
            )
            val result = NativeBridge.searchBooks(query, sort, desc, limit, offset)
            val parsedBooks = when (val r = parseResult<List<BookSummary>>(result)) {
                is JniResult.Success -> r.data ?: emptyList()
                is JniResult.TransportError -> { Log.w("ShroviaJNI", "searchBooks: transport error", r.cause); emptyList() }
                is JniResult.RustError -> { Log.w("ShroviaJNI", "searchBooks: rust error ${r.message}"); emptyList() }
            }
            parsedBooks.let { books ->
                val list = books
                val filtered = if (kestrelEnabled) list else list.filter { !it.book_id.startsWith("kestrel-") }
                if (query != null) {
                    // Return results first; cover healing must not delay them.
                    scope.launch(Dispatchers.IO) { healMissingCovers(filtered) }
                }
                filtered
            }
        }
    }

    private fun healMissingCovers(books: List<BookSummary>) {
        val durableDir = File(cacheDir)
        for (book in books) {
            if (KestrelPlugin.isStreamingUri(book.file_path)) continue
            val coverPath = book.cover_art_path ?: continue
            if (KestrelPlugin.isStreamingUri(coverPath)) continue
            val coverFile = File(coverPath)
            val backup = File(durableDir, coverFile.name)
            if (coverFile.exists()) {
                if (!backup.exists() && backup.parentFile != coverFile.parentFile) {
                    try { backup.writeBytes(coverFile.readBytes()) } catch (e: Exception) { }
                }
                continue
            }
            val bytes = when {
                backup.exists() -> try { backup.readBytes() } catch (e: Exception) { continue }
                else -> {
                    val audioFile = File(book.file_path)
                    if (!audioFile.exists()) continue
                    extractEmbeddedArt(audioFile) ?: continue
                }
            }
            try {
                coverFile.parentFile?.mkdirs()
                coverFile.writeBytes(bytes)
                if (!backup.exists()) {
                    backup.parentFile?.mkdirs()
                    backup.writeBytes(bytes)
                }
            } catch (e: Exception) {
                // Not fatal: the placeholder gradient covers the gap.
            }
        }
    }

    private fun extractEmbeddedArt(audioFile: File): ByteArray? {
        return try {
            val retriever = android.media.MediaMetadataRetriever()
            try {
                retriever.setDataSource(audioFile.absolutePath)
                retriever.embeddedPicture
            } finally {
                retriever.release()
            }
        } catch (e: Exception) {
            null
        }
    }

    override suspend fun fetchChapters(bookId: String): List<Chapter> = withContext(Dispatchers.IO) {
        val cachedResult = NativeBridge.listChapters(bookId)
        val cachedChapters = when (val r = parseResult<List<Chapter>>(cachedResult)) {
            is JniResult.Success -> r.data ?: emptyList()
            is JniResult.TransportError -> { Log.w("ShroviaJNI", "fetchChapters: transport error", r.cause); emptyList() }
            is JniResult.RustError -> { Log.w("ShroviaJNI", "fetchChapters: rust error ${r.message}"); emptyList() }
        }
        if (cachedChapters.isNotEmpty() || !bookId.startsWith("kestrel-")) {
            return@withContext cachedChapters
        }
        if (bookId.startsWith("kestrel-")) {
            val token = getSetting(KestrelKeys.KESTREL_API_KEY_KEY)
                ?: KestrelPlugin.DEFAULT_API_KEY
            val bestEndpoint = resolveFastestKestrelEndpoint()
            val candidates = linkedSetOf(
                bestEndpoint,
                activeKestrelEndpoint,
                getSetting(KestrelKeys.KESTREL_ENDPOINT_KEY),
                getSetting(KestrelKeys.KESTREL_TAILSCALE_SHORTCUT_KEY),
                KestrelPlugin.DEFAULT_ENDPOINT
            ).filterNotNull().map { it.trim() }.filter { it.isNotBlank() }

            for (ep in candidates) {
                val chapters = KestrelPlugin.getChapters(httpClient, ep, token, bookId)
                if (chapters.isNotEmpty()) {
                    activeKestrelEndpoint = ep
                    return@withContext chapters
                }
            }
        }

        val book = _books.value.firstOrNull { it.book_id == bookId }
        if (book != null) {
            val libexChapters = KestrelPlugin.fetchLibexChapters(httpClient, book)
            if (libexChapters.isNotEmpty()) {
                saveChapters(bookId, libexChapters)
                return@withContext libexChapters
            }
        }
        return@withContext emptyList()
    }

    suspend fun saveChapters(bookId: String, chapters: List<Chapter>) = withContext(Dispatchers.IO) {
        if (chapters.isEmpty()) return@withContext
        val chaptersJson = json.encodeToString(ListSerializer(Chapter.serializer()), chapters)
        NativeBridge.saveChapters(bookId, chaptersJson)
    }

    suspend fun saveBookDownload(
        bookId: String,
        localDir: String,
        tracksJson: String,
        totalBytes: Long
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        NativeBridge.saveBookDownload(bookId, localDir, tracksJson, totalBytes, now)
        refreshDownloadedBookIds()
    }

    suspend fun removeBookDownload(bookId: String) = withContext(Dispatchers.IO) {
        NativeBridge.removeBookDownload(bookId)
        refreshDownloadedBookIds()
    }

    suspend fun getBookDownload(bookId: String): BookDownloadRecord? = withContext(Dispatchers.IO) {
        val result = NativeBridge.getBookDownload(bookId)
        return@withContext when (val r = parseResult<BookDownloadRecord>(result)) {
            is JniResult.Success -> r.data ?: null
            is JniResult.TransportError -> { Log.w("ShroviaJNI", "getBookDownload: transport error", r.cause); null }
            is JniResult.RustError -> { Log.w("ShroviaJNI", "getBookDownload: rust error ${r.message}"); null }
        }
    }

    suspend fun listBookDownloads(): List<BookDownloadEntry> = withContext(Dispatchers.IO) {
        val result = NativeBridge.listBookDownloads()
        return@withContext when (val r = parseResult<List<BookDownloadEntry>>(result)) {
            is JniResult.Success -> r.data ?: emptyList()
            is JniResult.TransportError -> { Log.w("ShroviaJNI", "listBookDownloads: transport error", r.cause); emptyList() }
            is JniResult.RustError -> { Log.w("ShroviaJNI", "listBookDownloads: rust error ${r.message}"); emptyList() }
        }
    }

    suspend fun upsertBook(book: BookSummary) = withContext(Dispatchers.IO) {
        val jsonStr = json.encodeToString(BookSummary.serializer(), book)
        val res = NativeBridge.upsertBook(jsonStr)
        Log.i("Shrovia", "upsertBook '${book.title}': $res")
    }

    suspend fun removeBook(filePath: String) = withContext(Dispatchers.IO) {
        NativeBridge.removeFile(filePath)
        fetchBooks()
    }

    override suspend fun getSelectedFolder(): LibraryFolder? = withContext(Dispatchers.IO) {
        val result = NativeBridge.libraryFolder()
        return@withContext when (val r = parseResult<LibraryFolder>(result)) {
            is JniResult.Success -> r.data ?: null
            is JniResult.TransportError -> { Log.w("ShroviaJNI", "getSelectedFolder: transport error", r.cause); null }
            is JniResult.RustError -> { Log.w("ShroviaJNI", "getSelectedFolder: rust error ${r.message}"); null }
        }
    }

    override suspend fun setSelectedFolder(folder: LibraryFolder) {
        withContext(Dispatchers.IO) {
            NativeBridge.setLibraryFolder(folder.path, folder.last_scan_at)
            startWatcher() // Restart watcher for new folder
        }
    }

    private fun startWatcher() {
        scope.launch(Dispatchers.IO) {
            getSelectedFolder()?.let { folder ->
                val result = NativeBridge.startWatchLibrary(folder.path, cacheDir, object : NativeBridge.LibraryWatchCallback {
                    override fun onEvent(eventJson: String) {
                        try {
                            val event = json.decodeFromString<LibraryWatchEvent>(eventJson)
                            handleWatchEvent(event)
                        } catch (e: Exception) {
                            _scanStatus.value = _scanStatus.value.copy(errorMessage = e.message)
                        }
                    }
                })
                // parseResult already logs the Rust error string (ok=false)
                // or a parse failure; add the folder context here. A failed
                // watcher must never crash startup, so warn only.
                if (when (val r = parseResult<String>(result)) {
                    is JniResult.Success -> r.data == null
                    is JniResult.TransportError -> { Log.w("ShroviaJNI", "startWatcher: transport error", r.cause); true }
                    is JniResult.RustError -> { Log.w("ShroviaJNI", "startWatcher: rust error ${r.message}"); true }
                }) {
                    Log.w("Shrovia", "startWatchLibrary failed for folder ${folder.path}")
                }
            }
        }
    }

    private fun handleWatchEvent(event: LibraryWatchEvent) {
        if (event.error != null) {
            _scanStatus.value = _scanStatus.value.copy(isScanning = false, errorMessage = event.error)
        } else {
            scope.launch {
                fetchBooks()
            }
        }
    }

    suspend fun resumePlayback(bookId: String, smartRewindMs: Long): PlaybackResume? = withContext(Dispatchers.IO) {
        val result = NativeBridge.resumePlayback(bookId, smartRewindMs)
        return@withContext when (val r = parseResult<PlaybackResume>(result)) {
            is JniResult.Success -> r.data ?: null
            is JniResult.TransportError -> { Log.w("ShroviaJNI", "resumePlayback: transport error", r.cause); null }
            is JniResult.RustError -> { Log.w("ShroviaJNI", "resumePlayback: rust error ${r.message}"); null }
        }
    }

    /** One native round trip: rewind preference + resume position + saved speed. */
    suspend fun preparePlayback(bookId: String, rewindKey: String, fallbackRewindMs: Long): PrepareResume? =
        withContext(Dispatchers.IO) {
            val result = NativeBridge.preparePlayback(bookId, rewindKey, fallbackRewindMs)
            return@withContext when (val r = parseResult<PrepareResume>(result)) {
                is JniResult.Success -> r.data ?: null
                is JniResult.TransportError -> { Log.w("ShroviaJNI", "preparePlayback: transport error", r.cause); null }
                is JniResult.RustError -> { Log.w("ShroviaJNI", "preparePlayback: rust error ${r.message}"); null }
            }
        }

    suspend fun waveformForBook(bookId: String): List<Float>? = withContext(Dispatchers.IO) {
        val result = NativeBridge.waveformForBook(bookId)
        return@withContext when (val r = parseResult<List<Float>>(result)) {
            is JniResult.Success -> r.data ?: null
            is JniResult.TransportError -> { Log.w("ShroviaJNI", "waveformForBook: transport error", r.cause); null }
            is JniResult.RustError -> { Log.w("ShroviaJNI", "waveformForBook: rust error ${r.message}"); null }
        }
    }

    suspend fun generateWaveform(bookId: String): List<Float>? = withContext(Dispatchers.IO) {
        val result = NativeBridge.generateWaveform(bookId)
        return@withContext when (val r = parseResult<List<Float>>(result)) {
            is JniResult.Success -> r.data ?: null
            is JniResult.TransportError -> { Log.w("ShroviaJNI", "generateWaveform: transport error", r.cause); null }
            is JniResult.RustError -> { Log.w("ShroviaJNI", "generateWaveform: rust error ${r.message}"); null }
        }
    }

    override suspend fun savePlaybackState(bookId: String, positionMs: Long, durationMs: Long) {
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            NativeBridge.savePlaybackState(bookId, positionMs, durationMs, now)
            PlaybackPrepCache.invalidate(bookId)
            hasPendingProgressSync = true
            _playbackProgress.update { current ->
                current + (bookId to PlaybackProgress(bookId, positionMs, durationMs, now))
            }
        }
    }

    /**
     * Merges buffered playback progress into [books] on explicit boundary transitions
     * (tab switch / lifecycle resume) without bumping [libraryRevision] or running SQL.
     */
    fun syncProgressIntoBooksIfDirty() {
        if (!hasPendingProgressSync) return
        val progressById = _playbackProgress.value
        if (progressById.isEmpty()) {
            hasPendingProgressSync = false
            return
        }
        hasPendingProgressSync = false
        _books.update { list -> mergeProgressIntoBooks(list, progressById) }
    }

    override suspend fun fetchBookmarks(bookId: String): List<Bookmark> = withContext(Dispatchers.IO) {
        val result = NativeBridge.listBookmarks(bookId)
        return@withContext when (val r = parseResult<List<Bookmark>>(result)) {
            is JniResult.Success -> r.data ?: emptyList()
            is JniResult.TransportError -> { Log.w("ShroviaJNI", "fetchBookmarks: transport error", r.cause); emptyList() }
            is JniResult.RustError -> { Log.w("ShroviaJNI", "fetchBookmarks: rust error ${r.message}"); emptyList() }
        }
    }

    override suspend fun addBookmark(bookId: String, positionMs: Long, note: String?): Long = withContext(Dispatchers.IO) {
        val result = NativeBridge.addBookmark(bookId, positionMs, note)
        return@withContext when (val r = parseResult<Long>(result)) {
            is JniResult.Success -> r.data ?: -1L
            is JniResult.TransportError -> { Log.w("ShroviaJNI", "addBookmark: transport error", r.cause); -1L }
            is JniResult.RustError -> { Log.w("ShroviaJNI", "addBookmark: rust error ${r.message}"); -1L }
        }
    }

    override suspend fun deleteBookmark(id: Long) {
        withContext(Dispatchers.IO) {
            NativeBridge.deleteBookmark(id)
        }
    }

    suspend fun setFavorite(bookId: String, favorite: Boolean) {
        withContext(Dispatchers.IO) {
            NativeBridge.setFavorite(bookId, favorite)
        }
    }

    override suspend fun savePlaybackSpeed(bookId: String, speed: Double) {
        withContext(Dispatchers.IO) {
            NativeBridge.savePlaybackSpeed(bookId, speed)
        }
    }

    override suspend fun getPlaybackSpeed(bookId: String): Double = withContext(Dispatchers.IO) {
        val result = NativeBridge.playbackSpeed(bookId)
        return@withContext when (val r = parseResult<Double>(result)) {
            is JniResult.Success -> r.data ?: 1.0
            is JniResult.TransportError -> { Log.w("ShroviaJNI", "getPlaybackSpeed: transport error", r.cause); 1.0 }
            is JniResult.RustError -> { Log.w("ShroviaJNI", "getPlaybackSpeed: rust error ${r.message}"); 1.0 }
        }
    }

    override suspend fun getSetting(key: String): String? = withContext(Dispatchers.IO) {
        val result = NativeBridge.setting(key)
        return@withContext when (val r = parseResult<String>(result)) {
            is JniResult.Success -> r.data ?: null
            is JniResult.TransportError -> { Log.w("ShroviaJNI", "getSetting: transport error", r.cause); null }
            is JniResult.RustError -> { Log.w("ShroviaJNI", "getSetting: rust error ${r.message}"); null }
        }
    }

    override suspend fun getAllSettings(): Map<String, String> = withContext(Dispatchers.IO) {
        val result = NativeBridge.allSettings()
        return@withContext when (val r = parseResult<Map<String, String>>(result)) {
            is JniResult.Success -> r.data ?: emptyMap()
            is JniResult.TransportError -> { Log.w("ShroviaJNI", "getAllSettings: transport error", r.cause); emptyMap() }
            is JniResult.RustError -> { Log.w("ShroviaJNI", "getAllSettings: rust error ${r.message}"); emptyMap() }
        }
    }

    suspend fun fetchBookDetails(bookId: String): BookSummary? = withContext(Dispatchers.IO) {
        val result = NativeBridge.bookDetails(bookId)
        return@withContext when (val r = parseResult<BookSummary>(result)) {
            is JniResult.Success -> r.data ?: null
            is JniResult.TransportError -> { Log.w("ShroviaJNI", "fetchBookDetails: transport error", r.cause); null }
            is JniResult.RustError -> { Log.w("ShroviaJNI", "fetchBookDetails: rust error ${r.message}"); null }
        }
    }

    override suspend fun setSetting(key: String, value: String) {
        withContext(Dispatchers.IO) {
            NativeBridge.setSetting(key, value)
            // Rotating the API key must not leave stream/seek paths sending
            // the old token from cache until the next fetchBooks/restart.
            if (key == KestrelKeys.KESTREL_API_KEY_KEY) {
                cachedApiToken = null
            }
        }
    }

    override fun dispose() {
        scope.cancel()
        routeResolver.dispose()
        NativeBridge.stopWatchLibrary()
    }

    sealed interface JniResult<out T> {
        data class Success<T>(val data: T?) : JniResult<T>
        data class TransportError(val cause: Throwable) : JniResult<Nothing>
        data class RustError(val message: String?) : JniResult<Nothing>
    }

    private inline fun <reified T> parseResult(jsonStr: String): JniResult<T> {
        val response = try {
            json.decodeFromString<JsonResponse<T>>(jsonStr)
        } catch (e: SerializationException) {
            Log.w("ShroviaJNI", "parseResult parse failed: ${e::class.simpleName}: ${e.message}")
            return JniResult.TransportError(e)
        } catch (e: Exception) {
            Log.w("ShroviaJNI", "parseResult parse failed (unexpected ${e::class.simpleName}): ${e.message}")
            return JniResult.TransportError(e)
        }
        return if (response.ok) {
            JniResult.Success(response.data)
        } else {
            Log.w("Shrovia", "parseResult ok=false from Rust: ${response.error}")
            JniResult.RustError(response.error)
        }
    }
}

/** Pure helper: overlays buffered playback positions/timestamps onto a book list without touching catalog order. */
internal fun mergeProgressIntoBooks(
    books: List<BookSummary>,
    progressById: Map<String, PlaybackProgress>
): List<BookSummary> {
    if (progressById.isEmpty()) return books
    return books.map { book ->
        val p = progressById[book.book_id] ?: return@map book
        book.copy(
            last_played_at = maxOf(book.last_played_at ?: 0L, p.updatedAt),
            resume_position_ms = p.positionMs
        )
    }
}
