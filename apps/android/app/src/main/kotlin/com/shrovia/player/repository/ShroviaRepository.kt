package com.shrovia.player.repository

import android.util.Log
import com.shrovia.player.bridge.NativeBridge
import com.shrovia.player.bridge.JsonResponse
import com.shrovia.player.kestrel.KestrelKeys
import com.shrovia.player.kestrel.KestrelPlugin
import com.shrovia.player.model.*
import com.shrovia.player.playback.NetworkSpeedometer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.decodeFromString
import okhttp3.OkHttpClient
import java.io.File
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
    baseHttpClient: OkHttpClient = com.shrovia.player.ShroviaApp.getOrCreateHttpClient()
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
    private var activeKestrelEndpoint: String? = null

    fun getEffectiveKestrelEndpoint(fallback: String?): String {
        return activeKestrelEndpoint?.takeIf { it.isNotBlank() }
            ?: fallback?.takeIf { it.isNotBlank() }
            ?: KestrelPlugin.DEFAULT_ENDPOINT
    }

    /**
     * Races configured + LAN + Tailscale Kestrel endpoints in parallel with a tight
     * 1.8s probe timeout, picks the lowest-latency healthy route, and seeds [NetworkSpeedometer].
     */
    suspend fun resolveFastestKestrelEndpoint(forceReprobe: Boolean = false): String? = withContext(Dispatchers.IO) {
        if (!forceReprobe) {
            activeKestrelEndpoint?.takeIf { it.isNotBlank() }?.let { cached ->
                val cachedRtt = KestrelPlugin.probeHealthRttMs(httpClient, cached, 1_500L)
                if (cachedRtt != null) {
                    NetworkSpeedometer.recordRtt(cachedRtt)
                    return@withContext cached
                }
            }
        }
        val candidates = linkedSetOf<String>()
        getSetting(KestrelKeys.KESTREL_ENDPOINT_KEY)?.trim()?.takeIf { it.isNotBlank() }?.let(candidates::add)
        getSetting(KestrelKeys.KESTREL_TAILSCALE_SHORTCUT_KEY)?.trim()?.takeIf { it.isNotBlank() }?.let(candidates::add)
        candidates.add("http://192.168.1.58:8000")
        candidates.add("http://192.168.1.58:8484")
        candidates.add(KestrelPlugin.DEFAULT_ENDPOINT)

        val winner = coroutineScope {
            candidates.map { ep ->
                async {
                    val rtt = KestrelPlugin.probeHealthRttMs(httpClient, ep, 1_800L)
                    if (rtt != null) ep to rtt else null
                }
            }.awaitAll().filterNotNull().minByOrNull { it.second }
        }
        if (winner != null) {
            val previous = activeKestrelEndpoint
            activeKestrelEndpoint = winner.first
            if (previous != null && previous != winner.first) {
                NetworkSpeedometer.resetForEndpointChange()
            }
            NetworkSpeedometer.recordRtt(winner.second)
            winner.first
        } else {
            null
        }
    }

    init {
        val result = NativeBridge.openLibraryStore(dbPath)
        parseResponse<String>(result)
        
        scope.launch {
            refreshDownloadedBookIds()
            fetchBooks()
            startWatcher()
        }
    }

    private suspend fun refreshDownloadedBookIds(): Set<String> = withContext(Dispatchers.IO) {
        val ids = parseResponse<List<String>>(NativeBridge.listDownloadedBookIds())?.toSet() ?: emptySet()
        _downloadedBookIds.value = ids
        ids
    }

    override suspend fun fetchBooks() {
        withContext(Dispatchers.IO) {
            val kestrelEnabled = KestrelKeys.isEnabled(
                getSetting(KestrelKeys.pluginKey(KestrelKeys.PLUGIN_KESTREL))
            )
            val downloadedIds = refreshDownloadedBookIds()

            // 1. Instantly load local books from DB without waiting for network
            val localResult = NativeBridge.listBooks()
            val existingBooks = parseResponse<List<BookSummary>>(localResult) ?: emptyList()
            val filtered = if (kestrelEnabled) {
                existingBooks
            } else {
                existingBooks.filter { !it.book_id.startsWith("kestrel-") || it.book_id in downloadedIds }
            }
            healMissingCovers(filtered)
            _books.value = filtered
            _libraryRevision.update { it + 1 }
            hasPendingProgressSync = false
            Log.i("Shrovia", "fetchBooks: fast-loaded ${_books.value.size} books into repository state")

            // 2. Sync Kestrel books in background if enabled
            if (kestrelEnabled) {
                val rawStoredEndpoint = getSetting(KestrelKeys.KESTREL_ENDPOINT_KEY)
                val token = getSetting(KestrelKeys.KESTREL_API_KEY_KEY)
                    ?: KestrelPlugin.DEFAULT_API_KEY

                val probedEndpoint = resolveFastestKestrelEndpoint()
                var remoteBooks: List<BookSummary> = emptyList()
                var workingEndpoint: String? = null

                val tryList = linkedSetOf<String>()
                if (!probedEndpoint.isNullOrBlank()) tryList.add(probedEndpoint)
                rawStoredEndpoint?.trim()?.takeIf { it.isNotBlank() }?.let(tryList::add)
                tryList.add(KestrelPlugin.DEFAULT_ENDPOINT)

                for (candidate in tryList) {
                    try {
                        val fetched = KestrelPlugin.fetchBooks(httpClient, candidate, token)
                        if (fetched.isNotEmpty()) {
                            remoteBooks = fetched
                            workingEndpoint = candidate
                            break
                        }
                    } catch (e: Exception) {
                        Log.d("Shrovia", "Kestrel endpoint candidate $candidate unreachable: ${e.message}")
                    }
                }

                if (workingEndpoint != null) {
                    activeKestrelEndpoint = workingEndpoint
                    if (rawStoredEndpoint.isNullOrBlank()) {
                        Log.i("Shrovia", "Saving initial Kestrel endpoint: $workingEndpoint")
                        setSetting(KestrelKeys.KESTREL_ENDPOINT_KEY, workingEndpoint)
                    }

                    Log.i("Shrovia", "fetchBooks: fetched ${remoteBooks.size} remote books from Kestrel ($workingEndpoint)")
                    val remoteBookIds = remoteBooks.map { it.book_id }.toSet()

                    // Prune stale stream books through Rust STORE (never open the WAL DB from Android SQLite)
                    pruneStaleStreamBooks(existingBooks, remoteBookIds, downloadedIds)

                    // Upsert each book with latest server metadata
                    for (remoteBook in remoteBooks) {
                        upsertBook(remoteBook)
                    }

                    // Refresh state after upserting remote books
                    val refreshedResult = NativeBridge.listBooks()
                    val refreshed = parseResponse<List<BookSummary>>(refreshedResult) ?: emptyList()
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
                } else {
                    Log.w("Shrovia", "fetchBooks: unable to reach any Kestrel endpoint")
                }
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
            parseResponse<List<BookSummary>>(result).let { books ->
                val list = books ?: emptyList()
                val filtered = if (kestrelEnabled) list else list.filter { !it.book_id.startsWith("kestrel-") }
                if (query != null) healMissingCovers(filtered)
                filtered
            }
        }
    }

    private fun healMissingCovers(books: List<BookSummary>) {
        val durableDir = File(cacheDir)
        for (book in books) {
            if (book.file_path.startsWith("http://") || book.file_path.startsWith("https://")) continue
            val coverPath = book.cover_art_path ?: continue
            if (coverPath.startsWith("http://") || coverPath.startsWith("https://")) continue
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
        val cachedChapters = parseResponse<List<Chapter>>(cachedResult) ?: emptyList()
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
        val res = NativeBridge.getBookDownload(bookId)
        parseResponse<BookDownloadRecord>(res)
    }

    suspend fun listBookDownloads(): List<BookDownloadEntry> = withContext(Dispatchers.IO) {
        val res = NativeBridge.listBookDownloads()
        parseResponse<List<BookDownloadEntry>>(res) ?: emptyList()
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

    override suspend fun scanFolder(folderPath: String, cacheDir: String) {
        // Driven by watcher
    }

    override suspend fun getSelectedFolder(): LibraryFolder? = withContext(Dispatchers.IO) {
        val result = NativeBridge.libraryFolder()
        return@withContext parseResponse<LibraryFolder>(result)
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
                NativeBridge.startWatchLibrary(folder.path, cacheDir, object : NativeBridge.LibraryWatchCallback {
                    override fun onEvent(eventJson: String) {
                        try {
                            val event = json.decodeFromString<LibraryWatchEvent>(eventJson)
                            handleWatchEvent(event)
                        } catch (e: Exception) {
                            _scanStatus.value = _scanStatus.value.copy(errorMessage = e.message)
                        }
                    }
                })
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
        return@withContext parseResponse<PlaybackResume>(result)
    }

    /** One native round trip: rewind preference + resume position + saved speed. */
    suspend fun preparePlayback(bookId: String, rewindKey: String, fallbackRewindMs: Long): PrepareResume? =
        withContext(Dispatchers.IO) {
            val result = NativeBridge.preparePlayback(bookId, rewindKey, fallbackRewindMs)
            return@withContext parseResponse<PrepareResume>(result)
        }

    suspend fun waveformForBook(bookId: String): List<Float>? = withContext(Dispatchers.IO) {
        val result = NativeBridge.waveformForBook(bookId)
        return@withContext parseResponse<List<Float>>(result)
    }

    suspend fun generateWaveform(bookId: String): List<Float>? = withContext(Dispatchers.IO) {
        val result = NativeBridge.generateWaveform(bookId)
        return@withContext parseResponse<List<Float>>(result)
    }

    override suspend fun savePlaybackState(bookId: String, positionMs: Long, durationMs: Long) {
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            NativeBridge.savePlaybackState(bookId, positionMs, durationMs, now)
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
        return@withContext parseResponse<List<Bookmark>>(result) ?: emptyList()
    }

    override suspend fun addBookmark(bookId: String, positionMs: Long, note: String?): Long = withContext(Dispatchers.IO) {
        val result = NativeBridge.addBookmark(bookId, positionMs, note)
        return@withContext parseResponse<Long>(result) ?: -1L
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
        return@withContext parseResponse<Double>(result) ?: 1.0
    }

    override suspend fun getSetting(key: String): String? = withContext(Dispatchers.IO) {
        val result = NativeBridge.setting(key)
        return@withContext parseResponse<String>(result)
    }

    override suspend fun getAllSettings(): Map<String, String> = withContext(Dispatchers.IO) {
        val result = NativeBridge.allSettings()
        return@withContext parseResponse<Map<String, String>>(result) ?: emptyMap()
    }

    suspend fun fetchBookDetails(bookId: String): BookSummary? = withContext(Dispatchers.IO) {
        val result = NativeBridge.bookDetails(bookId)
        return@withContext parseResponse<BookSummary>(result)
    }

    override suspend fun setSetting(key: String, value: String) {
        withContext(Dispatchers.IO) {
            NativeBridge.setSetting(key, value)
        }
    }

    override fun dispose() {
        NativeBridge.stopWatchLibrary()
    }

    private inline fun <reified T> parseResponse(jsonStr: String): T? {
        return try {
            val response = json.decodeFromString<JsonResponse<T>>(jsonStr)
            if (response.ok) {
                response.data
            } else {
                null
            }
        } catch (e: Exception) {
            null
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
