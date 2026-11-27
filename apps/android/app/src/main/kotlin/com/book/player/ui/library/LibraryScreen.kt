package com.book.player.ui.library

import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor

import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.book.player.model.BookSummary
import com.book.player.playback.PlayerController
import com.book.player.ui.components.BookPlayerBackground
import com.book.player.ui.components.GlassCard
import com.book.player.ui.components.SegmentItem
import com.book.player.ui.components.TactileSegmentedPillRow
import com.book.player.ui.components.TactileSegmentedToggle
import androidx.compose.ui.draw.shadow
import com.book.player.ui.library.components.BookCover
import com.book.player.ui.library.components.BookDetailsSheet
import com.book.player.ui.library.components.LibraryPullToRefresh
import com.book.player.ui.library.components.LibraryShimmer
import com.book.player.ui.theme.BookPlayerTheme
import com.book.player.util.StoragePathResolver
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onBookClick: (com.book.player.model.BookSummary) -> Unit,
    onPlayClick: (com.book.player.model.BookSummary) -> Unit,
    onFolderClick: () -> Unit,
    showWhyProCard: Boolean = false,
    onWhyProClick: () -> Unit = {},
    isPro: Boolean = true,
    onProClick: () -> Unit = {},
    // Optional completion controller — when provided, shows "Finished — free X MB?" snackbar.
    // Defaults to null so existing MainActivity call site keeps compiling without edit.
    playerController: PlayerController? = null,
    // P0: previously dead affordances — "See All" jumped nowhere and the
    // profile icon was not clickable. Defaults keep other callers compiling.
    onSeeAll: () -> Unit = {},
    onProfileClick: () -> Unit = {},
    downloadManager: com.book.player.download.BookDownloadManager? = null
) {
    val uiState by viewModel.uiState.collectAsState()
    val totalBytes by viewModel.totalLibrarySizeBytes.collectAsState()
    val downloadedBookIds by viewModel.downloadedBookIds.collectAsState()
    val downloadStates by downloadManager?.downloadStates?.collectAsState()
        ?: remember { mutableStateOf(emptyMap()) }
    // UI-only gating: single folder free, multi-folder is Pro. We infer existing
    // folder via viewModel state (books present). No repo change; this stays in UI.
    val hasLibraryFolder = uiState.books.isNotEmpty()
    val isAddGated = !isPro && hasLibraryFolder
    val effectiveFolderClick = if (isAddGated) onProClick else onFolderClick

    // Delete book handling — SAF document delete + confirm (features.md Storage P1)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingDelete by remember { mutableStateOf<BookSummary?>(null) }
    // Per-book overflow "Details" sheet (Grid + List menus).
    var detailsBook by remember { mutableStateOf<BookSummary?>(null) }

    // Completion detection snackbar: observe PlayerController.completedBook (one-shot per book)
    val completedBook by playerController?.completedBook?.collectAsState() ?: remember { mutableStateOf<BookSummary?>(null) }
    LaunchedEffect(completedBook) {
        val book = completedBook ?: return@LaunchedEffect
        val sizeMb = book.file_size / (1024 * 1024)
        // Show "Finished — free 940 MB?" prompt with Delete/Cancel actions
        val result = snackbarHostState.showSnackbar(
            message = "Finished — free $sizeMb MB?",
            actionLabel = "Delete",
            withDismissAction = true,
            duration = SnackbarDuration.Long
        )
        if (result == SnackbarResult.ActionPerformed) {
            pendingDelete = book
        }
        playerController?.consumeCompleted()
    }

    // Delete confirm dialog — "Delete 'Title'? This removes the file."
    pendingDelete?.let { book ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = {
                Text(
                    text = "Delete '${book.title}'?",
                    style = MaterialTheme.typography.titleMedium,
                    color = BookPlayerTheme.colors.textPrimary
                )
            },
            text = {
                Text(
                    text = "This removes the file. This cannot be undone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = BookPlayerTheme.colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val toDelete = book
                        pendingDelete = null
                        scope.launch {
                            val deleted = viewModel.deleteBook(context, toDelete)
                            viewModel.refreshBooks()
                            if (deleted) {
                                snackbarHostState.showSnackbar("Deleted '${toDelete.title}'")
                            } else {
                                snackbarHostState.showSnackbar("Couldn't delete '${toDelete.title}'")
                            }
                        }
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel", color = BookPlayerTheme.colors.textSecondary)
                }
            },
            containerColor = BookPlayerTheme.colors.bgElevated,
            titleContentColor = BookPlayerTheme.colors.textPrimary,
            textContentColor = BookPlayerTheme.colors.textSecondary
        )
    }

    // Per-book details sheet — null-safe rows, dismissed on tap-outside/back.
    detailsBook?.let { book ->
        val bookDownloadState = downloadStates[book.book_id]
            ?: com.book.player.download.DownloadState.Idle
        val isBookDownloaded = book.book_id in downloadedBookIds ||
            (downloadManager?.isBookDownloaded(book.book_id) == true)
        BookDetailsSheet(
            book = book,
            onDismiss = { detailsBook = null },
            downloadState = bookDownloadState,
            isDownloaded = isBookDownloaded,
            onDownloadClick = downloadManager?.let { mgr -> { mgr.downloadBook(book) } },
            onCancelDownloadClick = downloadManager?.let { mgr -> { mgr.cancelDownload(book.book_id) } },
            onRemoveDownloadClick = downloadManager?.let { mgr -> { mgr.removeDownload(book) } },
            loadBookDetails = { viewModel.fetchBookDetails(it) }
        )
    }

    BookPlayerBackground {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                LibraryHeader(
                    searchQuery = uiState.searchQuery,
                    onSearchQueryChanged = viewModel::onSearchQueryChanged,
                    onFolderClick = effectiveFolderClick,
                    onProfileClick = onProfileClick,
                    isAddGated = isAddGated,
                    bookCount = uiState.books.size,
                    filteredCount = uiState.filteredBooks.size,
                    isFiltering = uiState.searchQuery.isNotBlank() || uiState.category != LibraryCategory.All,
                    totalBytes = totalBytes
                )

                CategoryFilterChips(
                    currentCategory = uiState.category,
                    onCategoryChanged = viewModel::onCategoryChanged
                )

                if (showWhyProCard) {
                    WhyProPromoCard(
                        onClick = onWhyProClick,
                        modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)
                    )
                    Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.small))
                }

                // Pro gating: second folder — inline hint near Library Management section.
                // Kept separate from WhyProPromoCard above; uses BookPlayerTheme tokens.
                if (isAddGated) {
                    MultiFolderProGateCard(
                        onProClick = onProClick,
                        modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)
                    )
                    Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.medium))
                }

                val scanStatus = uiState.scanStatus
                if (scanStatus.isScanning || scanStatus.errorMessage != null) {
                    ScanProgressBanner(scanStatus)
                }

                Box(modifier = Modifier.weight(1f)) {
                    when {
                        uiState.isLoading && uiState.books.isEmpty() -> {
                            // First listing in flight / scan on empty library:
                            // shimmer placeholders instead of content or empty art.
                            LibraryShimmer(viewMode = uiState.viewMode)
                        }
                        uiState.books.isEmpty() -> {
                            EmptyLibraryView(onFolderClick = effectiveFolderClick, isAddGated = isAddGated, onProClick = onProClick)
                        }
                        else -> {
                            LibraryPullToRefresh(
                                isRefreshing = scanStatus.isScanning,
                                onRefresh = viewModel::refreshBooks
                            ) {
                                LibraryContent(
                                    books = uiState.books,
                                    filteredBooks = uiState.filteredBooks,
                                    viewMode = uiState.viewMode,
                                    onViewModeChanged = viewModel::onViewModeChanged,
                                    currentSort = uiState.sortOption,
                                    onSortOptionChanged = viewModel::onSortOptionChanged,
                                    onBookClick = onBookClick,
                                    onPlayClick = onPlayClick,
                                    onDeleteClick = { pendingDelete = it },
                                    onDetailsClick = { detailsBook = it },
                                    onFavoriteClick = { book ->
                                        scope.launch {
                                            viewModel.setFavorite(book.book_id, !book.is_favorite)
                                        }
                                    },
                                    searchQuery = uiState.searchQuery,
                                    category = uiState.category,
                                    onClearSearch = { viewModel.onSearchQueryChanged("") },
                                    onSeeAll = onSeeAll,
                                    downloadedBookIds = downloadedBookIds
                                )
                            }
                        }
                    }
                }
            }
            // Completion + delete feedback snackbar anchored above nav
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 72.dp, start = 16.dp, end = 16.dp)
            )
        }
    }
}

