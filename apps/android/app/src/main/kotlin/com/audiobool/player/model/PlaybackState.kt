package com.audiobool.player.model

import kotlinx.serialization.Serializable

@Serializable
data class PlaybackState(
    val book_id: String,
    val position_ms: Long,
    val duration_ms: Long,
    val updated_at: Long
)
