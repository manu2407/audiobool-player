package com.book.player.repository

import com.book.player.bridge.NativeBridge
import com.book.player.bridge.JsonResponse
import com.book.player.model.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.decodeFromString
import java.io.File

class BookPlayerRepository(
    private val dbPath: String,
    private val cacheDir: String
) : LibraryRepository, PlaybackStore {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val json = Json { 
        ignoreUnknownKeys = true 
        coerceInputValues = true
    }

    private val _books = MutableStateFlow<List<BookSummary>>(emptyList())
    override val books: StateFlow<List<BookSummary>> = _books.asStateFlow()

    private val _scanStatus = MutableStateFlow(ScanStatus())
    override val scanStatus: StateFlow<ScanStatus> = _scanStatus.asStateFlow()

    init {
        val result = NativeBridge.openLibraryStore(dbPath)
        parseResponse<String>(result)
        
        scope.launch {
            fetchBooks()
            startWatcher()
        }
    }

    override suspend fun fetchBooks() {
        withContext(Dispatchers.IO) {
            val result = NativeBridge.listBooks()
            parseResponse<List<BookSummary>>(result)?.let { books ->
                healMissingCovers(books)
                _books.value = books
            }
        }
    }

    override suspend fun searchBooks(
        query: String?,
        sort: String,
        desc: Boolean,
        limit: Long,
        offset: Long
    ): List<BookSummary> {
        return withContext(Dispatchers.IO) {
            val result = NativeBridge.searchBooks(query, sort, desc, limit, offset)
            parseResponse<List<BookSummary>>(result).let { books ->
                if (books != null && query != null) healMissingCovers(books)
                books ?: emptyList()
            }
        }
    }

    private fun healMissingCovers(books: List<BookSummary>) {
        val durableDir = File(cacheDir)
        for (book in books) {
            val coverPath = book.cover_art_path ?: continue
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
        val result = NativeBridge.listChapters(bookId)
        return@withContext parseResponse<List<Chapter>>(result) ?: emptyList()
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
        scope.launch {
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
