package com.audiobool.player.model

import kotlinx.serialization.Serializable

@Serializable
data class Chapter(
    val chapter_id: String,
    val book_id: String,
    val title: String,
    val start_ms: Long,
    val end_ms: Long,
    val chapter_index: Int
)
