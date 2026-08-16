package com.audiobool.player.repository

import com.audiobool.player.bridge.NativeBridge
import com.audiobool.player.bridge.JsonResponse
import com.audiobool.player.model.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.decodeFromString
import java.io.File

class AudioboolRepository(
    private val dbPath: String,
    private val cacheDir: String
) : LibraryRepository, PlaybackStore {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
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
        val result = NativeBridge.listBooks()
        parseResponse<List<BookSummary>>(result)?.let {
            _books.value = it
        }
    }

    override suspend fun fetchChapters(bookId: String): List<Chapter> {
        val result = NativeBridge.listChapters(bookId)
        return parseResponse<List<Chapter>>(result) ?: emptyList()
    }

    override suspend fun scanFolder(folderPath: String, cacheDir: String) {
        // In the native app, scanning is driven by the watcher or explicit startWatchLibrary
    }

    override suspend fun getSelectedFolder(): LibraryFolder? {
        val result = NativeBridge.libraryFolder()
        return parseResponse<LibraryFolder>(result)
    }

    override suspend fun setSelectedFolder(folder: LibraryFolder) {
        NativeBridge.setLibraryFolder(folder.path, folder.last_scan_at)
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
            // After any change, refresh the book list
            scope.launch {
                fetchBooks()
            }
        }
    }

    override suspend fun savePlaybackState(bookId: String, positionMs: Long, durationMs: Long) {
        val now = System.currentTimeMillis()
        NativeBridge.savePlaybackState(bookId, positionMs, durationMs, now)
    }

    override suspend fun fetchBookmarks(bookId: String): List<Bookmark> {
        val result = NativeBridge.listBookmarks(bookId)
        return parseResponse<List<Bookmark>>(result) ?: emptyList()
    }

    override suspend fun addBookmark(bookId: String, positionMs: Long, note: String?): Long {
        val result = NativeBridge.addBookmark(bookId, positionMs, note)
        return parseResponse<Long>(result) ?: -1L
    }

    override suspend fun deleteBookmark(id: Long) {
        NativeBridge.deleteBookmark(id)
    }

    override suspend fun savePlaybackSpeed(bookId: String, speed: Double) {
        NativeBridge.savePlaybackSpeed(bookId, speed)
    }

    override suspend fun getPlaybackSpeed(bookId: String): Double {
        val result = NativeBridge.playbackSpeed(bookId)
        return parseResponse<Double>(result) ?: 1.0
    }

    override suspend fun getSetting(key: String): String? {
        val result = NativeBridge.setting(key)
        return parseResponse<String>(result)
    }

    override suspend fun setSetting(key: String, value: String) {
        NativeBridge.setSetting(key, value)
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
                // Log error or throw
                null
            }
        } catch (e: Exception) {
            null
        }
    }
}
