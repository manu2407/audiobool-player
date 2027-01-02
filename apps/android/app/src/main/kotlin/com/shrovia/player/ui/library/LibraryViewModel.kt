package com.shrovia.player.ui.library

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shrovia.player.model.BookSummary
import com.shrovia.player.playback.PlaybackPrepCache
import com.shrovia.player.repository.SettingsKeys
import com.shrovia.player.repository.ShroviaRepository
import com.shrovia.player.util.StoragePathResolver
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

/** Playing into the last 2 seconds of a book counts as finished. */
internal const val FINISHED_TAIL_MS = 2_000L

/** Fraction listened in 0..1, or null when position/duration is unknown. */
internal fun bookProgress(book: BookSummary): Float? {
    val position = book.resume_position_ms ?: return null
    if (book.duration_ms <= 0L) return null
    return (position.toFloat() / book.duration_ms).coerceIn(0f, 1f)
}

/** Finished = saved position within the last 2 seconds of the book. */
internal fun isFinished(book: BookSummary): Boolean {
    val position = book.resume_position_ms ?: return false
    if (book.duration_ms <= 0L) return false
    return position >= book.duration_ms - FINISHED_TAIL_MS
}

internal fun matchesCategory(
    book: BookSummary,
    category: LibraryCategory,
    downloadedIds: Set<String> = emptySet()
): Boolean =
    when (category) {
        LibraryCategory.All -> true
        LibraryCategory.Local -> !com.shrovia.player.kestrel.KestrelPlugin.isStreamingUri(book.file_path) ||
            book.book_id in downloadedIds
        LibraryCategory.Streaming -> com.shrovia.player.kestrel.KestrelPlugin.isStreamingUri(book.file_path)
        // Started but not finished: excludes completed books so the two
        // shelves never show the same title.
        LibraryCategory.InProgress -> book.last_played_at != null && !isFinished(book)
        LibraryCategory.Finished -> isFinished(book)
        LibraryCategory.Favorites -> book.is_favorite
    }

/** SQL sort column + direction per UI sort option. */
internal fun SortOption.toSql(): Pair<String, Boolean> = when (this) {
    SortOption.SeriesOrder -> "title" to false
    SortOption.RecentlyAdded -> "added_at" to true
    SortOption.Title -> "title" to false
    SortOption.Author -> "author" to false
    SortOption.Duration -> "duration_ms" to true
    SortOption.Size -> "file_size" to true
}

/**
 * Loading-shimmer gate for the Library.
 *
 * True only while the first SQL listing is still in flight (the collector has
 * not emitted yet — the ViewModel starts with `isLoading = true` to cover
 * that window) or while a scan is running against an empty library. False in
 * every other case — in particular once books exist, so a manual refresh
 * never shimmers over content.
 */
internal fun computeIsLibraryLoading(booksEmpty: Boolean, isScanning: Boolean): Boolean =
    booksEmpty && isScanning

