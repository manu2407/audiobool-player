package com.shrovia.player.repository

import com.shrovia.player.model.BookSummary
import com.shrovia.player.model.Chapter
import com.shrovia.player.model.LibraryFolder
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

@Serializable
data class ScanStatus(
    val isScanning: Boolean = false,
    val progress: Float = 0f,
    val scannedCount: Int = 0,
    val totalCount: Int = 0,
    val currentPath: String? = null,
    val errorMessage: String? = null
)

interface LibraryRepository {
    val books: StateFlow<List<BookSummary>>
    val scanStatus: StateFlow<ScanStatus>
    
    suspend fun fetchBooks()
    suspend fun searchBooks(
        query: String?,
        sort: String,
        desc: Boolean,
        limit: Long,
        offset: Long
    ): List<BookSummary>
    suspend fun fetchChapters(bookId: String): List<Chapter>
    suspend fun scanFolder(folderPath: String, cacheDir: String)
    suspend fun getSelectedFolder(): LibraryFolder?
    suspend fun setSelectedFolder(folder: LibraryFolder)
    fun dispose()
}
