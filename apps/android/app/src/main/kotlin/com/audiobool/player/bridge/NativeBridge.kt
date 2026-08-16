package com.audiobool.player.bridge

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class JsonResponse<T>(
    val ok: Boolean,
    val data: T? = null,
    val error: String? = null
)

object NativeBridge {
    init {
        System.loadLibrary("audiobool_jni")
    }

    private val json = Json { 
        ignoreUnknownKeys = true 
        coerceInputValues = true
    }

    external fun openLibraryStore(path: String): String

    // Add more external functions here as implemented in Rust
}
