package com.book.player.discovery.plugins

import com.book.player.discovery.DiscoveryBook
import com.book.player.discovery.DiscoveryKeys
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * RaveBSD self-hosted audiobook API.
 *
 * GET {endpoint}/api/v1/search?q=...&mode=audiobooks&kind=audio
 * with the key in the X-API-Key header. The response is
 * { source, results: [ ... ], meta, libraries } — see RAVEBSD-API-PLUGIN.md.
 *
 * The mDNS name can hang on some networks, so the .test name is tried as a
 * fallback. Parsing is pure for unit tests.
 */
object RavebsdPlugin {

    const val SOURCE_ID = DiscoveryKeys.PLUGIN_RAVEBSD
    const val DEFAULT_ENDPOINT = "http://ravebsd.local:8686"
    const val FALLBACK_ENDPOINT = "http://ravebsd.test:8686"

    /**
     * Intentionally empty: this repo is public, so a real key must never be a
     * build default. The user pastes their own key in Settings → API Plugins;
     * it is stored on the device and used for every request.
     */
    const val DEFAULT_API_KEY = ""

    const val ADMIN_URL = "http://ravebsd.test:8686/admin"

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; isLenient = true }

    @Serializable
    private data class RavebsdHit(
        val id: String = "",
        val title: String = "",
        val author: String = "",
        val narrator: String = "",
        val language: String = "",
        val source: String = "",
        val length: String = "",
        val linkType: String = "",
        val coverUrl: String? = null,
        val pageUrl: String? = null,
        val detailUrl: String? = null
    )

    @Serializable
    private data class RavebsdResponse(val results: List<RavebsdHit> = emptyList())

    fun parse(body: String): List<DiscoveryBook> {
        val res = try {
            json.decodeFromString(RavebsdResponse.serializer(), body)
        } catch (_: Exception) {
            return emptyList()
        }
        return res.results.mapNotNull { r ->
            if (r.id.isBlank() || r.title.isBlank()) return@mapNotNull null
            val author = listOf(r.author, r.narrator).filter { it.isNotBlank() }
                .distinct().joinToString(", ").ifBlank { "Unknown author" }
            val meta = listOf(r.source, r.language, r.length).filter { it.isNotBlank() }
                .joinToString(" · ")
            DiscoveryBook(
                sourceId = SOURCE_ID,
                remoteId = r.id,
                title = r.title,
                author = author,
                description = meta,
                coverUrl = r.coverUrl?.takeIf { it.isNotBlank() && it.startsWith("http") },
                detailUrl = (r.pageUrl ?: r.detailUrl)?.takeIf { it.isNotBlank() && it.startsWith("http") },
                linkType = r.linkType.takeIf { it.isNotBlank() }
            )
        }
    }

    /** A server answer the user can act on (bad key, expired result). */
    class RavebsdException(
        message: String,
        /** False when repeating the same request cannot help (expired id). */
        val retryable: Boolean = true
    ) : Exception(message)

    /** What /resolve adds once a result is picked: the real, fetchable link. */
    data class ResolvedLink(
        val magnet: String = "",
        val infoHash: String = "",
        val directUrl: String = "",
        val downloadUrl: String = "",
        val linkType: String = "",
        val format: String = "",
        val filesize: Long = 0,
        val length: String = "",
        val narrator: String = "",
        val tracks: Int = 0,
        val bitrate: String = "",
        val abridged: Boolean? = null
    )

    @Serializable
    private data class RavebsdResolve(
        val magnet: String = "",
        val infoHash: String = "",
        val directUrl: String = "",
        val downloadUrl: String = "",
        val linkType: String = "",
        val format: String = "",
        val filesize: Long = 0,
        val length: String = "",
        val narrator: String = "",
        val tracks: Int = 0,
        val bitrate: String = "",
        val abridged: Boolean? = null
    )

    fun parseResolved(body: String): ResolvedLink? = try {
        val r = json.decodeFromString(RavebsdResolve.serializer(), body)
        ResolvedLink(
            magnet = r.magnet,
            infoHash = r.infoHash,
            directUrl = r.directUrl,
            downloadUrl = r.downloadUrl,
            linkType = r.linkType,
            format = r.format,
            filesize = r.filesize,
            length = r.length,
            narrator = r.narrator,
            tracks = r.tracks,
            bitrate = r.bitrate,
            abridged = r.abridged
        )
    } catch (_: Exception) {
        null
    }

    /** Network call — keep off the main thread (repository wraps with Dispatchers.IO). */
    fun search(
        client: OkHttpClient,
        query: String,
        endpoint: String = DEFAULT_ENDPOINT,
        apiKey: String = DEFAULT_API_KEY
    ): List<DiscoveryBook> {
        val q = query.trim()
        if (q.isBlank()) return emptyList()

        val bases = listOf(endpoint, FALLBACK_ENDPOINT).distinct()
        var lastError: Exception? = null
        for (base in bases) {
            val root = base.trim().trimEnd('/')
            if (!root.startsWith("http://") && !root.startsWith("https://")) continue
            val url = "$root/api/v1/search?q=${java.net.URLEncoder.encode(q, "UTF-8")}" +
                "&mode=audiobooks&kind=audio"
            val req = Request.Builder()
                .url(url)
                .header("X-API-Key", apiKey)
                .get()
                .build()
            val response = try {
                client.newCall(req).execute()
            } catch (e: Exception) {
                lastError = e
                continue
            }
            response.use { resp ->
                when {
                    // A rejected key is not fixed by trying another address,
                    // and it should not be reported as "unreachable".
                    resp.code == 401 -> throw RavebsdException(
                        "The API key was rejected. Check Settings → API Plugins."
                    )
                    !resp.isSuccessful -> lastError = IllegalStateException("HTTP ${resp.code}")
                    else -> return parse(resp.body?.string().orEmpty())
                }
            }
        }
        throw lastError ?: IllegalStateException("No valid RaveBSD address configured")
    }

    /**
     * GET {endpoint}/resolve?id=... — turns a search hit into its actual link.
     * AudiobookBay hits carry no magnet in the search response, so this call is
     * what produces one. Results expire server-side (the search cache), hence the
     * 404 path.
     */
    fun resolve(
        client: OkHttpClient,
        id: String,
        endpoint: String = DEFAULT_ENDPOINT,
        apiKey: String = DEFAULT_API_KEY
    ): ResolvedLink {
        val rid = id.trim()
        if (rid.isBlank()) throw IllegalArgumentException("Missing result id")

        val bases = listOf(endpoint, FALLBACK_ENDPOINT).distinct()
        var lastError: Exception? = null
        for (base in bases) {
            val root = base.trim().trimEnd('/')
            if (!root.startsWith("http://") && !root.startsWith("https://")) continue
            val url = "$root/resolve?id=${java.net.URLEncoder.encode(rid, "UTF-8")}"
            val req = Request.Builder()
                .url(url)
                .header("X-API-Key", apiKey)
                .get()
                .build()
            val response = try {
                client.newCall(req).execute()
            } catch (e: Exception) {
                lastError = e
                continue
            }
            response.use { resp ->
                when {
                    // /resolve is not under /api/v1, so a server with an admin
                    // password asks for a session even when the key is valid.
                    // Tell that apart from a plain bad key instead of sending
                    // the user to fix the wrong thing.
                    resp.code == 401 -> {
                        val body = resp.body?.string().orEmpty()
                        val needsSignIn = body.contains("sign in", ignoreCase = true)
                        throw RavebsdException(
                            if (needsSignIn) {
                                "RaveBSD needs a sign-in to resolve links. API keys only " +
                                    "work for this when the server has no admin password."
                            } else {
                                "The API key was rejected. Check Settings → API Plugins."
                            }
                        )
                    }
                    // The server understood the id and says it is gone; another
                    // address cannot know it either.
                    resp.code == 404 -> throw RavebsdException(
                        message = "This result expired on the server. Search again.",
                        retryable = false
                    )
                    !resp.isSuccessful -> lastError = IllegalStateException("HTTP ${resp.code}")
                    else -> {
                        val link = parseResolved(resp.body?.string().orEmpty())
                        if (link != null) return link
                        lastError = IllegalStateException("Unreadable resolve response")
                    }
                }
            }
        }
        throw lastError ?: IllegalStateException("No valid RaveBSD address configured")
    }
}
