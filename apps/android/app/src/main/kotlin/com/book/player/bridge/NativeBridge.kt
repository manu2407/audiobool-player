package com.book.player.bridge

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class JsonResponse<T>(
    val ok: Boolean,
    val data: T? = null,
    val error: String? = null
)

object NativeBridge {
    init {
        // Must match the Rust-built libaudiobool_jni.so in jniLibs. Do NOT rename
        // without also rebuilding/renaming the native library.
        System.loadLibrary("audiobool_jni")
    }

    private val json = Json { 
        ignoreUnknownKeys = true 
        coerceInputValues = true
    }

    interface LibraryWatchCallback {
        fun onEvent(eventJson: String)
    }

    external fun openLibraryStore(path: String): String
    external fun listBooks(): String
    external fun searchBooks(query: String?, sort: String, desc: Boolean, limit: Long, offset: Long): String
    external fun listChapters(bookId: String): String
    external fun resumePlayback(bookId: String, smartRewindMs: Long): String
    external fun preparePlayback(bookId: String, rewindKey: String, fallbackRewindMs: Long): String
    external fun savePlaybackState(bookId: String, positionMs: Long, durationMs: Long, updatedAt: Long): String
    external fun savePlaybackSpeed(bookId: String, speed: Double): String
    external fun playbackSpeed(bookId: String): String
    external fun addBookmark(bookId: String, positionMs: Long, note: String?): String
    external fun listBookmarks(bookId: String): String
    external fun deleteBookmark(id: Long): String
    external fun setFavorite(bookId: String, favorite: Boolean): String
    external fun setSetting(key: String, value: String): String
    external fun setting(key: String): String
    external fun libraryFolder(): String
    external fun setLibraryFolder(path: String, lastScanAt: Long): String
    external fun waveformForBook(bookId: String): String
    external fun generateWaveform(bookId: String): String
    
    external fun startWatchLibrary(folderPath: String, cacheDir: String, callback: LibraryWatchCallback): String
    external fun stopWatchLibrary(): String
}
