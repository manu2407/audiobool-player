package com.book.player.discovery.catalog

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Public Tier 1 Catalog Plugin powered by Apple Books / iTunes Search API.
 *
 * Provides dedicated audiobook metadata, narrator credits, and high-res artwork.
 * Requires NO API key, free, and completely independent of RaveBSD.
 */
object ItunesCatalogPlugin {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    @Serializable
    private data class ItunesResult(
        val collectionId: Long? = null,
        val collectionName: String? = null,
        val artistName: String? = null,
        val artworkUrl100: String? = null,
        val artworkUrl600: String? = null,
        val previewUrl: String? = null,
        val description: String? = null,
        val trackTimeMillis: Long? = null,
        val primaryGenreName: String? = null
    )

    @Serializable
    private data class ItunesResponse(
        val resultCount: Int = 0,
        val results: List<ItunesResult> = emptyList()
    )

    /**
     * Pure parser function from JSON body to normalized CatalogBook list.
     */
    fun parse(body: String): List<CatalogBook> {
        val resp = try {
            json.decodeFromString<ItunesResponse>(body)
        } catch (_: Exception) {
            return emptyList()
        }

        return resp.results.mapNotNull { r ->
            val title = r.collectionName?.trim().orEmpty()
            if (title.isBlank()) return@mapNotNull null

            val author = r.artistName?.trim() ?: "Unknown Author"
            val rawDesc = r.description?.trim().orEmpty()

            // Extract narrator if present in description ("Narrated by Scott Brick" etc.)
            val narrator = extractNarrator(rawDesc, author)

            // Upscale artwork to 600x600 for sharp phone displays
            val cover = r.artworkUrl600
                ?: r.artworkUrl100?.replace("100x100bb", "600x600bb")

            CatalogBook(
                id = "itunes-${r.collectionId ?: title.hashCode()}",
                title = title,
                author = author,
                narrator = narrator,
                genre = r.primaryGenreName,
                description = rawDesc.replace(Regex("<[^>]*>"), ""), // strip any HTML tags
                coverUrl = cover,
                durationMs = r.trackTimeMillis,
                sampleAudioUrl = r.previewUrl
            )
        }
    }

    /**
     * Searches the iTunes public audiobook API and returns an empty list for
     * any failure. Prefer [searchStrict] when the caller needs to distinguish
     * a network failure from a genuine zero-result search.
     */
    fun search(client: OkHttpClient, query: String, limit: Int = 20): List<CatalogBook> {
        return try {
            searchStrict(client, query, limit)
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Searches the iTunes public audiobook API. Throws on transport/HTTP
     * failures so discovery can show an honest offline state instead of
     * silently substituting fake books.
     */
    fun searchStrict(client: OkHttpClient, query: String, limit: Int = 20): List<CatalogBook> {
        val q = query.trim()
        if (q.isBlank()) return emptyList()

        val url = "https://itunes.apple.com/search".toHttpUrl().newBuilder()
            .addQueryParameter("media", "audiobook")
            .addQueryParameter("term", q)
            .addQueryParameter("limit", limit.coerceIn(1, 50).toString())
            .build()

        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "BookPlayer/0.9 (Audiobook Catalog)")
            .get()
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw java.io.IOException("iTunes returned HTTP ${resp.code}")
            }
            return parse(resp.body?.string().orEmpty())
        }
    }

    private fun extractNarrator(description: String, author: String): String? {
        val patterns = listOf(
            Regex("""(?:Narrated|Read)\s+by:?\s+([A-Z][a-zA-Z.'\-]+(?:\s+[A-Z][a-zA-Z.'\-]+)*?)(?=\s+(?:with|and|in|&)|[.,;]|$)""", RegexOption.IGNORE_CASE),
            Regex("""Narrator:\s*([A-Z][a-zA-Z.'\-]+(?:\s+[A-Z][a-zA-Z.'\-]+)*?)(?=\s+(?:with|and|in|&)|[.,;]|$)""", RegexOption.IGNORE_CASE)
        )
        for (pattern in patterns) {
            val match = pattern.find(description)
            if (match != null) {
                val candidate = match.groupValues[1].trim()
                if (candidate.isNotBlank() && !candidate.equals(author, ignoreCase = true)) {
                    return candidate
                }
            }
        }
        return null
    }
}
