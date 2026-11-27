package com.shrovia.player.playback

import com.shrovia.player.model.PrepareResume
import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory snapshot of fused playback-prep results (resume point + speed).
 * Entries are invalidated whenever a book's persisted state changes, so a
 * hit always reflects the latest saved position. Prefetched by the library
 * screen so the first tap is already warm.
 */
object PlaybackPrepCache {
    const val REWIND_KEY = "rewind_ms"
    const val DEFAULT_REWIND_MS = 15000L

    private const val MAX_ENTRIES = 64
    private val map = ConcurrentHashMap<String, PrepareResume>()

    fun get(bookId: String): PrepareResume? = map[bookId]

    fun put(bookId: String, value: PrepareResume) {
        if (map.size >= MAX_ENTRIES) map.clear()
        map[bookId] = value
    }

    fun invalidate(bookId: String) {
        map.remove(bookId)
    }
}
