package com.shrovia.player.repository

import com.shrovia.player.model.Bookmark
import com.shrovia.player.model.PlaybackState

interface PlaybackStore {
    suspend fun savePlaybackState(bookId: String, positionMs: Long, durationMs: Long)
    suspend fun fetchBookmarks(bookId: String): List<Bookmark>
    suspend fun addBookmark(bookId: String, positionMs: Long, note: String?): Long
    suspend fun deleteBookmark(id: Long)
    suspend fun savePlaybackSpeed(bookId: String, speed: Double)
    suspend fun getPlaybackSpeed(bookId: String): Double
    suspend fun getSetting(key: String): String?
    suspend fun getAllSettings(): Map<String, String> = emptyMap()
    suspend fun setSetting(key: String, value: String)
}
