package com.book.player.discovery.plugins

import com.book.player.discovery.DiscoveryBook
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Shared Internet Archive advancedsearch backend.
 *
 * Used by the LibriVox plugin (scoped to `collection:librivoxaudio`) and the
 * general Archive.org plugin (scoped to `mediatype:audio`). One query builder
 * and one tolerant parser (IA fields come back as string OR list).
 */
object IaSearch {

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; isLenient = true }

    @Serializable
    internal data class IaDoc(
        val identifier: String = "",
        val title: JsonElement? = null,
        val creator: JsonElement? = null,
        val description: JsonElement? = null
    )

    @Serializable
    private data class IaResponseInner(val docs: List<IaDoc> = emptyList())

    @Serializable
    private data class IaResponse(val response: IaResponseInner = IaResponseInner())

    internal fun firstString(el: JsonElement?): String = when (el) {
        is JsonPrimitive -> if (el.isString) el.content else el.toString()
        is JsonArray -> el.firstOrNull()?.let(::firstString).orEmpty()
        else -> ""
    }

    /** Keeps IA query syntax intact — strips chars with special meaning there. */
    fun sanitize(raw: String): String =
        raw.map { c -> if (c.isLetterOrDigit() || c == ' ' || c == '-' || c == '\'') c else ' ' }
            .joinToString("").trim().replace(Regex("\\s+"), " ")

    fun parse(sourceId: String, defaultAuthor: String, body: String): List<DiscoveryBook> {
        val res = try {
            json.decodeFromString(IaResponse.serializer(), body)
        } catch (_: Exception) {
            return emptyList()
        }
        return res.response.docs.mapNotNull { d ->
            if (d.identifier.isBlank()) return@mapNotNull null
            val title = firstString(d.title).ifBlank { return@mapNotNull null }
            DiscoveryBook(
                sourceId = sourceId,
                remoteId = d.identifier,
                title = title,
                author = firstString(d.creator).ifBlank { defaultAuthor },
                description = firstString(d.description).take(300),
                coverUrl = "https://archive.org/services/img/${d.identifier}",
                detailUrl = "https://archive.org/details/${d.identifier}"
            )
        }
    }

    /**
     * @param scopeFilter IA filter expression, e.g. `collection:librivoxaudio`
     * or `mediatype:audio`. The user's query matches title/creator only —
     * description matching is too noisy at archive scale.
     */
    fun search(
        client: OkHttpClient,
        sourceId: String,
        defaultAuthor: String,
        scopeFilter: String,
        query: String,
        limit: Int = 25
    ): List<DiscoveryBook> {
        val q = sanitize(query)
        if (q.isBlank()) return emptyList()
        val url = "https://archive.org/advancedsearch.php".toHttpUrl().newBuilder()
            .addQueryParameter("q", "$scopeFilter AND (title:($q) OR creator:($q))")
            .addQueryParameter("fl[]", "identifier")
            .addQueryParameter("fl[]", "title")
            .addQueryParameter("fl[]", "creator")
            .addQueryParameter("fl[]", "description")
            .addQueryParameter("rows", limit.coerceIn(1, 50).toString())
            .addQueryParameter("page", "1")
            .addQueryParameter("output", "json")
            .build()
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "BookPlayer/0.9 (local-first audiobook player)")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            return parse(sourceId, defaultAuthor, resp.body?.string().orEmpty())
        }
    }
}