@Composable
private fun MultiFolderProGateCard(
    onProClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(BookPlayerTheme.shapes.card),
        color = BookPlayerTheme.colors.bgCard,
        border = BorderStroke(1.dp, BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = BookPlayerTheme.spacing.large,
                    vertical = BookPlayerTheme.spacing.medium
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.accentSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.medium))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Multi-folder is Pro — 1 folder free",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = BookPlayerTheme.colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Add unlimited libraries with Pro",
                    style = MaterialTheme.typography.labelSmall,
                    color = BookPlayerTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.small))
            Button(
                onClick = onProClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = BookPlayerTheme.colors.accentSecondary,
                    contentColor = BookPlayerTheme.colors.onAccentSecondary
                ),
                shape = RoundedCornerShape(BookPlayerTheme.shapes.pill),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "See Pro",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun WhyProPromoCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
        shape = RoundedCornerShape(BookPlayerTheme.shapes.card),
        color = BookPlayerTheme.colors.bgCard,
        border = BorderStroke(1.dp, BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = BookPlayerTheme.spacing.large,
                    vertical = BookPlayerTheme.spacing.medium
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.accentPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.medium))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Why Pro?",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = BookPlayerTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Buy once, own forever \u00b7 No ads \u00b7 v1.x updates \u00b7 Funds development",
                    style = MaterialTheme.typography.labelSmall,
                    color = BookPlayerTheme.colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.small))
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = BookPlayerTheme.colors.textMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun LibraryHeader(
    searchQuery: String,
    onSearchQueryChanged: (String) -> Unit,
    onFolderClick: () -> Unit,
    onProfileClick: () -> Unit = {},
    isAddGated: Boolean = false,
    bookCount: Int = 0,
    filteredCount: Int = 0,
    isFiltering: Boolean = false,
    totalBytes: Long = 0L
) {
    var isSearchExpanded by rememberSaveable { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(isSearchExpanded) {
        if (isSearchExpanded) {
            focusRequester.requestFocus()
        }
    }

    Column(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
        Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.medium))

        if (isSearchExpanded || searchQuery.isNotEmpty()) {
            // Expanded search mode spanning the top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        isSearchExpanded = false
                        onSearchQueryChanged("")
                    },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ArrowBack,
                        contentDescription = "Close search",
                        tint = BookPlayerTheme.colors.textPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                BasicTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChanged,
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .focusRequester(focusRequester),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = BookPlayerTheme.colors.textPrimary
                    ),
                    singleLine = true,
                    cursorBrush = SolidColor(BookPlayerTheme.colors.accentPrimary),
                    decorationBox = { innerTextField ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(BookPlayerTheme.shapes.pill))
                                .background(BookPlayerTheme.colors.bgCard)
                                .border(
                                    BorderStroke(1.dp, BookPlayerTheme.colors.borderColor),
                                    RoundedCornerShape(BookPlayerTheme.shapes.pill)
                                )
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search books, authors, chapters...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = BookPlayerTheme.colors.textMuted
                                )
                            }
                            innerTextField()
                        }
                    }
                )
                if (searchQuery.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(4.dp))
                    IconButton(
                        onClick = { onSearchQueryChanged("") },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear search",
                            tint = BookPlayerTheme.colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        } else {
            // Default top bar: Library title on left, Search button in center, actions on right
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Library",
                    style = BookPlayerTheme.typography.serifTitle,
                    color = BookPlayerTheme.colors.textPrimary
                )

                // Refined centered search button
                Surface(
                    onClick = { isSearchExpanded = true },
                    shape = RoundedCornerShape(BookPlayerTheme.shapes.pill),
                    color = BookPlayerTheme.colors.bgCard,
                    border = BorderStroke(1.dp, BookPlayerTheme.colors.borderColor),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 10.dp)
                        .height(38.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search",
                            tint = BookPlayerTheme.colors.textMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Search...",
                            style = MaterialTheme.typography.bodySmall,
                            color = BookPlayerTheme.colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    onClick = onFolderClick,
                    shape = CircleShape,
                    color = BookPlayerTheme.colors.bgCard,
                    border = BorderStroke(
                        1.dp,
                        if (isAddGated) BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.45f)
                        else BookPlayerTheme.colors.borderColor
                    )
                ) {
                    Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = if (isAddGated) "Pro locked — multi-folder" else "Choose folder",
                            tint = if (isAddGated) BookPlayerTheme.colors.textMuted else BookPlayerTheme.colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        if (isAddGated) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = 2.dp, y = (-2).dp)
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(BookPlayerTheme.colors.accentSecondary),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = BookPlayerTheme.colors.onAccentSecondary,
                                    modifier = Modifier.size(9.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.small))
                Surface(
                    onClick = onProfileClick,
                    shape = CircleShape,
                    color = BookPlayerTheme.colors.bgCard,
                    border = BorderStroke(1.dp, BookPlayerTheme.colors.borderColor)
                ) {
                    Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = "Profile",
                            tint = BookPlayerTheme.colors.textMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // Storage header — "X books • Y GB total".
        if (bookCount > 0) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (isFiltering) {
                    "$filteredCount of $bookCount ${if (bookCount == 1) "book" else "books"} • ${formatFileSize(totalBytes)} total"
                } else {
                    "$bookCount ${if (bookCount == 1) "book" else "books"} • ${formatFileSize(totalBytes)} total"
                },
                style = MaterialTheme.typography.labelSmall,
                color = BookPlayerTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CategoryFilterChips(
    currentCategory: LibraryCategory,
    onCategoryChanged: (LibraryCategory) -> Unit
) {
    val items = listOf(
        SegmentItem(LibraryCategory.All, "All", Icons.Default.GridView),
        SegmentItem(LibraryCategory.Local, "Local", Icons.Default.Folder),
        SegmentItem(LibraryCategory.Streaming, "Stream", Icons.Default.CloudQueue),
        SegmentItem(LibraryCategory.Favorites, "Favorites", Icons.Default.Favorite),
        SegmentItem(LibraryCategory.InProgress, "In Progress", Icons.Default.Timelapse),
        SegmentItem(LibraryCategory.Finished, "Completed", Icons.Default.CheckCircle)
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = BookPlayerTheme.spacing.large, vertical = BookPlayerTheme.spacing.medium),
        contentAlignment = Alignment.CenterStart
    ) {
        TactileSegmentedPillRow(
            items = items,
            selectedItem = currentCategory,
            onItemSelected = onCategoryChanged,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun LibraryContent(
    books: List<BookSummary>,
    filteredBooks: List<BookSummary>,
    viewMode: LibraryViewMode,
    onViewModeChanged: (LibraryViewMode) -> Unit,
    currentSort: SortOption,
    onSortOptionChanged: (SortOption) -> Unit,
    onBookClick: (BookSummary) -> Unit,
    onPlayClick: (BookSummary) -> Unit,
    onDeleteClick: (BookSummary) -> Unit = {},
    onDetailsClick: (BookSummary) -> Unit = {},
    onFavoriteClick: (BookSummary) -> Unit = {},
    searchQuery: String = "",
    category: LibraryCategory = LibraryCategory.All,
    onClearSearch: () -> Unit = {},
    onSeeAll: () -> Unit = {},
    downloadedBookIds: Set<String> = emptySet()
) {
    // Continue Listening: sync with playback history (most recently played first),
    // and if a new novel is added, ensure it appears first so user can immediately jump in.
    // Continue Listening: sync with playback history (most recently played first).
    // Hidden when actively searching so results immediately display at the top.
    val continueBooks = if (searchQuery.isNotBlank()) emptyList() else remember(filteredBooks) {
        val played = filteredBooks
            .filter { (it.last_played_at != null && it.last_played_at > 0L) || (it.resume_position_ms != null && it.resume_position_ms > 0L) }
            .sortedWith(
                compareByDescending<BookSummary> { it.last_played_at ?: 0L }
                    .thenByDescending { it.added_at }
            )
        val newest = filteredBooks.sortedByDescending { it.added_at }
        if (played.isEmpty()) {
            newest.take(5)
        } else {
            val mostRecentPlayTime = played.first().last_played_at ?: 0L
            val brandNewAdditions = newest.filter { (it.last_played_at ?: 0L) == 0L && it.added_at > mostRecentPlayTime }
            (brandNewAdditions + played).distinctBy { it.book_id }.take(10)
        }
    }

    // The caller only shows this when the library itself is non-empty, so an
    // empty filtered list means the filter matched nothing — say so instead
    // of rendering headers over a blank grid.
    if (filteredBooks.isEmpty()) {
        EmptyResultsView(
            searchQuery = searchQuery,
            category = category,
            onClearSearch = onClearSearch
        )
        return
    }

    var selectedSeries by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(category) {
        if (category != LibraryCategory.Streaming) selectedSeries = null
    }

    if (category == LibraryCategory.Streaming && searchQuery.isBlank()) {
        val groupedSeries = remember(filteredBooks) {
            filteredBooks
                .filter { !it.series.isNullOrBlank() }
                .groupBy { it.series!!.trim() }
                .entries
                .map { (name, seriesBooks) ->
                    val ordered = seriesBooks.sortedWith(
                        compareBy<BookSummary>(
                            { it.series_position ?: Double.MAX_VALUE },
                            { it.title.lowercase() }
                        )
                    )
                    Triple(name, ordered, ordered.sumOf { it.duration_ms })
                }
                .sortedBy { it.first.lowercase() }
        }
        val standaloneBooks = remember(filteredBooks) {
            filteredBooks.filter { it.series.isNullOrBlank() }
        }

        val activeSeriesEntry = selectedSeries?.let { sel ->
            groupedSeries.find { it.first.equals(sel, ignoreCase = true) }
        }

        if (activeSeriesEntry != null) {
            val (seriesName, seriesBooks, totalDur) = activeSeriesEntry
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = BookPlayerTheme.glass.playerBar),
                verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.medium)
            ) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = BookPlayerTheme.spacing.large, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = { selectedSeries = null },
                            shape = RoundedCornerShape(BookPlayerTheme.shapes.pill),
                            color = BookPlayerTheme.colors.bgCard,
                            border = BorderStroke(1.dp, BookPlayerTheme.colors.borderColor)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ArrowBack,
                                    contentDescription = "Back to Stream",
                                    tint = BookPlayerTheme.colors.textPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "All Series",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = BookPlayerTheme.colors.textPrimary
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = seriesName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = BookPlayerTheme.colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${seriesBooks.size} books • ${formatDuration(totalDur)} • ${formatFileSize(seriesBooks.sumOf { it.file_size })}",
                                style = MaterialTheme.typography.labelSmall,
                                color = BookPlayerTheme.colors.textSecondary
                            )
                        }
                    }
                }
                items(seriesBooks, key = { it.book_id }) { book ->
                    ListBookItem(
                        book = if (book.series_position != null) {
                            val posLabel = if (book.series_position % 1.0 == 0.0) "#${book.series_position.toInt()}" else "#${book.series_position}"
                            book.copy(title = "$posLabel · ${book.title}")
                        } else book,
                        onClick = { onDetailsClick(book) },
                        onPlayClick = { onPlayClick(book) },
                        onDeleteClick = { onDeleteClick(book) },
                        onDetailsClick = { onDetailsClick(book) },
                        onFavoriteClick = { onFavoriteClick(book) },
                        isDownloaded = book.book_id in downloadedBookIds
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = BookPlayerTheme.spacing.large,
                    end = BookPlayerTheme.spacing.large,
                    top = BookPlayerTheme.spacing.small,
                    bottom = BookPlayerTheme.glass.playerBar
                ),
                horizontalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.medium),
                verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.large)
            ) {
                if (continueBooks.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        ContinueListeningSection(
                            books = continueBooks,
                            onBookClick = onBookClick,
                            onSeeAll = onSeeAll
                        )
                    }
                }
                items(groupedSeries, key = { "series_${it.first}" }) { (seriesName, seriesBooks, _) ->
                    val firstBook = seriesBooks.first()
                    val cardShape = RoundedCornerShape(22.dp)
                    val specularChamferBorder = BorderStroke(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            0.00f to Color.White.copy(alpha = 0.95f),
                            0.18f to Color.White.copy(alpha = 0.25f),
                            0.80f to Color.White.copy(alpha = 0.02f),
                            1.00f to Color.White.copy(alpha = 0.20f)
                        )
                    )
                    val glassBodyBrush = Brush.verticalGradient(
                        0.00f to Color.White.copy(alpha = 0.25f),
                        0.28f to Color(0xB3182234),
                        1.00f to Color(0xE60B101A)
                    )
                    val accentBloomColor = BookPlayerTheme.colors.accentPrimary
                    Surface(
                        onClick = { selectedSeries = seriesName },
                        shape = cardShape,
                        color = Color.Transparent,
                        border = specularChamferBorder,
                        modifier = Modifier
                            .fillMaxWidth()
                            .shadow(
                                elevation = 10.dp,
                                shape = cardShape,
                                ambientColor = Color.Black.copy(alpha = 0.45f),
                                spotColor = Color.Black.copy(alpha = 0.65f)
                            )
                            .clip(cardShape)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(glassBodyBrush)
                        ) {
                            // Ambient artwork bloom (intensity = 1.0f, glass blur radius = 34.dp)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .alpha(0.45f)
                                        .blur(34.dp)
                                ) {
                                    BookCover(
                                        coverPath = firstBook.cover_art_path,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(96.dp)
                                    .background(
                                        Brush.radialGradient(
                                            colors = listOf(
                                                accentBloomColor.copy(alpha = 0.35f),
                                                Color.Transparent
                                            )
                                        )
                                    )
                            )
                            Column(modifier = Modifier.padding(10.dp)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .shadow(4.dp, RoundedCornerShape(14.dp))
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0xFF0F172A))
                                ) {
                                    BookCover(
                                        coverPath = firstBook.cover_art_path,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = Color.Black.copy(alpha = 0.45f),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(8.dp)
                                    ) {
                                        Text(
                                            text = "${seriesBooks.size} ${if (seriesBooks.size == 1) "Book" else "Books"}",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                letterSpacing = 0.3.sp
                                            ),
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = seriesName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = firstBook.author ?: "Series Collection",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF94A3B8),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                if (standaloneBooks.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = "Standalone Streams",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = BookPlayerTheme.colors.textSecondary,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    items(standaloneBooks, key = { it.book_id }) { book ->
                        GridBookItem(
                            book = book,
                            onClick = { onDetailsClick(book) },
                            onPlayClick = { onPlayClick(book) },
                            onDeleteClick = { onDeleteClick(book) },
                            onDetailsClick = { onDetailsClick(book) },
                            onFavoriteClick = { onFavoriteClick(book) },
                            isDownloaded = book.book_id in downloadedBookIds
                        )
                    }
                }
            }
        }
        return
    }

    if (viewMode == LibraryViewMode.Grid) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 160.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = BookPlayerTheme.glass.playerBar),
            horizontalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.medium),
            verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.xlarge)
        ) {
            if (continueBooks.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    ContinueListeningSection(books = continueBooks, onBookClick = onBookClick, onSeeAll = onSeeAll)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                YourBooksHeader(
                    viewMode = viewMode,
                    onViewModeChanged = onViewModeChanged,
                    currentSort = currentSort,
                    onSortOptionChanged = onSortOptionChanged
                )
            }
            items(filteredBooks, key = { it.book_id }) { book ->
                GridBookItem(book, onClick = { onBookClick(book) }, onPlayClick = { onPlayClick(book) }, onDeleteClick = { onDeleteClick(book) }, onDetailsClick = { onDetailsClick(book) }, onFavoriteClick = { onFavoriteClick(book) }, isDownloaded = book.book_id in downloadedBookIds)
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = BookPlayerTheme.glass.playerBar),
            verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.xlarge)
        ) {
            if (continueBooks.isNotEmpty()) {
                item {
                    ContinueListeningSection(books = continueBooks, onBookClick = onBookClick, onSeeAll = onSeeAll)
                }
            }
            item {
                YourBooksHeader(
                    viewMode = viewMode,
                    onViewModeChanged = onViewModeChanged,
                    currentSort = currentSort,
                    onSortOptionChanged = onSortOptionChanged
                )
            }
            items(filteredBooks, key = { it.book_id }) { book ->
                ListBookItem(book, onClick = { onBookClick(book) }, onPlayClick = { onPlayClick(book) }, onDeleteClick = { onDeleteClick(book) }, onDetailsClick = { onDetailsClick(book) }, onFavoriteClick = { onFavoriteClick(book) }, isDownloaded = book.book_id in downloadedBookIds)
            }
        }
    }
}

