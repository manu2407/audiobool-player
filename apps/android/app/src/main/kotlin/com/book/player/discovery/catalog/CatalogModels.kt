package com.book.player.discovery.catalog

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Structured series sequencing for audiobooks.
 */
@Serializable
data class SeriesMetadata(
    val name: String,
    val position: Int = 1,
    @SerialName("total_count") val totalCount: Int? = null,
    @SerialName("next_book_id") val nextBookId: String? = null
)

/**
 * Clean metadata representation for a book discovered via the Tier 1 Public Catalog Engine
 * (e.g. Libex Audible API, Apple Books / iTunes API, or local cached database).
 *
 * This provides the rich browsing experience (cover art, narrator, series, genre, recommendations)
 * completely decoupled from RaveBSD scrapers.
 */
@Serializable
data class CatalogBook(
    val id: String,
    val title: String,
    val author: String,
    val narrator: String? = null,
    val series: SeriesMetadata? = null,
    val genre: String? = null,
    val description: String = "",
    @SerialName("cover_url") val coverUrl: String? = null,
    @SerialName("duration_ms") val durationMs: Long? = null,
    @SerialName("sample_audio_url") val sampleAudioUrl: String? = null,
    @SerialName("connected_book_ids") val connectedBookIds: List<String> = emptyList(),
    val rating: Double? = null,
    @SerialName("recommendation_reason") val recommendationReason: String? = null
) {
    /**
     * Builds the clean, focused query string to send to Tier 2 RaveBSD
     * when the user actually decides to listen to or download this book.
     */
    fun toRavebsdQuery(): String = buildString {
        append(title)
        if (author.isNotBlank() && !author.equals("Unknown", ignoreCase = true)) {
            append(" ").append(author)
        }
    }.trim()
}

/**
 * Role of a creator in the audiobook industry.
 */
@Serializable
enum class CreatorRole {
    @SerialName("Author") AUTHOR,
    @SerialName("Narrator") NARRATOR
}

/**
 * Creator card representation for Narrator and Author spotlight grids.
 */
@Serializable
data class CreatorProfile(
    val name: String,
    val role: CreatorRole,
    @SerialName("sample_cover_url") val sampleCoverUrl: String? = null,
    @SerialName("sample_book_title") val sampleBookTitle: String? = null,
    @SerialName("book_count") val bookCount: Int = 0
)

/**
 * Next-in-series progression card.
 */
@Serializable
data class SeriesContinuation(
    @SerialName("series_name") val seriesName: String,
    @SerialName("current_book_title") val currentBookTitle: String,
    @SerialName("next_book") val nextBook: CatalogBook,
    val position: Int,
    val total: Int? = null
)

/**
 * Complete deduplicated feed payload for the Discover hub screen.
 * Guarantees zero book repetition across all displayed shelves.
 */
@Serializable
data class DiscoverFeed(
    @SerialName("hero_spotlight") val heroSpotlight: List<CatalogBook> = emptyList(),
    @SerialName("series_continuations") val seriesContinuations: List<SeriesContinuation> = emptyList(),
    @SerialName("connected_reads") val connectedReads: List<CatalogBook> = emptyList(),
    @SerialName("top_narrators") val topNarrators: List<CreatorProfile> = emptyList(),
    @SerialName("top_authors") val topAuthors: List<CreatorProfile> = emptyList()
)

/**
 * Physical format of a resolved audio release from RaveBSD / Archive.org.
 */
@Serializable
enum class ReleaseFormat {
    SingleM4bWithChapters,
    TaggedMp3Collection,
    SingleAudioFile,
    CompressedZip,
    Unknown
}

/**
 * Normalized audio release candidate with health & verification metrics.
 */
@Serializable
data class ResolvedRelease(
    @SerialName("release_id") val releaseId: String,
    @SerialName("source_name") val sourceName: String,
    @SerialName("raw_title") val rawTitle: String,
    @SerialName("magnet_url") val magnetUrl: String? = null,
    @SerialName("direct_url") val directUrl: String? = null,
    val format: ReleaseFormat = ReleaseFormat.Unknown,
    val seeders: Int? = null,
    @SerialName("size_bytes") val sizeBytes: Long? = null,
    @SerialName("verified_release") val isVerified: Boolean = false,
    @SerialName("match_confidence") val matchConfidence: Float = 0f,
    @SerialName("usability_score") val usabilityScore: Float = 0f,
    @SerialName("release_volume") val releaseVolume: Int? = null,
    @SerialName("expected_volume") val expectedVolume: Int? = null,
    @SerialName("volume_mismatch") val volumeMismatch: Boolean = false,
    @SerialName("collection_release") val collectionRelease: Boolean = false,
    @SerialName("collection_covers") val collectionCovers: Boolean = false,
    @SerialName("collection_start") val collectionStart: Int? = null,
    @SerialName("collection_end") val collectionEnd: Int? = null
)

