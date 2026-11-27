package com.book.player.bridge

import com.book.player.discovery.catalog.CatalogBook
import com.book.player.discovery.catalog.DiscoverFeed
import com.book.player.discovery.catalog.ResolvedRelease
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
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

    external fun upsertBook(bookJson: String): String
    external fun removeFile(filePath: String): String
    external fun saveChapters(bookId: String, chaptersJson: String): String
    external fun saveBookDownload(
        bookId: String,
        localDir: String,
        tracksJson: String,
        totalBytes: Long,
        downloadedAt: Long
    ): String
    external fun removeBookDownload(bookId: String): String
    external fun getBookDownload(bookId: String): String
    external fun listDownloadedBookIds(): String
    external fun listBookDownloads(): String

    external fun getDiscoverFeed(currentBookId: String?, savedIdsJson: String): String
    external fun updateDiscoverCatalog(catalogJson: String, currentBookId: String?, savedIdsJson: String): String
    external fun getDiscoveryCache(categoryKey: String): String
    external fun setDiscoveryCache(categoryKey: String, jsonData: String): String
    external fun scoreCandidateRelease(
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
    ): String

    fun fetchDiscoverFeed(currentBookId: String?, savedIds: List<String> = emptyList()): DiscoverFeed? {
        val savedJson = json.encodeToString(savedIds)
        val raw = getDiscoverFeed(currentBookId, savedJson)
        val resp = json.decodeFromString<JsonResponse<DiscoverFeed>>(raw)
        return resp.data
    }

    fun updateCatalogFeed(catalog: List<CatalogBook>, currentBookId: String?, savedIds: List<String> = emptyList()): DiscoverFeed? {
        val catJson = json.encodeToString(catalog)
        val savedJson = json.encodeToString(savedIds)
        val raw = updateDiscoverCatalog(catJson, currentBookId, savedJson)
        val resp = json.decodeFromString<JsonResponse<DiscoverFeed>>(raw)
        return resp.data
    }

    /** Reads one SQLite-backed live-catalog cache payload, or null when absent. */
    fun cachedJson(categoryKey: String): String? {
        val raw = try {
            getDiscoveryCache(categoryKey)
        } catch (_: Throwable) {
            return null
        }
        if (raw.isBlank()) return null
        return try {
            json.decodeFromString<JsonResponse<String>>(raw).data
        } catch (_: Exception) {
            null
        }
    }

    /** Stores one live-catalog payload in SQLite for instant/offline reuse. */
    fun cacheJson(categoryKey: String, jsonData: String) {
        try {
            setDiscoveryCache(categoryKey, jsonData)
        } catch (_: Throwable) {
            // Cache writes must never break discovery.
        }
    }

    fun scoreRelease(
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
    ): ResolvedRelease? {
        val raw = scoreCandidateRelease(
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
        val resp = json.decodeFromString<JsonResponse<ResolvedRelease>>(raw)
        return resp.data
    }
}
