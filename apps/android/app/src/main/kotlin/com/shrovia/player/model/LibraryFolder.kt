package com.shrovia.player.model

import kotlinx.serialization.Serializable

@Serializable
data class LibraryFolder(
    val path: String,
    val last_scan_at: Long
)
