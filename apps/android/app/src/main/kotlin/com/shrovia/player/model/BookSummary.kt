package com.shrovia.player.model

import kotlinx.serialization.Serializable

@Serializable
data class BookSummary(
    val book_id: String,
    val file_path: String,
    val fingerprint: String,
    val title: String,
    val author: String? = null,
    val album: String? = null,
    val narrator: String? = null,
    val series: String? = null,
    val series_position: Double? = null,
    val publisher: String? = null,
    val genre: String? = null,
    val year: String? = null,
    val description: String? = null,
    val duration_ms: Long,
    val format: String,
    val bitrate_kbps: Long? = null,
    val sample_rate_hz: Long? = null,
    val cover_art_path: String? = null,
    val file_size: Long,
    val modified_at: Long,
    val added_at: Long,
    val last_played_at: Long? = null,
    /** Last saved playback position in ms; null when never played. Joined
     * from playback_state on every listing — drives progress bars and the
     * Finished shelf. */
    val resume_position_ms: Long? = null,
    /** User-marked favorite; preserved across rescans. */
    val is_favorite: Boolean = false
)
