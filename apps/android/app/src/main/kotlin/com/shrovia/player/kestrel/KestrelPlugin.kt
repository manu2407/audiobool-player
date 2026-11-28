package com.shrovia.player.kestrel

import com.shrovia.player.model.BookSummary
import com.shrovia.player.model.Chapter
import com.shrovia.player.ui.settings.PluginTestResult
import com.shrovia.player.ui.settings.TestStatus
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Kestrel Audio Server Client Plugin.
 *
 * Connects BookPlayer to a self-hosted Kestrel audio server (Axum + Tokio + SQLite WAL).
 * Operates on the Pure Stateless Server + Client-Owned Playback doctrine:
 * - O(1) byte-range HTTP 206 Partial Content audio streaming
 * - Dual-access auth: Bearer Header for REST API, ?token= in audio/cover streams
 * - Multi-track playhead math & seamless track transitions
 */
object KestrelPlugin {

    const val SOURCE_ID = KestrelKeys.PLUGIN_KESTREL
    const val DEFAULT_ENDPOINT = "http://100.126.177.17:8484"
    const val EMULATOR_ENDPOINT = "http://10.0.2.2:8484"
    const val LOOPBACK_ENDPOINT = "http://127.0.0.1:8484"
    const val DEFAULT_API_KEY = ""

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    @Serializable
    data class KestrelAppVersion(
        val versionCode: Int = 0,
        val versionName: String = "",
        val apkUrl: String = "/BookPlayer.apk",
        val publishedAt: String = "",
        val changelog: List<String> = emptyList()
    )

    data class KestrelUpdateResult(
        val hasUpdate: Boolean = false,
        val info: KestrelAppVersion? = null,
        val error: String? = null
    )