@Composable
private fun ContinueListeningSection(
    books: List<BookSummary>,
    onBookClick: (BookSummary) -> Unit,
    onSeeAll: () -> Unit = {}
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BookPlayerTheme.spacing.large)
                .padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Continue Listening",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = BookPlayerTheme.colors.textPrimary
            )
            Spacer(modifier = Modifier.weight(1f))
            Row(
                modifier = Modifier.clickable(onClick = onSeeAll),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "See All",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = BookPlayerTheme.colors.accentPrimary
                )
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.accentPrimary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = BookPlayerTheme.spacing.large),
            horizontalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.small)
        ) {
            items(books, key = { it.book_id }) { book ->
                ContinueListeningCard(book, onClick = { onBookClick(book) })
            }
        }
    }
}

@Composable
private fun ContinueListeningCard(
    book: BookSummary,
    onClick: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val progress = bookProgress(book) ?: 0f

    Surface(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        shape = RoundedCornerShape(12.dp),
        color = BookPlayerTheme.colors.bgCard,
        border = BorderStroke(1.dp, BookPlayerTheme.colors.borderColor),
        modifier = Modifier
            .width(230.dp)
            .height(68.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Square rounded cover
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(BookPlayerTheme.colors.bgSurface)
            ) {
                BookCover(
                    coverPath = book.cover_art_path,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            // Center: Title, Author, Progress track
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = BookPlayerTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = book.author ?: "Audiobook",
                    style = MaterialTheme.typography.labelSmall,
                    color = BookPlayerTheme.colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(5.dp))
                // Progress bar + percentage
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(BookPlayerTheme.colors.textMuted.copy(alpha = 0.2f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress.coerceIn(0.02f, 1f))
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(BookPlayerTheme.colors.accentSecondary)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (progress > 0f) "${(progress * 100).toInt()}%" else formatDuration(book.duration_ms),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = FontWeight.Medium,
                        color = BookPlayerTheme.colors.accentSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Right: Mini Play circle button
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.15f))
                    .border(BorderStroke(1.dp, BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.35f)), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Play",
                    tint = BookPlayerTheme.colors.accentPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun YourBooksHeader(
    viewMode: LibraryViewMode,
    onViewModeChanged: (LibraryViewMode) -> Unit,
    currentSort: SortOption,
    onSortOptionChanged: (SortOption) -> Unit
) {
    var sortExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = BookPlayerTheme.spacing.large),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Your Books",
            style = MaterialTheme.typography.titleLarge,
            color = BookPlayerTheme.colors.textPrimary
        )
        Spacer(modifier = Modifier.weight(1f))

        // Grid / List tactile segmented control with continuous sliding pill
        TactileSegmentedToggle(
            firstOption = LibraryViewMode.Grid,
            firstIcon = Icons.Default.GridView,
            firstContentDescription = "Grid view",
            secondOption = LibraryViewMode.List,
            secondIcon = Icons.Default.ViewList,
            secondContentDescription = "List view",
            selectedOption = viewMode,
            onOptionSelected = onViewModeChanged
        )
        Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.small))

        val isLight = BookPlayerTheme.colors.isLightTheme
        val sortContainerShape = RoundedCornerShape(12.dp)
        val sortBorder = BorderStroke(
            width = 1.dp,
            brush = Brush.verticalGradient(
                listOf(
                    if (isLight) Color.White.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.22f),
                    if (isLight) Color.Black.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.40f)
                )
            )
        )

        // Sort Dropdown Button: matching glass-material background styling
        Box {
            Surface(
                onClick = { sortExpanded = true },
                shape = sortContainerShape,
                color = if (isLight) Color(0xFFFBF8F3) else BookPlayerTheme.colors.bgSurface,
                border = sortBorder,
                modifier = Modifier.shadow(
                    elevation = 2.dp,
                    shape = sortContainerShape,
                    ambientColor = if (isLight) Color.Black.copy(alpha = 0.04f) else Color.Black.copy(alpha = 0.35f),
                    spotColor = if (isLight) Color.Black.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.55f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when (currentSort) {
                            SortOption.SeriesOrder -> "Series Order"
                            SortOption.RecentlyAdded -> "Recently Added"
                            SortOption.Title -> "Title"
                            SortOption.Author -> "Author"
                            SortOption.Duration -> "Duration"
                            SortOption.Size -> "Size"
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        color = BookPlayerTheme.colors.textPrimary
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = BookPlayerTheme.colors.textMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            DropdownMenu(
                expanded = sortExpanded,
                onDismissRequest = { sortExpanded = false },
                modifier = Modifier.background(BookPlayerTheme.colors.bgElevated)
            ) {
                SortOption.values().forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.name.replace("([a-z])([A-Z])".toRegex(), "$1 $2")) },
                        onClick = {
                            onSortOptionChanged(option)
                            sortExpanded = false
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridBookItem(
    book: BookSummary,
    onClick: () -> Unit,
    onPlayClick: () -> Unit,
    onDeleteClick: () -> Unit = {},
    onDetailsClick: () -> Unit = {},
    onFavoriteClick: () -> Unit = {},
    isDownloaded: Boolean = false
) {
    var showMenu by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(BookPlayerTheme.shapes.small))
            .combinedClickable(
                onClick = onClick,
                onLongClick = { showMenu = true }
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(BookPlayerTheme.shapes.small))
                .background(BookPlayerTheme.colors.bgCard)
        ) {
            BookCover(
                coverPath = book.cover_art_path,
                modifier = Modifier.fillMaxSize()
            )
            if (isDownloaded) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = 6.dp, start = 6.dp),
                    shape = RoundedCornerShape(999.dp),
                    color = BookPlayerTheme.colors.bgBase.copy(alpha = 0.78f),
                    border = BorderStroke(1.dp, BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.6f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Offline",
                            tint = BookPlayerTheme.colors.accentPrimary,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = "Offline",
                            style = MaterialTheme.typography.labelSmall,
                            color = BookPlayerTheme.colors.textPrimary
                        )
                    }
                }
            }
            // Overflow menu trigger (top-end)
            Box(modifier = Modifier.align(Alignment.TopEnd)) {
                Surface(
                    onClick = { showMenu = true },
                    modifier = Modifier
                        .padding(top = 6.dp, end = 6.dp)
                        .size(40.dp),
                    shape = CircleShape,
                    color = BookPlayerTheme.colors.bgBase.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, BookPlayerTheme.colors.borderColor.copy(alpha = 0.5f))
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "More",
                            tint = BookPlayerTheme.colors.textPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    modifier = Modifier.background(BookPlayerTheme.colors.bgElevated)
                ) {
                    DropdownMenuItem(
                        text = { Text(if (book.is_favorite) "Unfavorite" else "Favorite") },
                        leadingIcon = {
                            Icon(
                                if (book.is_favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = null
                            )
                        },
                        onClick = {
                            showMenu = false
                            onFavoriteClick()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Details") },
                        leadingIcon = {
                            Icon(Icons.Default.Info, contentDescription = null)
                        },
                        onClick = {
                            showMenu = false
                            onDetailsClick()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        onClick = {
                            showMenu = false
                            onDeleteClick()
                        }
                    )
                }
            }
            if (book.is_favorite) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 6.dp, top = 6.dp)
                        .size(28.dp),
                    shape = CircleShape,
                    color = BookPlayerTheme.colors.bgBase.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, BookPlayerTheme.colors.borderColor.copy(alpha = 0.5f))
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Favorite,
                            contentDescription = "Favorite",
                            tint = BookPlayerTheme.colors.accentSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
            // Duration chip
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 8.dp, bottom = 8.dp),
                shape = RoundedCornerShape(6.dp),
                color = BookPlayerTheme.colors.bgBase.copy(alpha = 0.6f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Headphones,
                        contentDescription = null,
                        tint = BookPlayerTheme.colors.textPrimary,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = formatDuration(book.duration_ms),
                        style = MaterialTheme.typography.labelSmall,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                }
            }
            // Play overlay
            Surface(
                onClick = onPlayClick,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 8.dp, bottom = 8.dp)
                    .size(44.dp),
                shape = RoundedCornerShape(50),
                color = BookPlayerTheme.colors.bgBase.copy(alpha = 0.6f),
                border = BorderStroke(1.dp, BookPlayerTheme.colors.borderColor)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Play",
                        tint = BookPlayerTheme.colors.textPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        bookProgress(book)?.let { progress ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(50))
                    .background(BookPlayerTheme.colors.bgCard)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .height(3.dp)
                        .background(BookPlayerTheme.colors.accentSecondary)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
        Text(
            text = book.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = BookPlayerTheme.colors.textPrimary
        )
        Text(
            text = book.author ?: "Unknown Author",
            style = MaterialTheme.typography.labelSmall,
            color = BookPlayerTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = formatDuration(book.duration_ms) + " · " + formatFileSize(book.file_size),
            style = MaterialTheme.typography.labelSmall,
            color = BookPlayerTheme.colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ListBookItem(
    book: BookSummary,
    onClick: () -> Unit,
    onPlayClick: () -> Unit,
    onDeleteClick: () -> Unit = {},
    onDetailsClick: () -> Unit = {},
    onFavoriteClick: () -> Unit = {},
    isDownloaded: Boolean = false
) {
    var showMenu by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = { showMenu = true }
            ),
        color = BookPlayerTheme.colors.bgCard,
        shape = RoundedCornerShape(BookPlayerTheme.shapes.medium),
        border = BorderStroke(1.dp, BookPlayerTheme.colors.borderColor)
    ) {
        Row(
            modifier = Modifier.padding(BookPlayerTheme.spacing.small),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(64.dp)) {
                BookCover(
                    coverPath = book.cover_art_path,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(BookPlayerTheme.shapes.small))
                )
                if (isDownloaded) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(3.dp),
                        shape = CircleShape,
                        color = BookPlayerTheme.colors.bgBase.copy(alpha = 0.85f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Offline",
                            tint = BookPlayerTheme.colors.accentPrimary,
                            modifier = Modifier
                                .padding(2.dp)
                                .size(13.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.medium))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = BookPlayerTheme.colors.textPrimary
                )
                Text(
                    text = book.author ?: "Unknown Author",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = BookPlayerTheme.colors.textSecondary
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = formatDuration(book.duration_ms) + " · " + book.format.uppercase() + " · " + formatFileSize(book.file_size),
                    style = MaterialTheme.typography.labelSmall,
                    color = BookPlayerTheme.colors.textMuted
                )
                bookProgress(book)?.let { progress ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(50))
                            .background(BookPlayerTheme.colors.bgElevated)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress)
                                .height(3.dp)
                                .background(BookPlayerTheme.colors.accentSecondary)
                        )
                    }
                }
            }

            // Overflow menu for Delete (SAF document delete + confirm per features.md Storage P1)
            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "More options",
                        tint = BookPlayerTheme.colors.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    modifier = Modifier.background(BookPlayerTheme.colors.bgElevated)
                ) {
                    DropdownMenuItem(
                        text = { Text(if (book.is_favorite) "Unfavorite" else "Favorite") },
                        leadingIcon = {
                            Icon(
                                if (book.is_favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = null
                            )
                        },
                        onClick = {
                            showMenu = false
                            onFavoriteClick()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Details") },
                        leadingIcon = {
                            Icon(Icons.Default.Info, contentDescription = null)
                        },
                        onClick = {
                            showMenu = false
                            onDetailsClick()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        onClick = {
                            showMenu = false
                            onDeleteClick()
                        }
                    )
                }
            }

            Surface(
                onClick = onPlayClick,
                modifier = Modifier.size(48.dp),
                shape = RoundedCornerShape(50),
                color = BookPlayerTheme.colors.accentSecondary
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Play",
                        tint = BookPlayerTheme.colors.onAccentSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyResultsView(
    searchQuery: String,
    category: LibraryCategory,
    onClearSearch: () -> Unit
) {
    val (icon, title, subtitle) = when {
        searchQuery.isNotBlank() -> Triple(
            Icons.Default.SearchOff,
            "No results for '${searchQuery.trim()}'",
            "Try a different title, author, or chapter."
        )
        category == LibraryCategory.InProgress -> Triple(
            Icons.Default.Timelapse,
            "Nothing in progress",
            "Start any book and it will wait for you here."
        )
        category == LibraryCategory.Finished -> Triple(
            Icons.Default.CheckCircle,
            "No completed books",
            "Books you finish will show up here."
        )
        category == LibraryCategory.Favorites -> Triple(
            Icons.Default.Favorite,
            "No favorites yet",
            "Books you mark as favorites will show up here."
        )
        else -> Triple(
            Icons.Default.LibraryMusic,
            "Nothing here",
            "Try a different filter."
        )
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(BookPlayerTheme.spacing.xxlarge),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = BookPlayerTheme.colors.textMuted
        )
        Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = BookPlayerTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.small))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = BookPlayerTheme.colors.textSecondary,
            textAlign = TextAlign.Center
        )
        if (searchQuery.isNotBlank()) {
            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))
            OutlinedButton(onClick = onClearSearch) {
                Text("Clear search")
            }
        }
    }
}

