package com.audiobool.player.model

import kotlinx.serialization.Serializable

@Serializable
data class Bookmark(
    val id: Long,
    val book_id: String,
    val position_ms: Long,
    val note: String? = null,
    val created_at: Long,
    val updated_at: Long
)
