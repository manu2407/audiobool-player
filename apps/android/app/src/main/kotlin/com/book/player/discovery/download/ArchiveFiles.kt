package com.book.player.discovery.download

import com.book.player.discovery.plugins.IaSearch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Resolves an Internet Archive item into downloadable audio files.
 *
 * Metadata: `https://archive.org/metadata/<id>` → `{files: [...]}`.
 * Only `source == "original"` audio is considered (no derived PNGs,
 * spectrograms, OCR sidecars, torrents).
 *
 * Pick rule (matches the app's one-file-one-book library model —
 * the Rust scanner fingerprints each file as its own book):
 * - a single `.m4b` wins (chapterized, plays + repairs well here)
 * - else exactly one audio file of any supported kind wins
 * - else the item is multi-part, which V1 does not download
 */
object ArchiveFiles {

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; isLenient = true }

    private val AUDIO_EXTS = setOf("m4b", "mp3", "m4a", "ogg", "opus", "flac")

    @Serializable
    data class IaFile(
        val name: String = "",
        val size: Long = 0L,
        val source: String = "",
        val format: String = ""
    )

    @Serializable
    private data class IaMetadata(
        val files: List<IaFile> = emptyList(),
        val metadata: Map<String, kotlinx.serialization.json.JsonElement> = emptyMap()
    )

    /** Listing result including the archive's own access flag. */
    data class AudioListing(
        val files: List<IaFile>,
        /** True when the item is login/lending-gated — files will 401. */
        val restricted: Boolean
    )

    /** Original-source audio files only, M4B first, then by name. */
    fun parseAudio(body: String): List<IaFile> {
        val res = try {
            json.decodeFromString(IaMetadata.serializer(), body)
        } catch (_: Exception) {
            return emptyList()
        }
        return res.files
            .filter { f ->
                f.source == "original" &&
                    f.name.isNotBlank() &&
                    f.name.substringAfterLast('.', "").lowercase() in AUDIO_EXTS
            }
            .sortedWith(compareBy({ !it.name.endsWith(".m4b", ignoreCase = true) }, { it.name }))
    }

    sealed interface Pick {
        data class Single(val file: IaFile) : Pick
        data class Multi(val files: List<IaFile>) : Pick
        object None : Pick
    }

    fun pick(files: List<IaFile>): Pick = when {
        files.isEmpty() -> Pick.None
        files.size == 1 -> Pick.Single(files[0])
        files.any { it.name.endsWith(".m4b", ignoreCase = true) } ->
            Pick.Single(files.first { it.name.endsWith(".m4b", ignoreCase = true) })
        else -> Pick.Multi(files)
    }

    /** `https://archive.org/download/<id>/<name>` with the name encoded. */
    fun downloadUrl(identifier: String, name: String): String {
        val encoded = name.split("/").joinToString("/") { part ->
            java.net.URLEncoder.encode(part, "UTF-8").replace("+", "%20")
        }
        return "https://archive.org/download/$identifier/$encoded"
    }

    /** True when the item is login/lending-gated — its files will 401. */
    internal fun isRestricted(body: String): Boolean {
        val meta = try {
            json.decodeFromString(IaMetadata.serializer(), body)
        } catch (_: Exception) {
            return false
        }
        // Note: JsonPrimitive.toString() keeps quotes — IaSearch.firstString unquotes.
        return IaSearch.firstString(meta.metadata["access-restricted"]).equals("true", ignoreCase = true) ||
            IaSearch.firstString(meta.metadata["is_dark"]).equals("true", ignoreCase = true)
    }

    /** Network call — keep off the main thread. */
    fun listAudio(client: OkHttpClient, identifier: String): AudioListing {
        val req = Request.Builder()
            .url("https://archive.org/metadata/$identifier")
            .header("User-Agent", "BookPlayer/0.9 (local-first audiobook player)")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return AudioListing(emptyList(), restricted = false)
            val body = resp.body?.string().orEmpty()
            val restricted = isRestricted(body)
            val files = parseAudio(body)
            return AudioListing(files, restricted)
        }
    }

    /** Filesystem-safe single path segment (book subfolder or file name). */
    fun safeSegment(raw: String, maxLen: Int = 80): String {
        val cleaned = raw.map { c ->
            if (c.isLetterOrDigit() || c == ' ' || c == '.' || c == '-' || c == '_' || c == '\'') c else '_'
        }.joinToString("").trim().replace(Regex("\\s+"), " ")
        val core = cleaned.take(maxLen).trim().trimEnd('.')
        return if (core.any { it.isLetterOrDigit() }) core else "download"
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0) return "unknown size"
        val units = arrayOf("B", "KB", "MB", "GB")
        var v = bytes.toDouble()
        var i = 0
        while (v >= 1024 && i < units.lastIndex) {
            v /= 1024
            i++
        }
        return if (i == 0) "$bytes B" else "%.1f %s".format(v, units[i])
    }
}
