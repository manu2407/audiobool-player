package com.book.player.discovery.plugins

import com.book.player.discovery.DiscoveryBook
import com.book.player.discovery.DiscoveryKeys
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Open Library metadata search (https://openlibrary.org/search.json).
 * No key, plain HTTPS GET. Covers via covers.openlibrary.org.
 * Parsing is a pure function for unit tests.
 */
object OpenLibraryPlugin {

    const val SOURCE_ID = DiscoveryKeys.PLUGIN_OPEN_LIBRARY

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; isLenient = true }

    @Serializable
    private data class OlDoc(
        val key: String = "",
        val title: String = "",
        val author_name: List<String> = emptyList(),
        val cover_i: Long? = null,
        val first_publish_year: Int? = null
    )

    @Serializable
    private data class OlResponse(val docs: List<OlDoc> = emptyList())

    fun parse(body: String): List<DiscoveryBook> {
        val res = try {
            json.decodeFromString(OlResponse.serializer(), body)
        } catch (_: Exception) {
            return emptyList()
        }
        return res.docs.mapNotNull { d ->
            if (d.key.isBlank() || d.title.isBlank()) return@mapNotNull null
            val author = d.author_name.filter { it.isNotBlank() }
                .joinToString(", ").ifBlank { "Unknown author" }
            val year = d.first_publish_year?.let { " · $it" }.orEmpty()
            DiscoveryBook(
                sourceId = SOURCE_ID,
                remoteId = d.key,
                title = d.title,
                author = author + year,
                description = "Open Library metadata — use it to find a matching audio edition.",
                coverUrl = d.cover_i?.let { "https://covers.openlibrary.org/b/id/$it-M.jpg" },
                detailUrl = "https://openlibrary.org${d.key}"
            )
        }
    }

    /** Network call — keep off the main thread (repository wraps with Dispatchers.IO). */
    fun search(client: OkHttpClient, query: String, limit: Int = 25): List<DiscoveryBook> {
        val q = query.trim()
        if (q.isBlank()) return emptyList()
        val url = "https://openlibrary.org/search.json".toHttpUrl().newBuilder()
            .addQueryParameter("q", q)
            .addQueryParameter("limit", limit.coerceIn(1, 50).toString())
            .addQueryParameter("fields", "key,title,author_name,cover_i,first_publish_year")
            .build()
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "BookPlayer/0.9 (local-first audiobook player)")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            return parse(resp.body?.string().orEmpty())
        }
    }
}
