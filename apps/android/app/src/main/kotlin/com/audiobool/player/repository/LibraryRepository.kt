package com.audiobool.player.repository

import com.audiobool.player.model.BookSummary
import com.audiobool.player.model.Chapter
import com.audiobool.player.model.LibraryFolder
import kotlinx.coroutines.flow.StateFlow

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
    suspend fun fetchChapters(bookId: String): List<Chapter>
    suspend fun scanFolder(folderPath: String, cacheDir: String)
    suspend fun getSelectedFolder(): LibraryFolder?
    suspend fun setSelectedFolder(folder: LibraryFolder)
    fun dispose()
}