@Composable
private fun ScanProgressBanner(status: com.book.player.repository.ScanStatus) {
    val isError = status.errorMessage != null
    val accent = if (isError) BookPlayerTheme.colors.statusError else BookPlayerTheme.colors.accentPrimary
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = BookPlayerTheme.spacing.large),
        color = accent.copy(alpha = 0.1f),
        shape = RoundedCornerShape(BookPlayerTheme.shapes.medium)
    ) {
        Column(modifier = Modifier.padding(BookPlayerTheme.spacing.medium)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isError) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(16.dp)
                    )
                } else {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = accent
                    )
                }
                Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.small))
                Text(
                    text = if (isError) "Scan failed" else "Scanning library...",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isError) BookPlayerTheme.colors.statusError else BookPlayerTheme.colors.textPrimary
                )
            }
            if (status.currentPath != null) {
                Text(
                    text = status.currentPath ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    color = BookPlayerTheme.colors.textMuted,
                    maxLines = 1
                )
            }
            if (isError) {
                Text(
                    text = status.errorMessage ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    color = BookPlayerTheme.colors.statusError,
                    maxLines = 2
                )
            }
        }
    }
}

@Composable
private fun EmptyLibraryView(
    onFolderClick: () -> Unit,
    isAddGated: Boolean = false,
    onProClick: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(BookPlayerTheme.spacing.xxlarge),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.LibraryMusic,
            contentDescription = null,
            modifier = Modifier.size(80.dp),
            tint = BookPlayerTheme.colors.bgElevated
        )
        Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))
        Text(
            text = "Your library is empty",
            style = MaterialTheme.typography.headlineSmall,
            color = BookPlayerTheme.colors.textPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.small))
        Text(
            text = "Connect a folder containing your audiobooks to start listening.",
            style = MaterialTheme.typography.bodyMedium,
            color = BookPlayerTheme.colors.textSecondary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.xlarge))
        if (isAddGated) {
            // UI-only gate: second folder blocked — show Pro hint inline, no direct folder pick.
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(BookPlayerTheme.shapes.card),
                color = BookPlayerTheme.colors.bgCard,
                border = BorderStroke(1.dp, BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = BookPlayerTheme.spacing.large,
                            vertical = BookPlayerTheme.spacing.medium
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = BookPlayerTheme.colors.accentSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.small))
                    Text(
                        text = "Multi-folder is Pro — 1 folder free",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = BookPlayerTheme.colors.textPrimary,
                        modifier = Modifier.weight(1f),
                        maxLines = 2
                    )
                    Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.small))
                    Button(
                        onClick = onProClick,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BookPlayerTheme.colors.accentSecondary,
                            contentColor = BookPlayerTheme.colors.onAccentSecondary
                        ),
                        shape = RoundedCornerShape(BookPlayerTheme.shapes.pill),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "See Pro",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        } else {
            Button(
                onClick = onFolderClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = BookPlayerTheme.colors.accentSecondary,
                    contentColor = BookPlayerTheme.colors.onAccentSecondary
                ),
                shape = RoundedCornerShape(BookPlayerTheme.shapes.button)
            ) {
                Text("Choose Audiobook Folder")
            }
        }
    }
}

/** "3h 5m" / "42m". Shared with the Details sheet; kept unit-tested. */
internal fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}

