package com.book.player.repository

import android.util.Log
import com.book.player.bridge.NativeBridge
import com.book.player.bridge.JsonResponse
import com.book.player.discovery.DiscoveryKeys
import com.book.player.discovery.DiscoveryVisibility
import com.book.player.discovery.plugins.KestrelPlugin
import com.book.player.model.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

class BookPlayerRepository(
    private val dbPath: String,
    private val cacheDir: String,
    baseHttpClient: OkHttpClient = com.book.player.BookPlayerApp.getOrCreateHttpClient()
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

    private val _downloadedBookIds = MutableStateFlow<Set<String>>(emptySet())
    val downloadedBookIds: StateFlow<Set<String>> = _downloadedBookIds.asStateFlow()

    private val _scanStatus = MutableStateFlow(ScanStatus())
    override val scanStatus: StateFlow<ScanStatus> = _scanStatus.asStateFlow()

    @Volatile
    private var activeKestrelEndpoint: String? = null

    fun getEffectiveKestrelEndpoint(fallback: String?): String {
        val raw = activeKestrelEndpoint?.takeIf { it.isNotBlank() }
            ?: fallback?.takeIf { it.isNotBlank() }
            ?: KestrelPlugin.DEFAULT_ENDPOINT
        return if (raw.contains("192.168.1.144")) {
            raw.replace("192.168.1.144", "192.168.1.170")
        } else {
            raw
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
            val kestrelEnabled = DiscoveryVisibility.isEnabled(
                getSetting(DiscoveryKeys.pluginKey(DiscoveryKeys.PLUGIN_KESTREL))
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
            Log.i("BookPlayer", "fetchBooks: fast-loaded ${_books.value.size} books into repository state")

            // 2. Sync Kestrel books in background if enabled
            if (kestrelEnabled) {
                val rawStoredEndpoint = getSetting(DiscoveryKeys.KESTREL_ENDPOINT_KEY)
                val tailscaleShortcut = getSetting(DiscoveryKeys.KESTREL_TAILSCALE_SHORTCUT_KEY)
                    ?.takeIf { it.isNotBlank() }
                    ?: KestrelPlugin.DEFAULT_ENDPOINT
                val storedEndpoint = (rawStoredEndpoint?.takeIf { it.isNotBlank() } ?: tailscaleShortcut)
                    .let { if (it.contains("192.168.1.144")) it.replace("192.168.1.144", "192.168.1.170") else it }
                val token = getSetting(DiscoveryKeys.KESTREL_API_KEY_KEY)
                    ?: KestrelPlugin.DEFAULT_API_KEY

                // Dynamic endpoints to try: user's saved endpoint first, then user's Tailscale shortcut, then host LAN IPs
                val endpointsToTry = linkedSetOf(
                    storedEndpoint,
                    tailscaleShortcut,
                    "http://192.168.1.58:8000",
                    "http://192.168.1.58:8484"
                )

                var remoteBooks: List<BookSummary> = emptyList()
                var workingEndpoint: String? = null

                for (candidate in endpointsToTry) {
                    try {
                        val fetched = KestrelPlugin.fetchBooks(httpClient, candidate, token)
                        if (fetched.isNotEmpty()) {
                            remoteBooks = fetched
                            workingEndpoint = candidate
                            break
                        }
                    } catch (e: Exception) {
                        Log.d("BookPlayer", "Kestrel endpoint candidate $candidate unreachable: ${e.message}")
                    }
                }

                if (workingEndpoint != null) {
                    activeKestrelEndpoint = workingEndpoint
                    if (rawStoredEndpoint.isNullOrBlank()) {
                        Log.i("BookPlayer", "Saving initial Kestrel endpoint: $workingEndpoint")
                        setSetting(DiscoveryKeys.KESTREL_ENDPOINT_KEY, workingEndpoint)
                    }

                    Log.i("BookPlayer", "fetchBooks: fetched ${remoteBooks.size} remote books from Kestrel ($workingEndpoint)")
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
                        Log.w("BookPlayer", "fetchBooks: DB did not return Kestrel books after upsert; using in-memory fallback")
                        val localOnly = refreshed.filter { !it.book_id.startsWith("kestrel-") }
                        localOnly + remoteBooks
                    } else {
                        refreshed
                    }
                    healMissingCovers(merged)
                    _books.value = merged
                } else {
                    Log.w("BookPlayer", "fetchBooks: unable to reach any Kestrel endpoint")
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
                Log.w("BookPlayer", "pruneStaleStreamBooks error for ${book.book_id}", e)
            }
        }
        Log.i("BookPlayer", "pruneStaleStreamBooks: removed ${staleBooks.size} stale stream books")
    }

    override suspend fun searchBooks(
        query: String?,
        sort: String,
        desc: Boolean,
        limit: Long,
        offset: Long
    ): List<BookSummary> {
        return withContext(Dispatchers.IO) {
            val kestrelEnabled = DiscoveryVisibility.isEnabled(
                getSetting(DiscoveryKeys.pluginKey(DiscoveryKeys.PLUGIN_KESTREL))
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
            val token = getSetting(DiscoveryKeys.KESTREL_API_KEY_KEY)
                ?: KestrelPlugin.DEFAULT_API_KEY
            val candidates = linkedSetOf(
                activeKestrelEndpoint,
                getSetting(DiscoveryKeys.KESTREL_ENDPOINT_KEY),
                getSetting(DiscoveryKeys.KESTREL_TAILSCALE_SHORTCUT_KEY),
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
        Log.i("BookPlayer", "upsertBook '${book.title}': $res")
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
            _books.value = _books.value.map { book ->
                if (book.book_id == bookId) book.copy(last_played_at = now) else book
            }
        }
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

    override suspend fun setSetting(key: String, value: String) {
        withContext(Dispatchers.IO) {
            NativeBridge.setSetting(key, value)
        }
    }

    suspend fun getDiscoverFeed(currentBookId: String? = null, savedIds: List<String> = emptyList()): com.book.player.discovery.catalog.DiscoverFeed? = withContext(Dispatchers.IO) {
        NativeBridge.fetchDiscoverFeed(currentBookId, savedIds)
    }

    suspend fun scoreCandidateRelease(
        canonicalTitle: String,
        canonicalAuthor: String,
        canonicalNarrator: String?,
        canonicalSeries: String?,
        canonicalVolume: Int,
        releaseId: String,
        sourceName: String,
        rawTitle: String,
        magnetUrl: String?,
        directUrl: String?,
        seeders: Int
    ): com.book.player.discovery.catalog.ResolvedRelease? = withContext(Dispatchers.IO) {
        NativeBridge.scoreRelease(
            canonicalTitle,
            canonicalAuthor,
            canonicalNarrator,
            canonicalSeries,
            canonicalVolume,
            releaseId,
            sourceName,
            rawTitle,
            magnetUrl,
            directUrl,
            seeders
        )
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
