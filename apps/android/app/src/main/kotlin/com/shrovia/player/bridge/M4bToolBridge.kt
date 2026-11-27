package com.shrovia.player.bridge

import dev.m4btool.M4bTool
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class M4bChapterInfo(
    val index: Int = 0,
    val start_ms: Long = 0,
    val end_ms: Long = 0,
    val name: String? = null
)

@Serializable
data class M4bBookInfo(
    val title: String? = null,
    val author: String? = null,
    val narrator: String? = null,
    val series: String? = null,
    val publisher: String? = null,
    val genre: String? = null,
    val year: String? = null,
    val description: String? = null,
    val cover_mime: String? = null,
    val cover_size: Long? = null,
    val chapter_count: Int = 0,
    val audio_tracks: Int = 0,
    val bytes: Long = 0,
    val has_cover: Boolean = false,
    val duration_ms: Long? = null,
    val audio_codec: String? = null,
    val audio_sample_rate: Long? = null,
    val audio_channels: Long? = null,
    val audio_bitrate: Long? = null,
    val chapters: List<M4bChapterInfo> = emptyList()
)

@Serializable
data class M4bError(
    val ok: Boolean = false,
    val error: String? = null,
    val tag: String? = null,
    val reason: String? = null,
    val fix: String? = null
)

@Serializable
data class M4bResult(
    val ok: Boolean = false,
    val bytes: Long = 0
)

object M4bToolBridge {
    val isAvailable: Boolean
        get() = M4bTool.isLoaded

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    fun inspect(path: String): M4bBookInfo? {
        if (!isAvailable) return null
        return try {
            val raw = M4bTool.inspect(path)
            val result = json.decodeFromString<M4bBookInfo>(raw)
            result.takeIf { it.title != null || it.bytes > 0 }
        } catch (t: Throwable) {
            null
        }
    }

    fun inspectError(path: String): M4bError? {
        if (!isAvailable) {
            return M4bError(
                ok = false,
                reason = "M4B repair engine is only available on ARM64 devices. Current architecture is not supported.",
                fix = "Please use an ARM64 Android device for M4B repair."
            )
        }
        return try {
            val raw = M4bTool.inspect(path)
            json.decodeFromString<M4bError>(raw)
        } catch (t: Throwable) {
            M4bError(ok = false, reason = "Failed to inspect file: ${t.localizedMessage}")
        }
    }

    fun fix(input: String, output: String): Result<M4bBookInfo> {
        if (!isAvailable) {
            return Result.failure(UnsupportedOperationException("M4B Repair tool is not available on this CPU architecture."))
        }
        return try {
            val raw = M4bTool.fix(input, output)
            val result = json.decodeFromString<M4bBookInfo>(raw)
            if (result.title != null || result.bytes > 0) {
                Result.success(result)
            } else {
                Result.failure(IllegalStateException("Repair failed: unexpected engine response"))
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    fun fixError(input: String, output: String): M4bError? {
        if (!isAvailable) {
            return M4bError(
                ok = false,
                reason = "M4B repair engine is only available on ARM64 devices.",
                fix = "Please use an ARM64 Android device."
            )
        }
        return try {
            val raw = M4bTool.fix(input, output)
            json.decodeFromString<M4bError>(raw)
        } catch (t: Throwable) {
            null
        }
    }

    fun extractCover(input: String, output: String): Boolean {
        if (!isAvailable) return false
        return try {
            val raw = M4bTool.extractCover(input, output)
            json.decodeFromString<M4bResult>(raw).ok
        } catch (t: Throwable) {
            false
        }
    }
}