@OptIn(FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    private val repository: ShroviaRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(LibraryUiState(isLoading = true))
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    val downloadedBookIds: StateFlow<Set<String>> = repository.downloadedBookIds

    // Bumped whenever the listing must re-query even though the query, sort
    // and book list are unchanged (favorite toggles, deletes, manual refresh).
    private val refreshTick = MutableStateFlow(0)

    // Storage P1: total library size computation — sum of BookSummary.file_size
    // Exposed as StateFlow<Long> for header "X books • Y GB total".
    val totalLibrarySizeBytes: StateFlow<Long> = repository.books
        .map { books -> books.sumOf { it.file_size } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    init {
        viewModelScope.launch {
            val savedTab = repository.getSetting("default_library_tab")
            val initialCat = when (savedTab) {
                "Local" -> LibraryCategory.Local
                "Streaming", "Stream" -> LibraryCategory.Streaming
                "Favorites" -> LibraryCategory.Favorites
                "InProgress" -> LibraryCategory.InProgress
                "Finished" -> LibraryCategory.Finished
                else -> LibraryCategory.All
            }
            if (initialCat != LibraryCategory.All) {
                _uiState.update { it.copy(category = initialCat) }
            }
        }

        // Text search + sort run in SQL (debounced so fast typing issues one
        // query); category stays a cheap in-memory filter on the result.
        // libraryRevision only ticks on catalog mutations (scan, import, delete,
        // Kestrel sync), never on playback position saves.
        val searchedFlow = combine(
            _uiState.map { it.searchQuery }.distinctUntilChanged().debounce(180),
            _uiState.map { it.sortOption }.distinctUntilChanged(),
            refreshTick,
            repository.libraryRevision
        ) { query, sort, _, _ -> query to sort }
            .flatMapLatest { (query, sort) ->
                flow {
                    val (column, desc) = sort.toSql()
                    val trimmed = query.trim()
                    if (trimmed.isEmpty()) {
                        emit(repository.searchBooks(null, column, desc, 1000L, 0L))
                    } else {
                        val sqlResults = repository.searchBooks(trimmed, column, desc, 1000L, 0L)
                        if (sqlResults.isNotEmpty()) {
                            emit(sqlResults)
                        } else {
                            // Instant in-memory fallback matching title, author, narrator or file path
                            val needle = trimmed.lowercase()
                            val fallback = repository.books.value.filter { book ->
                                book.title.lowercase().contains(needle) ||
                                (book.author?.lowercase()?.contains(needle) == true) ||
                                (book.narrator?.lowercase()?.contains(needle) == true) ||
                                book.file_path.lowercase().contains(needle)
                            }
                            emit(fallback)
                        }
                    }
                }
            }

        viewModelScope.launch {
            combine(
                combine(repository.books, repository.downloadedBookIds) { books, downloadedIds ->
                    books to downloadedIds
                },
                searchedFlow,
                _uiState.map { it.category }.distinctUntilChanged(),
                _uiState.map { it.searchQuery }.distinctUntilChanged(),
                repository.scanStatus
            ) { (books, downloadedIds), searched, category, query, scanStatus ->
                val filtered = searched.filter { book ->
                    // When actively searching by text, show all library matches; otherwise filter by selected category
                    if (query.isNotBlank()) true else matchesCategory(book, category, downloadedIds)
                }
                val sorted = if (_uiState.value.sortOption == SortOption.SeriesOrder) {
                    filtered.sortedWith(
                        compareBy<BookSummary>(
                            { it.series?.trim()?.lowercase() ?: "\uffff" },
                            { it.series_position ?: Double.MAX_VALUE },
                            { it.title.lowercase() }
                        )
                    )
                } else {
                    filtered
                }
                Triple(books, sorted, scanStatus)
            }.collect { (books, filtered, scanStatus) ->
                // Loading covers the first listing (initial state is true until
                // this first emission) and scans against an empty library.
                // Once books exist this is always false, so refreshes never
                // shimmer over content.
                val loading = computeIsLibraryLoading(books.isEmpty(), scanStatus.isScanning)
                _uiState.update {
                    it.copy(books = books, filteredBooks = filtered, scanStatus = scanStatus, isLoading = loading)
                }
            }
        }

        // Warm the playback-prep cache for upcoming books so first taps are instant.
        viewModelScope.launch {
            uiState
                .map { state -> state.filteredBooks.take(30).map { it.book_id } }
                .distinctUntilChanged()
                .debounce(300)
                .collect { bookIds ->
                    bookIds.forEach { bookId ->
                        if (PlaybackPrepCache.get(bookId) == null) {
                            repository.preparePlayback(
                                bookId,
                                PlaybackPrepCache.REWIND_KEY,
                                PlaybackPrepCache.DEFAULT_REWIND_MS
                            )?.let { PlaybackPrepCache.put(bookId, it) }
                        }
                    }
                }
        }

        // Restore view mode from settings
        viewModelScope.launch {
            val savedMode = repository.getSetting(SettingsKeys.LIBRARY_VIEW_MODE)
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
        _uiState.update { it.copy(sortOption = sort) }
    }

    fun onCategoryChanged(category: LibraryCategory) {
        _uiState.update { it.copy(category = category) }
    }

    fun onViewModeChanged(mode: LibraryViewMode) {
        _uiState.update { it.copy(viewMode = mode) }
        viewModelScope.launch {
            repository.setSetting(SettingsKeys.LIBRARY_VIEW_MODE, mode.name)
        }
    }

    fun refreshBooks() {
        refreshTick.value += 1
        viewModelScope.launch {
            repository.fetchBooks()
        }
    }

    fun setFavorite(bookId: String, favorite: Boolean) {
        viewModelScope.launch {
            repository.setFavorite(bookId, favorite)
            refreshBooks()
        }
    }

    fun setFinished(book: BookSummary, finished: Boolean) {
        viewModelScope.launch {
            val targetPos = if (finished && book.duration_ms > 0L) book.duration_ms else 0L
            repository.savePlaybackState(book.book_id, targetPos, book.duration_ms)
            refreshBooks()
        }
    }

    suspend fun fetchBookDetails(bookId: String): BookSummary? =
        repository.fetchBookDetails(bookId)

    fun onFolderSelected(path: String) {
        viewModelScope.launch {
            repository.setSelectedFolder(com.shrovia.player.model.LibraryFolder(path, System.currentTimeMillis()))
            refreshBooks()
        }
    }

    suspend fun deleteBook(context: Context, book: BookSummary): Boolean {
        return withContext(Dispatchers.IO) {
            // Attempt 1: direct delete. Works for app-private storage and on
            // old platforms; on modern scoped storage the shared Download
            // folder is not directly writable, so fall through to SAF.
            try {
                val file = File(book.file_path)
                if (file.exists() && file.delete()) {
                    Log.i(TAG_DELETE, "direct delete ok: ${book.file_path}")
                    repository.fetchBooks()
                    return@withContext true
                }
            } catch (e: Throwable) {
                Log.w(TAG_DELETE, "direct delete threw for ${book.file_path}", e)
            }

            // Attempt 2+3: Storage Access Framework via the persisted tree
            // grant from the folder picker (MainActivity stores it as
            // `library_tree_uri`). Every failure is logged — a silent false
            // here once stranded a finished test book on disk.
            try {
                val treeUriStr = repository.getSetting("library_tree_uri")
                if (treeUriStr.isNullOrBlank()) {
                    Log.w(TAG_DELETE, "no library_tree_uri grant stored")
                    return@withContext false
                }
                val treeUri = Uri.parse(treeUriStr)
                val held = context.contentResolver.persistedUriPermissions
                    .firstOrNull { it.uri == treeUri }
                Log.i(TAG_DELETE, "grant read=${held?.isReadPermission} write=${held?.isWritePermission} uri=$treeUriStr")
                val root = StoragePathResolver.resolveTreeUri(context, treeUri)
                if (root == null || !book.file_path.startsWith(root)) {
                    Log.w(TAG_DELETE, "path outside granted tree root=$root path=${book.file_path}")
                    return@withContext false
                }
                val rel = book.file_path.removePrefix(root).trimStart('/')
                if (rel.isBlank()) {
                    Log.w(TAG_DELETE, "refusing to delete the tree root itself")
                    return@withContext false
                }
                // 2: cheap path — document id is tree id + relative path.
                try {
                    val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, "$rootDocId/$rel")
                    if (DocumentsContract.deleteDocument(context.contentResolver, docUri)) {
                        Log.i(TAG_DELETE, "SAF direct delete ok: $rel")
                        repository.fetchBooks()
                        return@withContext true
                    }
                } catch (e: Throwable) {
                    Log.w(TAG_DELETE, "SAF direct delete threw for rel=$rel", e)
                }
                // 3: traversal fallback — walk children segment by segment so
                // provider-specific id encoding can't break the lookup.
                try {
                    val docUri = findDocumentBySegments(context.contentResolver, treeUri, rel)
                    if (docUri != null && DocumentsContract.deleteDocument(context.contentResolver, docUri)) {
                        Log.i(TAG_DELETE, "SAF traversal delete ok: $rel")
                        repository.fetchBooks()
                        return@withContext true
                    }
                    Log.w(TAG_DELETE, "SAF traversal found nothing for rel=$rel")
                } catch (e: Throwable) {
                    Log.w(TAG_DELETE, "SAF traversal delete threw for rel=$rel", e)
                }
            } catch (e: Throwable) {
                Log.w(TAG_DELETE, "SAF delete threw for ${book.file_path}", e)
            }
            false
        }
    }

    companion object {
        private const val TAG_DELETE = "ShroviaDelete"
    }
}

/**
 * Resolves [relativePath] (e.g. `Author/Book/file.m4b`) under SAF [treeUri]
 * by listing children at each level and matching display names.
 *
 * Returns the document Uri, or null when any segment is missing. Never throws
 * for missing files — only for resolver failures, which callers log.
 */
private fun findDocumentBySegments(
    resolver: ContentResolver,
    treeUri: Uri,
    relativePath: String
): Uri? {
    val segments = relativePath.split('/').filter { it.isNotEmpty() }
    if (segments.isEmpty()) return null
    var childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
        treeUri, DocumentsContract.getTreeDocumentId(treeUri)
    )
    var found: Uri? = null
    for ((index, segment) in segments.withIndex()) {
        found = null
        resolver.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME
            ),
            null, null, null
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            while (cursor.moveToNext()) {
                if (cursor.getString(nameCol) == segment) {
                    found = DocumentsContract.buildDocumentUriUsingTree(treeUri, cursor.getString(idCol))
                    break
                }
            }
        }
        val current = found ?: return null
        if (index < segments.lastIndex) {
            childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                treeUri, DocumentsContract.getDocumentId(current)
            )
        }
    }
    return found
}
