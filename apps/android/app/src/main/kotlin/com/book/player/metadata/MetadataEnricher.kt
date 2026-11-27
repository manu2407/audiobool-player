package com.book.player.metadata

import android.content.Context
import android.util.Log
import com.book.player.discovery.catalog.LibexCatalogPlugin
import com.book.player.discovery.plugins.OpenLibraryPlugin
import com.book.player.model.BookSummary
import com.book.player.repository.BookPlayerRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

class MetadataEnricher(
    private val context: Context,
    private val repository: BookPlayerRepository
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun enrichBook(book: BookSummary): Result<BookSummary> = withContext(Dispatchers.IO) {
        try {
            val title = book.title.trim()
            if (title.isBlank()) return@withContext Result.failure(IllegalArgumentException("Book title is blank"))

            // --- 1. Query LibexDB (Tier 1 Audible-Grade Catalog) ---
            var libexResults = LibexCatalogPlugin.searchLibexBooks(httpClient, title, limit = 5)
            if (libexResults.isEmpty()) {
                // Try sanitized title (removing sub-titles, volume prefixes or brackets)
                val cleanTitle = title.replace(Regex("(?i):.*|\\(.*\\)|\\[.*\\]"), "").trim()
                if (cleanTitle.isNotBlank() && cleanTitle != title) {
                    libexResults = LibexCatalogPlugin.searchLibexBooks(httpClient, cleanTitle, limit = 5)
                }
            }

            if (libexResults.isNotEmpty()) {
                val match = libexResults.first()
                Log.d("MetadataEnricher", "Found LibexDB match: '${match.title}' by ${match.authors.mapNotNull { it.name }}")

                val desc = (match.description ?: match.summary)
                    ?.replace(Regex("<[^>]*>"), "")
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }

                val genres = match.genres
                    .mapNotNull { it.name?.trim() }
                    .filter { it.isNotBlank() && !it.equals("Tags", ignoreCase = true) }
                    .distinct()
                    .take(3)
                    .joinToString(" · ")
                    .takeIf { it.isNotBlank() }

                val authors = match.authors
                    .mapNotNull { it.name?.trim() }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .joinToString(", ")
                    .takeIf { it.isNotBlank() }

                val narrators = match.narrators
                    .mapNotNull { it.name?.trim() }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .joinToString(", ")
                    .takeIf { it.isNotBlank() }

                val seriesMeta = match.series.firstOrNull()?.let { s ->
                    val sName = s.name?.trim()
                    if (!sName.isNullOrBlank()) sName else null
                }

                val releaseYear = match.releaseDate?.take(4)?.takeIf { it.all { c -> c.isDigit() } }

                var coverPath = book.cover_art_path
                val imageUrl = match.imageUrl?.trim()
                if (!imageUrl.isNullOrBlank()) {
                    try {
                        val coversDir = File(context.filesDir, "covers")
                        if (!coversDir.exists()) coversDir.mkdirs()
                        val localCoverFile = File(coversDir, "${book.book_id}.jpg")

                        val req = Request.Builder().url(imageUrl).get().build()
                        httpClient.newCall(req).execute().use { resp ->
                            if (resp.isSuccessful) {
                                resp.body?.byteStream()?.use { input ->
                                    FileOutputStream(localCoverFile).use { output ->
                                        input.copyTo(output)
                                    }
                                }
                                coverPath = localCoverFile.absolutePath
                            }
                        }
                    } catch (e: Exception) {
                        Log.w("MetadataEnricher", "Failed to cache Libex cover: ${e.message}")
                        if (coverPath == null) coverPath = imageUrl
                    }
                }

                val updated = book.copy(
                    description = desc ?: book.description,
                    genre = genres ?: book.genre,
                    author = authors ?: book.author,
                    narrator = narrators ?: book.narrator,
                    series = seriesMeta ?: book.series,
                    year = releaseYear ?: book.year,
                    cover_art_path = coverPath ?: book.cover_art_path
                )

                repository.upsertBook(updated)
                repository.fetchBooks()
                Log.i("MetadataEnricher", "Successfully enriched metadata for '${book.title}' from LibexDB")
                return@withContext Result.success(updated)
            }

            // --- 2. Fallback to Open Library (if Libex has zero matches) ---
            val query = "${book.title} ${book.author.orEmpty()}".trim()
            val olResults = OpenLibraryPlugin.search(httpClient, query, limit = 5)
            if (olResults.isEmpty()) {
                return@withContext Result.failure(NoSuchElementException("No metadata matches found on LibexDB or OpenLibrary for '$query'"))
            }

            val bestMatch = olResults.first()
            val workKey = bestMatch.remoteId
            val cleanKey = if (workKey.startsWith("/")) workKey else "/$workKey"

            var enrichedDescription: String? = null
            var enrichedGenre: String? = null
            var enrichedCoverPath: String? = book.cover_art_path

            try {
                val workUrl = "https://openlibrary.org$cleanKey.json"
                val req = Request.Builder()
                    .url(workUrl)
                    .header("User-Agent", "BookPlayer/0.9 (metadata-enricher)")
                    .get()
                    .build()

                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty()
                        val root = json.parseToJsonElement(body).jsonObject

                        val descElement = root["description"]
                        enrichedDescription = when {
                            descElement == null -> null
                            descElement is JsonObject -> descElement["value"]?.jsonPrimitive?.content
                            else -> descElement.jsonPrimitive.content
                        }

                        val subjects = root["subjects"]?.jsonArray?.mapNotNull {
                            try { it.jsonPrimitive.content } catch (_: Exception) { null }
                        }
                        if (!subjects.isNullOrEmpty()) {
                            enrichedGenre = subjects.take(3).joinToString(" · ")
                        }

                        val coverIds = root["covers"]?.jsonArray?.mapNotNull {
                            try { it.jsonPrimitive.content.toLongOrNull() } catch (_: Exception) { null }
                        }
                        val bestCoverId = coverIds?.firstOrNull { it > 0 }
                        if (bestCoverId != null) {
                            val remoteCoverUrl = "https://covers.openlibrary.org/b/id/$bestCoverId-L.jpg"
                            val coversDir = File(context.filesDir, "covers")
                            if (!coversDir.exists()) coversDir.mkdirs()
                            val localCoverFile = File(coversDir, "${book.book_id}.jpg")

                            try {
                                val coverReq = Request.Builder().url(remoteCoverUrl).get().build()
                                httpClient.newCall(coverReq).execute().use { coverResp ->
                                    if (coverResp.isSuccessful) {
                                        coverResp.body?.byteStream()?.use { input ->
                                            FileOutputStream(localCoverFile).use { output ->
                                                input.copyTo(output)
                                            }
                                        }
                                        enrichedCoverPath = localCoverFile.absolutePath
                                    }
                                }
                            } catch (_: Exception) {
                                enrichedCoverPath = remoteCoverUrl
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w("MetadataEnricher", "Failed to fetch OpenLibrary work JSON: ${e.message}")
            }

            val fallbackBook = book.copy(
                description = enrichedDescription ?: bestMatch.description ?: book.description,
                genre = enrichedGenre ?: book.genre,
                cover_art_path = enrichedCoverPath ?: bestMatch.coverUrl ?: book.cover_art_path,
                author = if (book.author.isNullOrBlank()) bestMatch.author.substringBefore(" ·") else book.author
            )

            repository.upsertBook(fallbackBook)
            repository.fetchBooks()
            Log.d("MetadataEnricher", "Successfully enriched metadata for '${book.title}' via OpenLibrary fallback")
            Result.success(fallbackBook)
        } catch (e: Exception) {
            Log.e("MetadataEnricher", "Failed to enrich metadata for '${book.title}'", e)
            Result.failure(e)
        }
    }
}
