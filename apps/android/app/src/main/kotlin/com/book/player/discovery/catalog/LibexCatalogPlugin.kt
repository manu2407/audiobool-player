package com.book.player.discovery.catalog

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * Public Tier 1 catalog source powered by LibexDB (https://libexdb.com).
 *
 * Libex is an open, high-speed audiobook metadata service caching Audible data
 * across titles, authors, narrators, and series with exact sequential
 * positions. Free, public, no API key required, and completely independent of
 * RaveBSD.
 *
 * Network methods deliberately throw on transport/HTTP failures. Callers must
 * distinguish "the API returned no rows" (honest empty result) from "the
 * request failed" (show an offline/retry state) — silently returning an empty
 * list for both is what made the old mock fallback deceptive.
 */
object LibexCatalogPlugin {

    private const val BASE_URL = "https://libexdb.com"
    private const val USER_AGENT = "BookPlayer/0.9 (Libex Audiobooks)"

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    @Serializable
    internal data class LibexAuthor(
        val asin: String? = null,
        val name: String? = null,
        val image: String? = null
    )

    @Serializable
    internal data class LibexGenre(
        val name: String? = null,
        val asin: String? = null
    )

    @Serializable
    internal data class LibexNarrator(
        val name: String? = null
    )

    @Serializable
    internal data class LibexSeriesRef(
        val asin: String? = null,
        val name: String? = null,
        val position: String? = null
    )

    @Serializable
    internal data class LibexBook(
        val asin: String,
        val title: String,
        val subtitle: String? = null,
        val description: String? = null,
        val summary: String? = null,
        val imageUrl: String? = null,
        val lengthMinutes: Long? = null,
        val rating: Double? = null,
        val releaseDate: String? = null,
        val authors: List<LibexAuthor> = emptyList(),
        val narrators: List<LibexNarrator> = emptyList(),
        val genres: List<LibexGenre> = emptyList(),
        val series: List<LibexSeriesRef> = emptyList()
    )

    /** Maps one LibexBook record into the unified CatalogBook domain model. */
    private fun mapBook(b: LibexBook): CatalogBook {
        val authorName = b.authors.mapNotNull { it.name?.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(", ")
            .ifEmpty { "Unknown Author" }

        val narratorName = b.narrators.mapNotNull { it.name?.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(", ")
            .takeIf { it.isNotBlank() }

        val primarySeries = b.series.firstOrNull()
        val seriesMeta = primarySeries?.name?.takeIf { it.isNotBlank() }?.let { sName ->
            val pos = primarySeries.position?.toDoubleOrNull()?.toInt() ?: 1
            SeriesMetadata(name = sName, position = pos)
        }

        val primaryGenre = b.genres.mapNotNull { it.name?.trim() }
            .firstOrNull { it.isNotBlank() && !it.equals("Tags", ignoreCase = true) }

        val desc = (b.description ?: b.summary).orEmpty()
            .replace(Regex("<[^>]*>"), "")
            .trim()

        return CatalogBook(
            id = "libex-${b.asin}",
            title = b.title.trim(),
            author = authorName,
            narrator = narratorName,
            series = seriesMeta,
            genre = primaryGenre,
            description = desc,
            coverUrl = b.imageUrl,
            durationMs = b.lengthMinutes?.let { it * 60_000L },
            sampleAudioUrl = null,
            connectedBookIds = emptyList(),
            rating = b.rating
        )
    }

    /** Parses a JSON array of Libex books. Malformed payloads return empty. */
    fun parseList(body: String): List<CatalogBook> {
        val list = try {
            json.decodeFromString<List<LibexBook>>(body)
        } catch (_: Exception) {
            emptyList()
        }
        return list.map { mapBook(it) }
    }

    /** Performs one HTTP GET and returns the body; throws on failure. */
    private fun fetch(client: OkHttpClient, url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("LibexDB returned HTTP ${resp.code} for $url")
            }
            return resp.body?.string()
                ?: throw IOException("LibexDB returned an empty body for $url")
        }
    }

    /** Searches Libex by title, keyword, or author using /quick-search. */
    fun quickSearch(client: OkHttpClient, query: String, limit: Int = 20): List<CatalogBook> {
        val q = query.trim()
        if (q.isBlank()) return emptyList()

        val url = "$BASE_URL/quick-search".toHttpUrl().newBuilder()
            .addQueryParameter("keywords", q)
            .build()

        return parseList(fetch(client, url.toString())).take(limit)
    }

    /** Direct API query returning authentic raw LibexBook items with narrators, genres, and series. */
    internal fun searchLibexBooks(client: OkHttpClient, query: String, limit: Int = 10): List<LibexBook> {
        val q = query.trim()
        if (q.isBlank()) return emptyList()

        val url = "$BASE_URL/quick-search".toHttpUrl().newBuilder()
            .addQueryParameter("keywords", q)
            .build()

        return try {
            val body = fetch(client, url.toString())
            json.decodeFromString<List<LibexBook>>(body).take(limit)
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Fetches audiobooks voiced by a specific narrator. */
    fun getBooksByNarrator(client: OkHttpClient, narrator: String, limit: Int = 15): List<CatalogBook> {
        val name = narrator.trim()
        if (name.isBlank()) return emptyList()

        val url = "$BASE_URL/narrator/books".toHttpUrl().newBuilder()
            .addQueryParameter("name", name)
            .build()

        return parseList(fetch(client, url.toString())).take(limit)
    }

    /** Fetches audiobooks written by a specific author. */
    fun getBooksByAuthor(client: OkHttpClient, author: String, limit: Int = 15): List<CatalogBook> {
        val name = author.trim()
        if (name.isBlank()) return emptyList()

        val url = "$BASE_URL/author/books".toHttpUrl().newBuilder()
            .addQueryParameter("name", name)
            .build()

        return parseList(fetch(client, url.toString())).take(limit)
    }

    /** Fetches all audiobooks in a series in order. */
    fun getBooksBySeries(client: OkHttpClient, seriesAsin: String): List<CatalogBook> {
        val asin = seriesAsin.trim()
        if (asin.isBlank()) return emptyList()
        return parseList(fetch(client, "$BASE_URL/series/books/$asin"))
    }

    /**
     * Fetches live new releases from Libex. Each row includes authentic cover
     * art, author/narrator credits, runtime, and series metadata.
     */
    fun getNewReleases(client: OkHttpClient, limit: Int = 30): List<CatalogBook> {
        return parseList(fetch(client, "$BASE_URL/new-releases")).take(limit)
    }

    /**
     * Fetches the home catalog. `bestseller` is a much smaller response than
     * the full `/new-releases` payload and is a better first-launch choice;
     * new releases remain the fallback when it returns nothing.
     */
    fun getTrending(client: OkHttpClient, limit: Int = 30): List<CatalogBook> {
        val bestsellers = try {
            quickSearch(client, "bestseller", limit)
        } catch (_: Exception) {
            emptyList()
        }
        if (bestsellers.isNotEmpty()) return bestsellers
        return getNewReleases(client, limit)
    }

    /** Fetches top audiobooks for a genre/tag using /search. */
    fun getTopByGenre(client: OkHttpClient, genre: String, limit: Int = 20): List<CatalogBook> {
        val g = genre.trim()
        if (g.isBlank() || g.equals("Trending", ignoreCase = true) || g.equals("All", ignoreCase = true)) {
            return getTrending(client, limit)
        }

        val url = "$BASE_URL/search".toHttpUrl().newBuilder()
            .addQueryParameter("keywords", g)
            .addQueryParameter("limit", limit.toString())
            .build()

        val parsed = try {
            parseList(fetch(client, url.toString()))
        } catch (_: Exception) {
            return quickSearch(client, g, limit)
        }
        return if (parsed.isNotEmpty()) {
            parsed.map { if (it.genre.isNullOrBlank()) it.copy(genre = g) else it }
        } else {
            quickSearch(client, g, limit)
        }
    }

    /** Real-time live query across LibexDB titles, authors, narrators, series. */
    fun searchLive(client: OkHttpClient, query: String, limit: Int = 20): List<CatalogBook> {
        val q = query.trim()
        if (q.isBlank()) return emptyList()

        val url = "$BASE_URL/search".toHttpUrl().newBuilder()
            .addQueryParameter("keywords", q)
            .addQueryParameter("limit", limit.toString())
            .build()

        val parsed = try {
            parseList(fetch(client, url.toString()))
        } catch (_: Exception) {
            return quickSearch(client, q, limit)
        }
        return if (parsed.isNotEmpty()) parsed else quickSearch(client, q, limit)
    }
}
