package com.book.player.ui.library

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.book.player.model.BookSummary
import com.book.player.playback.PlaybackPrepCache
import com.book.player.repository.AudioboolRepository
import com.book.player.util.StoragePathResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Human-readable file size helper per Storage P1 spec:
 * <1 GB as "X MB" (rounded, no decimal), else "Y.Z GB" with 1 decimal.
 * Uses 1024-based units. Shared with LibraryScreen via same package.
 */
internal fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val gb = 1024L * 1024L * 1024L
    val mb = 1024L * 1024L
    return if (bytes >= gb) {
        val value = bytes.toDouble() / gb
        String.format(java.util.Locale.US, "%.1f GB", value)
    } else {
        val value = bytes.toDouble() / mb
        val rounded = kotlin.math.round(value).toLong().coerceAtLeast(1L)
        "$rounded MB"
    }
}

@OptIn(FlowPreview::class)
class LibraryViewModel(
    private val repository: AudioboolRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    // Storage P1: sort-by-size state (separate from SortOption enum to avoid touching
    // LibraryUiState.kt which is off-limits; defaults to false so existing callers unchanged)
    private val _isSizeSort = MutableStateFlow(false)
    val isSizeSort: StateFlow<Boolean> = _isSizeSort.asStateFlow()

    // Storage P1: total library size computation — sum of BookSummary.file_size
    // Exposed as StateFlow<Long> for header "X books • Y GB total".
    val totalLibrarySizeBytes: StateFlow<Long> = repository.books
        .map { books -> books.sumOf { it.file_size } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    init {
        // Filter/sort only react to books or real filter changes — scan-progress
        // ticks no longer trigger redundant re-filtering on every emission.
        // Added isSizeSort to support Storage P1 "Size" sort descending by file_size.
        val filteredBooksFlow = combine(
            repository.books,
            _uiState.map { it.searchQuery }.distinctUntilChanged(),
            _uiState.map { it.sortOption }.distinctUntilChanged(),
            _uiState.map { it.category }.distinctUntilChanged(),
            _isSizeSort
        ) { books, query, sort, category, isSizeSort ->
            filterAndSortBooks(books, query, sort, category, isSizeSort)
        }.distinctUntilChanged()

        viewModelScope.launch {
            combine(repository.books, filteredBooksFlow, repository.scanStatus) { books, filtered, scanStatus ->
                Triple(books, filtered, scanStatus)
            }.collect { (books, filtered, scanStatus) ->
                _uiState.update { it.copy(books = books, filteredBooks = filtered, scanStatus = scanStatus) }
            }
        }
        
        // Warm the playback-prep cache for upcoming books so first taps are instant.
        viewModelScope.launch {
            filteredBooksFlow
                .debounce(300)
                .collect { books ->
                    books.take(30).forEach { book ->
                        if (PlaybackPrepCache.get(book.book_id) == null) {
                            repository.preparePlayback(
                                book.book_id,
                                PlaybackPrepCache.REWIND_KEY,
                                PlaybackPrepCache.DEFAULT_REWIND_MS
                            )?.let { PlaybackPrepCache.put(book.book_id, it) }
                        }
                    }
                }
        }

        // Restore view mode from settings
        viewModelScope.launch {
            val savedMode = repository.getSetting("library_view_mode")
            if (savedMode != null) {
                try {
                    _uiState.update { it.copy(viewMode = LibraryViewMode.valueOf(savedMode)) }
                } catch (e: Exception) { }
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun onSortOptionChanged(sort: SortOption) {
        // Preserve existing sort; clearing size-sort when a regular option is picked.
        _isSizeSort.value = false
        _uiState.update { it.copy(sortOption = sort) }
    }

    /**
     * Storage P1: select Size sort — descending by file_size.
     * Kept as separate method with default-free signature; UI calls this for "Size".
     * Add params with defaults in callers keeps MainActivity compatible.
     */
    fun onSizeSortSelected() {
        _isSizeSort.value = true
    }

    fun onCategoryChanged(category: LibraryCategory) {
        _uiState.update { it.copy(category = category) }
    }

    fun onViewModeChanged(mode: LibraryViewMode) {
        _uiState.update { it.copy(viewMode = mode) }
        viewModelScope.launch {
            repository.setSetting("library_view_mode", mode.name)
        }
    }

    fun refreshBooks() {
        viewModelScope.launch {
            repository.fetchBooks()
        }
    }

    fun onFolderSelected(path: String) {
        viewModelScope.launch {
            repository.setSelectedFolder(com.book.player.model.LibraryFolder(path, System.currentTimeMillis()))
            repository.fetchBooks()
        }
    }

    private fun filterAndSortBooks(
        books: List<BookSummary>,
        query: String,
        sort: SortOption,
        category: LibraryCategory,
        isSizeSort: Boolean = false
    ): List<BookSummary> {
        return books
            .asSequence()
            .filter { book ->
                val matchesQuery = if (query.isBlank()) true else {
                    book.title.contains(query, ignoreCase = true) ||
                    (book.author?.contains(query, ignoreCase = true) == true)
                }
                
                val matchesCategory = when (category) {
                    LibraryCategory.All -> true
                    LibraryCategory.InProgress -> {
                        // Logic for in progress (pos > 0 && pos < duration)
                        // This might need resume info from repository if not in BookSummary
                        // For now just return true or implement simple logic if last_played_at is present
                        book.last_played_at != null
                    }
                    LibraryCategory.Finished -> false // Need progress info
                    LibraryCategory.Favorites -> false // Need favorites info
                }
                
                matchesQuery && matchesCategory
            }
            .sortedWith(
                if (isSizeSort) {
                    // Storage P1: Size sort descending by file_size
                    compareByDescending { it.file_size }
                } else when (sort) {
                    SortOption.RecentlyAdded -> compareByDescending { it.added_at }
                    SortOption.Title -> compareBy { it.title }
                    SortOption.Author -> compareBy { it.author ?: "" }
                    SortOption.Duration -> compareByDescending { it.duration_ms }
                }
            )
            .toList()
    }

    suspend fun deleteBook(context: Context, book: BookSummary): Boolean {
        return withContext(Dispatchers.IO) {
            var success = false
            try {
                val file = File(book.file_path)
                if (file.exists()) {
                    success = file.delete()
                }
            } catch (_: Throwable) {}

            if (!success) {
                try {
                    val treeUriStr = repository.getSetting("library_tree_uri")
                    if (treeUriStr != null) {
                        val treeUri = Uri.parse(treeUriStr)
                        val root = StoragePathResolver.resolveTreeUri(context, treeUri)
                        if (root != null && book.file_path.startsWith(root)) {
                            val rel = book.file_path.removePrefix(root).trimStart('/')
                            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, "$rootDocId/$rel")
                            success = DocumentsContract.deleteDocument(context.contentResolver, docUri)
                        }
                    }
                } catch (_: Throwable) {}
            }
            if (success) {
                repository.fetchBooks()
            }
            success
        }
    }
}
