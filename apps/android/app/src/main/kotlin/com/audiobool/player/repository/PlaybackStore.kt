package com.audiobool.player.repository

import com.audiobool.player.model.Bookmark
import com.audiobool.player.model.PlaybackState

interface PlaybackStore {
    suspend fun savePlaybackState(bookId: String, positionMs: Long, durationMs: Long)
    suspend fun fetchBookmarks(bookId: String): List<Bookmark>
    suspend fun addBookmark(bookId: String, positionMs: Long, note: String?): Long
    suspend fun deleteBookmark(id: Long)
    suspend fun savePlaybackSpeed(bookId: String, speed: Double)
    suspend fun getPlaybackSpeed(bookId: String): Double
    suspend fun getSetting(key: String): String?
    suspend fun setSetting(key: String, value: String)
}
