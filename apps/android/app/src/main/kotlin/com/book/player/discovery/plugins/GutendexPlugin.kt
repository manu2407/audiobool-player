package com.book.player.discovery.plugins

import com.book.player.discovery.DiscoveryBook
import com.book.player.discovery.DiscoveryKeys
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Project Gutenberg metadata via the Gutendex mirror API.
 * Docs: https://gutendex.com/ — no key, plain HTTPS GET.
 * Parsing is a pure function for unit tests.
 */
object GutendexPlugin {

    const val SOURCE_ID = DiscoveryKeys.PLUGIN_GUTENDEX

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; isLenient = true }

    @Serializable
    private data class GxAuthor(val name: String = "")

    @Serializable
    private data class GxBook(
        val id: Int = 0,
        val title: String = "",
        val authors: List<GxAuthor> = emptyList(),
        val subjects: List<String> = emptyList(),
        val formats: Map<String, String> = emptyMap()
    )

    @Serializable
    private data class GxResponse(val results: List<GxBook> = emptyList())

    fun parse(body: String): List<DiscoveryBook> {
        val res = try {
            json.decodeFromString(GxResponse.serializer(), body)
        } catch (_: Exception) {
            return emptyList()
        }
        return res.results.mapNotNull { b ->
            if (b.id == 0 || b.title.isBlank()) return@mapNotNull null
            val author = b.authors.map { it.name }.filter { it.isNotBlank() }
                .joinToString(", ").ifBlank { "Unknown author" }
            DiscoveryBook(
                sourceId = SOURCE_ID,
                remoteId = b.id.toString(),
                title = b.title,
                author = author,
                description = b.subjects.take(5).joinToString(" · "),
                coverUrl = b.formats["image/jpeg"]?.takeIf { it.isNotBlank() },
                detailUrl = "https://www.gutenberg.org/ebooks/${b.id}"
            )
        }
    }

    /** Network call — keep off the main thread (repository wraps with Dispatchers.IO). */
    fun search(client: OkHttpClient, query: String): List<DiscoveryBook> {
        val q = query.trim()
        if (q.isBlank()) return emptyList()
        val url = "https://gutendex.com/books/".toHttpUrl().newBuilder()
            .addQueryParameter("search", q)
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