    fun checkForUpdate(
        client: OkHttpClient,
        endpoint: String,
        currentVersionCode: Int
    ): KestrelUpdateResult {
        val base = endpoint.trim().trimEnd('/')
        if (base.isBlank()) return KestrelUpdateResult(error = "No server URL configured")
        return try {
            val req = Request.Builder().url("$base/app-version.json").build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return KestrelUpdateResult(error = "HTTP ${resp.code}")
                }
                val body = resp.body?.string().orEmpty()
                val info = json.decodeFromString<KestrelAppVersion>(body)
                KestrelUpdateResult(
                    hasUpdate = info.versionCode > currentVersionCode,
                    info = info
                )
            }
        } catch (e: Exception) {
            KestrelUpdateResult(error = e.message ?: "Connection failed")
        }
    }

    @Serializable
    data class KestrelHealth(
        val status: String = "ok",
        val engine: String = "kestrel-rust-axum",
        val bookCount: Int = 0,
        val rssMb: Double? = null,
        val mode: String? = null,
        val authEnabled: Boolean = false
    )

    @Serializable
    data class KestrelBook(
        val id: String,
        val title: String,
        val author: String = "",
        val narrator: String = "",
        val series: String? = null,
        val seriesPosition: Double? = null,
        val releaseYear: Int? = null,
        val asin: String? = null,
        val format: String = "m4b",
        val durationSec: Long = 0,
        val bitrateKbps: Long? = null,
        val sampleRateHz: Long? = null,
        val fileSizeBytes: Long = 0,
        val filePath: String = "",
        val coverUrl: String? = null,
        val description: String? = null,
        val addedAt: String = "",
        val trackCount: Int = 1
    )

    @Serializable
    data class KestrelBooksResponse(
        val books: List<KestrelBook> = emptyList()
    )

    @Serializable
    data class KestrelTrack(
        val index: Int = 0,
        val path: String = "",
        val format: String = "",
        val sizeBytes: Long = 0,
        val durationSec: Long = 0
    )

    @Serializable
    data class KestrelTracksResponse(
        val bookId: String = "",
        val tracks: List<KestrelTrack> = emptyList()
    )

    @Serializable
    data class KestrelChapter(
        val index: Int = 0,
        val title: String = "",
        val startSec: Long = 0,
        val endSec: Long = 0
    )

    @Serializable
    data class KestrelChaptersResponse(
        val bookId: String = "",
        val chapters: List<KestrelChapter> = emptyList()
    )

    fun cleanEndpoint(endpoint: String): String =
        endpoint.trim().trimEnd('/')

    fun buildStreamUrl(endpoint: String, bookId: String, track: Int = 0, token: String? = null): String {
        val base = "${cleanEndpoint(endpoint)}/api/v1/books/$bookId/stream?track=$track"
        return if (!token.isNullOrBlank()) "$base&token=$token" else base
    }

    fun buildCoverUrl(endpoint: String, bookId: String, token: String? = null): String {
        val base = "${cleanEndpoint(endpoint)}/api/v1/books/$bookId/cover"
        return if (!token.isNullOrBlank()) "$base?token=$token" else base
    }

    /**
     * Tests connectivity to Kestrel (/api/v1/health and /api/v1/books).
     */
    fun testConnection(client: OkHttpClient, endpoint: String, token: String = ""): PluginTestResult {
        val base = cleanEndpoint(endpoint)
        if (base.isBlank()) {
            return PluginTestResult(TestStatus.ERROR, "Endpoint cannot be empty")
        }

        // 1. Health check (unauthenticated)
        val healthUrl = "$base/api/v1/health"
        val healthReq = Request.Builder()
            .url(healthUrl)
            .get()
            .build()

        val health = try {
            client.newCall(healthReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return PluginTestResult(TestStatus.ERROR, "Health check failed (HTTP ${resp.code})")
                }
                val body = resp.body?.string().orEmpty()
                json.decodeFromString<KestrelHealth>(body)
            }
        } catch (e: Exception) {
            return PluginTestResult(TestStatus.ERROR, "Connection error: ${e.message ?: "Unreachable"}")
        }

        // 2. Auth test against /api/v1/books
        val booksUrl = "$base/api/v1/books"
        val booksReqBuilder = Request.Builder().url(booksUrl).get()
        if (token.isNotBlank()) {
            booksReqBuilder.header("Authorization", "Bearer $token")
        }

        return try {
            client.newCall(booksReqBuilder.build()).execute().use { resp ->
                when (resp.code) {
                    200 -> {
                        val body = resp.body?.string().orEmpty()
                        val count = try {
                            json.decodeFromString<KestrelBooksResponse>(body).books.size
                        } catch (_: Exception) {
                            health.bookCount
                        }
                        PluginTestResult(
                            TestStatus.SUCCESS,
                            "Online · ${health.engine} · $count books indexed"
                        )
                    }
                    401 -> PluginTestResult(
                        TestStatus.WARNING,
                        "Auth required (401) · Set Bearer Token in settings"
                    )
                    else -> PluginTestResult(
                        TestStatus.ERROR,
                        "API returned HTTP ${resp.code}"
                    )
                }
            }
        } catch (e: Exception) {
            PluginTestResult(TestStatus.ERROR, "Error reading books: ${e.message}")
        }
    }

    /**
     * Fetches all indexed audiobooks from Kestrel and maps them to domain BookSummary items.
     */
    fun fetchBooks(client: OkHttpClient, endpoint: String, token: String = ""): List<BookSummary> {
        val base = cleanEndpoint(endpoint)
        val url = "$base/api/v1/books"
        val reqBuilder = Request.Builder().url(url).get()
        if (token.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $token")
        }

        return try {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string().orEmpty()
                val parsed = json.decodeFromString<KestrelBooksResponse>(body)
                parsed.books.map { mapToBookSummary(it, base, token) }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Typed result for track-list fetches so network/auth failures are never
     * silently confused with a single-track audiobook.
     */
    sealed class KestrelTracksResult {
        data class Success(val tracks: List<KestrelTrack>) : KestrelTracksResult()
        data class HttpError(val code: Int, val message: String) : KestrelTracksResult()
        data class NetworkError(val message: String) : KestrelTracksResult()
    }

    /**
     * Probes `/api/v1/health` with a tight timeout and returns round-trip latency
     * in milliseconds, or `null` if unreachable / non-2xx.
     */
    fun probeHealthRttMs(
        client: OkHttpClient,
        endpoint: String,
        timeoutMs: Long = 1_800L
    ): Long? {
        val base = cleanEndpoint(endpoint)
        if (base.isBlank()) return null
        return try {
            val probeClient = client.newBuilder()
                .connectTimeout(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
                .readTimeout(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
                .build()
            val t0 = System.nanoTime()
            val req = Request.Builder().url("$base/api/v1/health").get().build()
            probeClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()
                ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Fetches track list for a multi-file audiobook, preserving failure details.
     */
    fun fetchTracksResult(
        client: OkHttpClient,
        endpoint: String,
        token: String = "",
        bookId: String
    ): KestrelTracksResult {
        val base = cleanEndpoint(endpoint)
        if (base.isBlank()) return KestrelTracksResult.NetworkError("No Kestrel server configured")
        val realId = bookId.removePrefix("kestrel-")
        val url = "$base/api/v1/books/$realId/tracks"
        val reqBuilder = Request.Builder().url(url).get()
        if (token.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $token")
        }

        return try {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val msg = when (resp.code) {
                        401, 403 -> "Kestrel rejected access (HTTP ${resp.code}). Check API Token in Settings."
                        404 -> "Book tracks not found on Kestrel server (HTTP 404)."
                        else -> "Kestrel track lookup failed (HTTP ${resp.code})."
                    }
                    return KestrelTracksResult.HttpError(resp.code, msg)
                }
                val body = resp.body?.string().orEmpty()
                val tracks = json.decodeFromString<KestrelTracksResponse>(body).tracks
                KestrelTracksResult.Success(tracks)
            }
        } catch (e: Exception) {
            KestrelTracksResult.NetworkError(e.message ?: "Unable to reach Kestrel server")
        }
    }

    /**
     * Fetches track list for a multi-file audiobook.
     */
    fun getTracks(client: OkHttpClient, endpoint: String, token: String = "", bookId: String): List<KestrelTrack> {
        return when (val res = fetchTracksResult(client, endpoint, token, bookId)) {
            is KestrelTracksResult.Success -> res.tracks
            else -> emptyList()
        }
    }

    /**
     * Fetches chapter markers for an audiobook.
     */
    fun getChapters(client: OkHttpClient, endpoint: String, token: String = "", bookId: String): List<Chapter> {
        val base = cleanEndpoint(endpoint)
        val realId = bookId.removePrefix("kestrel-")
        val url = "$base/api/v1/books/$realId/chapters"
        val reqBuilder = Request.Builder().url(url).get()
        if (token.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $token")
        }

        return try {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string().orEmpty()
                val response = json.decodeFromString<KestrelChaptersResponse>(body)
                response.chapters.map { ch ->
                    Chapter(
                        chapter_id = "kestrel-chap-$realId-${ch.index}",
                        book_id = bookId,
                        title = ch.title.ifBlank { "Chapter ${ch.index + 1}" },
                        start_ms = ch.startSec * 1000L,
                        end_ms = ch.endSec * 1000L,
                        chapter_index = ch.index
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Serializable
    private data class LibexSearchBook(
        val asin: String = "",
        val title: String = "",
        val language: String = ""
    )

    @Serializable
    private data class LibexChapterItem(
        val title: String = "",
        val startOffsetMs: Long = 0L,
        val lengthMs: Long = 0L
    )

    @Serializable
    private data class LibexChaptersResponse(
        val chapters: List<LibexChapterItem> = emptyList()
    )

    /**
     * Fallback chapter lookup via LibexDB (https://libexdb.com) when an audiobook
     * file (such as a single-file MP3) has no embedded chapters.
     */
    fun fetchLibexChapters(client: OkHttpClient, book: BookSummary): List<Chapter> {
        val rawTitle = book.title
            .substringBefore(":")
            .replace(Regex("""(?i)[,-]?\s*(cradle|book|volume|vol\.?)\b.*$"""), "")
            .trim()
            .ifBlank { book.title.trim() }
        if (rawTitle.isBlank()) return emptyList()

        return try {
            val searchUrlBuilder = "https://libexdb.com/search".toHttpUrl().newBuilder()
                .addQueryParameter("title", rawTitle)
                .addQueryParameter("limit", "6")
            val author = book.author?.trim().orEmpty()
            if (author.isNotBlank() && !author.equals("Unknown", ignoreCase = true)) {
                searchUrlBuilder.addQueryParameter("author", author)
            }
            val searchReq = Request.Builder().url(searchUrlBuilder.build()).get().build()
            val candidates = client.newCall(searchReq).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string().orEmpty()
                json.decodeFromString<List<LibexSearchBook>>(body)
            }
            val match = candidates.firstOrNull {
                it.asin.isNotBlank() && (it.language.isBlank() || it.language.equals("english", ignoreCase = true))
            } ?: candidates.firstOrNull { it.asin.isNotBlank() } ?: return emptyList()

            val chapReq = Request.Builder()
                .url("https://libexdb.com/book/${match.asin}/chapters")
                .get()
                .build()
            client.newCall(chapReq).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string().orEmpty()
                val parsed = json.decodeFromString<LibexChaptersResponse>(body)
                parsed.chapters.mapIndexed { idx, ch ->
                    Chapter(
                        chapter_id = "libex-${match.asin}-$idx",
                        book_id = book.book_id,
                        title = ch.title.ifBlank { "Chapter ${idx + 1}" },
                        start_ms = ch.startOffsetMs,
                        end_ms = ch.startOffsetMs + ch.lengthMs,
                        chapter_index = idx
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseAddedAtMs(raw: String): Long {
        if (raw.isBlank()) return System.currentTimeMillis()
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            try {
                return java.time.Instant.parse(raw).toEpochMilli()
            } catch (_: Exception) {}
        }
        return try {
            val cleaned = raw.substringBefore('.').removeSuffix("Z")
            val fmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }
            fmt.parse(cleaned)?.time ?: System.currentTimeMillis()
        } catch (_: Exception) {
            System.currentTimeMillis()
        }
    }

    fun mapToBookSummary(book: KestrelBook, endpoint: String, token: String?): BookSummary {
        val bookId = "kestrel-${book.id}"
        val streamUrl = buildStreamUrl(endpoint, book.id, 0, token)
        val coverUrl = buildCoverUrl(endpoint, book.id, token)
        val addedMs = parseAddedAtMs(book.addedAt)

        return BookSummary(
            book_id = bookId,
            file_path = streamUrl,
            fingerprint = bookId,
            title = book.title,
            author = book.author.takeIf { it.isNotBlank() },
            narrator = book.narrator.takeIf { it.isNotBlank() },
            series = book.series,
            series_position = book.seriesPosition,
            duration_ms = book.durationSec * 1000L,
            format = book.format,
            bitrate_kbps = book.bitrateKbps,
            sample_rate_hz = book.sampleRateHz,
            cover_art_path = coverUrl,
            file_size = book.fileSizeBytes,
            modified_at = addedMs,
            added_at = addedMs,
            description = book.description,
            year = book.releaseYear?.toString()
        )
    }
}

/**
 * Multi-track translation math conforming to Section 4 of the Kestrel specification.
 */
object KestrelPlayheadMath {

    /**
     * Resolves a target global second/millisecond position across multiple audio files
     * into the specific track index and the intra-track offset.
     */
    fun resolveGlobalPosition(tracks: List<KestrelPlugin.KestrelTrack>, targetGlobalMs: Long): Pair<Int, Long> {
        if (tracks.isEmpty()) return Pair(0, 0L)
        var accumulatedMs = 0L
        for (i in tracks.indices) {
            val trackDurationMs = tracks[i].durationSec * 1000L
            if (targetGlobalMs < accumulatedMs + trackDurationMs || i == tracks.size - 1) {
                val trackOffsetMs = (targetGlobalMs - accumulatedMs).coerceAtLeast(0L)
                return Pair(i, trackOffsetMs)
            }
            accumulatedMs += trackDurationMs
        }
        return Pair(0, 0L)
    }

    /**
     * Calculates the cumulative duration in milliseconds for all tracks prior to [trackIndex].
     */
    fun getAccumulatedMs(tracks: List<KestrelPlugin.KestrelTrack>, trackIndex: Int): Long {
        var total = 0L
        for (i in 0 until trackIndex.coerceAtMost(tracks.size)) {
            total += tracks[i].durationSec * 1000L
        }
        return total
    }

    /**
     * Calculates the total duration in milliseconds across all tracks.
     */
    fun getTotalDurationMs(tracks: List<KestrelPlugin.KestrelTrack>): Long {
        return tracks.sumOf { it.durationSec * 1000L }
    }
}
