package com.shrovia.player.model

import kotlinx.serialization.Serializable

@Serializable
data class PlaybackResume(
    val book_id: String,
    val saved_position_ms: Long,
    val resume_position_ms: Long,
    val duration_ms: Long,
    val progress: Double,
    val updated_at: Long
)

@Serializable
data class PrepareResume(
    val resume_position_ms: Long?,
    val saved_position_ms: Long?,
    val playback_speed: Double?
)
