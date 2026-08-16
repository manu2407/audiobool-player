package com.audiobool.player.model

import kotlinx.serialization.Serializable

@Serializable
data class LibraryWatchEvent(
    val changed_paths: List<String> = emptyList(),
    val added_count: Int = 0,
    val removed_count: Int = 0,
    val duplicate_count: Int = 0,
    val failure_count: Int = 0,
    val error: String? = null
)
