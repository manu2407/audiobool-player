package com.shrovia.player.ui.library

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.os.Build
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shrovia.player.model.BookSummary
import com.shrovia.player.playback.PlayerController
import com.shrovia.player.ui.components.ShroviaBackground
import com.shrovia.player.ui.components.ShroviaLogo
import com.shrovia.player.ui.components.GlassCard
import com.shrovia.player.ui.components.SegmentItem
import com.shrovia.player.ui.components.TactileSegmentedPillRow
import com.shrovia.player.ui.components.TactileSegmentedToggle
import androidx.compose.ui.draw.shadow
import com.shrovia.player.ui.library.components.BookCover
import com.shrovia.player.ui.library.components.BookDetailsSheet
import com.shrovia.player.ui.library.components.LibraryPullToRefresh
import com.shrovia.player.ui.library.components.LibraryShimmer
import com.shrovia.player.ui.theme.ShroviaTheme
import com.shrovia.player.ui.theme.frostedGlassPill
import com.shrovia.player.ui.theme.rememberShroviaHaptics
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onBookClick: (com.shrovia.player.model.BookSummary) -> Unit,
    onPlayClick: (com.shrovia.player.model.BookSummary) -> Unit,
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
    downloadManager: com.shrovia.player.download.BookDownloadManager? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val totalBytes by viewModel.totalLibrarySizeBytes.collectAsStateWithLifecycle()
    val downloadedBookIds by viewModel.downloadedBookIds.collectAsStateWithLifecycle()
    val downloadStates by downloadManager?.downloadStates?.collectAsStateWithLifecycle()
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
    val completedBook by playerController?.completedBook?.collectAsStateWithLifecycle() ?: remember { mutableStateOf<BookSummary?>(null) }
    LaunchedEffect(completedBook) {
        val book = completedBook ?: return@LaunchedEffect
        if (com.shrovia.player.kestrel.KestrelPlugin.isStreamingUri(book.file_path)) {
            playerController?.consumeCompleted()
            return@LaunchedEffect
        }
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
                    color = ShroviaTheme.colors.textPrimary
                )
            },
            text = {
                Text(
                    text = "This removes the file. This cannot be undone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ShroviaTheme.colors.textSecondary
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
                    Text("Cancel", color = ShroviaTheme.colors.textSecondary)
                }
            },
            containerColor = ShroviaTheme.colors.bgElevated,
            titleContentColor = ShroviaTheme.colors.textPrimary,
            textContentColor = ShroviaTheme.colors.textSecondary
        )
    }

    // Per-book details sheet — null-safe rows, dismissed on tap-outside/back.
    detailsBook?.let { book ->
        val bookDownloadState = downloadStates[book.book_id]
            ?: com.shrovia.player.download.DownloadState.Idle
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
            onToggleFinishedClick = { viewModel.setFinished(book, !isFinished(book)) },
            loadBookDetails = { viewModel.fetchBookDetails(it) }
        )
    }

    ShroviaBackground {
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
                    isFiltering = uiState.searchQuery.isNotBlank(),
                    totalBytes = totalBytes
                )

                if (showWhyProCard) {
                    WhyProPromoCard(
                        onClick = onWhyProClick,
                        modifier = Modifier.padding(horizontal = ShroviaTheme.spacing.large)
                    )
                    Spacer(modifier = Modifier.height(ShroviaTheme.spacing.small))
                }

                // Pro gating: second folder — inline hint near Library Management section.
                // Kept separate from WhyProPromoCard above; uses ShroviaTheme tokens.
                if (isAddGated) {
                    MultiFolderProGateCard(
                        onProClick = onProClick,
                        modifier = Modifier.padding(horizontal = ShroviaTheme.spacing.large)
                    )
                    Spacer(modifier = Modifier.height(ShroviaTheme.spacing.medium))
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
                                    downloadedBookIds = downloadedBookIds,
                                    downloadManager = downloadManager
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
        shape = RoundedCornerShape(ShroviaTheme.shapes.card),
        color = ShroviaTheme.colors.bgCard,
        border = BorderStroke(1.dp, ShroviaTheme.colors.accentSecondary.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = ShroviaTheme.spacing.large,
                    vertical = ShroviaTheme.spacing.medium
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(ShroviaTheme.colors.accentSecondary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = ShroviaTheme.colors.accentSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(modifier = Modifier.width(ShroviaTheme.spacing.medium))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Multi-folder is Pro — 1 folder free",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = ShroviaTheme.colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Add unlimited libraries with Pro",
                    style = MaterialTheme.typography.labelSmall,
                    color = ShroviaTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(ShroviaTheme.spacing.small))
            Button(
                onClick = onProClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ShroviaTheme.colors.accentSecondary,
                    contentColor = ShroviaTheme.colors.onAccentSecondary
                ),
                shape = RoundedCornerShape(ShroviaTheme.shapes.pill),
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
        shape = RoundedCornerShape(ShroviaTheme.shapes.card),
        color = ShroviaTheme.colors.bgCard,
        border = BorderStroke(1.dp, ShroviaTheme.colors.accentPrimary.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = ShroviaTheme.spacing.large,
                    vertical = ShroviaTheme.spacing.medium
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(ShroviaTheme.colors.accentPrimary.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = ShroviaTheme.colors.accentPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(ShroviaTheme.spacing.medium))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Why Pro?",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = ShroviaTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Buy once, own forever \u00b7 No ads \u00b7 v1.x updates \u00b7 Funds development",
                    style = MaterialTheme.typography.labelSmall,
                    color = ShroviaTheme.colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(ShroviaTheme.spacing.small))
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = ShroviaTheme.colors.textMuted,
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
    val haptics = rememberShroviaHaptics()

    Column(modifier = Modifier.padding(horizontal = ShroviaTheme.spacing.large)) {
        Spacer(modifier = Modifier.height(ShroviaTheme.spacing.medium))

        // 1. Clean Root Header: "Library" on left, [📁] [👤] on right
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Library",
                style = ShroviaTheme.typography.serifTitle,
                color = ShroviaTheme.colors.textPrimary,
                modifier = Modifier.weight(1f)
            )

            Surface(
                onClick = {
                    haptics.lightTick()
                    onFolderClick()
                },
                shape = CircleShape,
                color = Color.Transparent,
                modifier = Modifier
                    .size(40.dp)
                    .frostedGlassPill(shape = CircleShape, active = isAddGated)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = if (isAddGated) "Pro locked — multi-folder" else "Choose folder",
                        tint = if (isAddGated) ShroviaTheme.colors.textMuted else ShroviaTheme.colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    if (isAddGated) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = 2.dp, y = (-2).dp)
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(ShroviaTheme.colors.accentSecondary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = ShroviaTheme.colors.onAccentSecondary,
                                modifier = Modifier.size(9.dp)
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.width(ShroviaTheme.spacing.small))
            Surface(
                onClick = {
                    haptics.lightTick()
                    onProfileClick()
                },
                shape = CircleShape,
                color = Color.Transparent,
                modifier = Modifier
                    .size(40.dp)
                    .frostedGlassPill(shape = CircleShape, active = false)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = "Profile",
                        tint = ShroviaTheme.colors.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Storage subtitle — "175 of 191 books • 144.1 GB total"
        if (bookCount > 0) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (isFiltering) {
                    "$filteredCount of $bookCount ${if (bookCount == 1) "book" else "books"} • ${formatFileSize(totalBytes)} total"
                } else {
                    "$bookCount ${if (bookCount == 1) "book" else "books"} • ${formatFileSize(totalBytes)} total"
                },
                style = MaterialTheme.typography.labelSmall,
                color = ShroviaTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Full-width frosted glass search bar
        val searchShape = RoundedCornerShape(ShroviaTheme.shapes.pill)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .frostedGlassPill(shape = searchShape, active = searchQuery.isNotEmpty())
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = "Search",
                tint = ShroviaTheme.colors.textMuted,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (searchQuery.isEmpty()) {
                    Text(
                        text = "Search books, authors, series...",
                        style = MaterialTheme.typography.bodySmall,
                        color = ShroviaTheme.colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChanged,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        color = ShroviaTheme.colors.textPrimary
                    ),
                    singleLine = true,
                    cursorBrush = SolidColor(ShroviaTheme.colors.accentPrimary)
                )
            }
            if (searchQuery.isNotEmpty()) {
                IconButton(
                    onClick = { onSearchQueryChanged("") },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear search",
                        tint = ShroviaTheme.colors.textSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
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
            .padding(horizontal = ShroviaTheme.spacing.large, vertical = ShroviaTheme.spacing.medium),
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
    downloadedBookIds: Set<String> = emptySet(),
    downloadManager: com.shrovia.player.download.BookDownloadManager? = null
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

    if (searchQuery.isBlank()) {
        var seriesSortMode by rememberSaveable { mutableStateOf(SeriesSortMode.Recent) }
        var showSeriesSortSheet by remember { mutableStateOf(false) }
        var favoritesOnly by rememberSaveable { mutableStateOf(false) }
        var downloadedOnly by rememberSaveable { mutableStateOf(false) }
        var seriesListMode by rememberSaveable { mutableStateOf(false) }
        var localSortAZ by rememberSaveable { mutableStateOf(true) }

        val allSeries = remember(books, downloadedBookIds) {
            books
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
                    SeriesCatalogGroup(
                        name = name,
                        books = ordered,
                        totalDurationMs = ordered.sumOf { it.duration_ms },
                        lastPlayedAt = ordered.maxOfOrNull { it.last_played_at ?: 0L } ?: 0L,
                        addedAt = ordered.maxOfOrNull { it.added_at } ?: 0L,
                        hasFavorite = ordered.any { it.is_favorite },
                        hasDownloaded = ordered.any {
                            !com.shrovia.player.kestrel.KestrelPlugin.isStreamingUri(it.file_path) ||
                                it.book_id in downloadedBookIds
                        },
                        isActive = ordered.any {
                            val pos = it.resume_position_ms ?: 0L
                            pos > 0L && (it.duration_ms <= 0L || pos < (it.duration_ms * 0.95).toLong())
                        },
                        hasUnfinished = ordered.any {
                            it.duration_ms <= 0L || (it.resume_position_ms ?: 0L) < (it.duration_ms * 0.95).toLong()
                        }
                    )
                }
        }

        val recentSeriesOrdered = remember(allSeries) {
            allSeries.sortedWith(
                compareByDescending<SeriesCatalogGroup> { it.lastPlayedAt }
                    .thenByDescending { it.addedAt }
                    .thenBy { it.name.lowercase() }
            )
        }

        val localSingleBooks = remember(books, downloadedBookIds) {
            books
                .filter {
                    it.series.isNullOrBlank() && (
                        !com.shrovia.player.kestrel.KestrelPlugin.isStreamingUri(it.file_path) ||
                            it.book_id in downloadedBookIds
                        )
                }
                .sortedWith(
                    compareByDescending<BookSummary> { it.last_played_at ?: 0L }
                        .thenByDescending { it.added_at }
                        .thenBy { it.title.lowercase() }
                )
        }

        val groupedSeries = remember(allSeries) {
            allSeries.map { Triple(it.name, it.books, it.totalDurationMs) }
                .sortedBy { it.first.lowercase() }
        }
        val activeSeriesEntry = selectedSeries?.let { sel ->
            groupedSeries.find { it.first.equals(sel, ignoreCase = true) }
        }

        if (activeSeriesEntry != null) {
            val (seriesName, seriesBooks, totalDur) = activeSeriesEntry
            var seriesFilter by remember { mutableStateOf("All") }
            var seriesSortReversed by remember { mutableStateOf(false) }
            var showFilterMenu by remember { mutableStateOf(false) }

            val activeBook = remember(seriesBooks) {
                seriesBooks
                    .filter { (it.resume_position_ms ?: 0L) > 0L }
                    .maxByOrNull { it.last_played_at ?: 0L }
                    ?: seriesBooks.first()
            }
            val activeIndex = seriesBooks.indexOfFirst { it.book_id == activeBook.book_id }.coerceAtLeast(0)
            val activePos = (activeBook.resume_position_ms ?: 0L).coerceAtLeast(0L)
            val activeRem = (activeBook.duration_ms - activePos).coerceAtLeast(0L)
            val orderedSeriesBooks = remember(seriesBooks, seriesSortReversed, seriesFilter) {
                val base = if (seriesSortReversed) seriesBooks.reversed() else seriesBooks
                when (seriesFilter) {
                    "In Progress" -> base.filter {
                        val pos = it.resume_position_ms ?: 0L
                        pos > 0L && (it.duration_ms <= 0L || pos < (it.duration_ms * 0.95).toLong())
                    }
                    "Completed" -> base.filter {
                        it.duration_ms > 0L && (it.resume_position_ms ?: 0L) >= (it.duration_ms * 0.95).toLong()
                    }
                    "Unplayed" -> base.filter { (it.resume_position_ms ?: 0L) <= 0L }
                    else -> base
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = ShroviaTheme.glass.playerBar),
                verticalArrangement = Arrangement.spacedBy(ShroviaTheme.spacing.medium)
            ) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = ShroviaTheme.spacing.large, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Surface(
                            onClick = { selectedSeries = null },
                            shape = RoundedCornerShape(ShroviaTheme.shapes.pill),
                            color = ShroviaTheme.colors.bgCard,
                            border = BorderStroke(1.dp, ShroviaTheme.colors.borderColor)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ArrowBack,
                                    contentDescription = "Back to Stream",
                                    tint = ShroviaTheme.colors.textPrimary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Library",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ShroviaTheme.colors.textPrimary
                                )
                            }
                        }
                        Text(
                            text = "Series Detail",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = ShroviaTheme.colors.textPrimary
                        )
                        Spacer(modifier = Modifier.width(64.dp))
                    }
                }

                // Liquid Glass Hero Series Card
                item {
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = ShroviaTheme.spacing.large)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                BookCover(
                                    coverPath = seriesBooks.first().cover_art_path,
                                    modifier = Modifier
                                        .size(84.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = seriesName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = ShroviaTheme.colors.textPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "By ${seriesBooks.first().author ?: "Unknown Author"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ShroviaTheme.colors.textSecondary
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(ShroviaTheme.shapes.pill),
                                        color = ShroviaTheme.colors.bgElevated.copy(alpha = 0.7f),
                                        border = BorderStroke(1.dp, ShroviaTheme.colors.borderColor)
                                    ) {
                                        Text(
                                            text = "${seriesBooks.size} Books · ${formatDuration(totalDur)} · ${formatFileSize(seriesBooks.sumOf { it.file_size })}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ShroviaTheme.colors.textPrimary,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }

                            Button(
                                onClick = { onPlayClick(activeBook) },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(ShroviaTheme.shapes.pill),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ShroviaTheme.colors.accentPrimary,
                                    contentColor = ShroviaTheme.colors.onAccentPrimary
                                )
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (activePos > 0L) {
                                        "Resume Book #${activeIndex + 1} (${formatDuration(activeRem)} left)"
                                    } else {
                                        "Start Book #${activeIndex + 1} (${formatDuration(activeBook.duration_ms)})"
                                    },
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (downloadManager != null) {
                                    OutlinedButton(
                                        onClick = {
                                            seriesBooks.filter { it.book_id !in downloadedBookIds }
                                                .forEach { downloadManager.downloadBook(it) }
                                        },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(ShroviaTheme.shapes.pill),
                                        border = BorderStroke(1.dp, ShroviaTheme.colors.borderColor)
                                    ) {
                                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text("Download", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                OutlinedButton(
                                    onClick = { seriesSortReversed = !seriesSortReversed },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(ShroviaTheme.shapes.pill),
                                    border = BorderStroke(1.dp, ShroviaTheme.colors.borderColor)
                                ) {
                                    Icon(Icons.Default.SwapVert, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text("Sort", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }

                // Books Header + Filter Pill
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = ShroviaTheme.spacing.large),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Books (${orderedSeriesBooks.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = ShroviaTheme.colors.textPrimary
                        )
                        Box {
                            Surface(
                                onClick = { showFilterMenu = true },
                                shape = RoundedCornerShape(ShroviaTheme.shapes.pill),
                                color = ShroviaTheme.colors.bgCard,
                                border = BorderStroke(1.dp, ShroviaTheme.colors.borderColor)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Filter: $seriesFilter",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ShroviaTheme.colors.textPrimary
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = ShroviaTheme.colors.textSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = showFilterMenu,
                                onDismissRequest = { showFilterMenu = false }
                            ) {
                                listOf("All", "In Progress", "Completed", "Unplayed").forEach { f ->
                                    DropdownMenuItem(
                                        text = { Text(f) },
                                        onClick = {
                                            seriesFilter = f
                                            showFilterMenu = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                items(orderedSeriesBooks, key = { it.book_id }) { book ->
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
            // 1. Smart 2-Slot Spotlight + Fallback Logic
            val slot1Series = recentSeriesOrdered.firstOrNull()
            val slot2LocalBook = localSingleBooks.firstOrNull()
            val slot2FallbackSeries = if (slot2LocalBook == null) recentSeriesOrdered.getOrNull(1) else null
            val spotlightSeriesNames = remember(slot1Series, slot2FallbackSeries) {
                setOfNotNull(slot1Series?.name, slot2FallbackSeries?.name)
            }

            // 2. Series-First Catalog with Deduplication vs. Alphabetical Integrity
            val displayedSeries = remember(
                allSeries,
                seriesSortMode,
                favoritesOnly,
                downloadedOnly,
                spotlightSeriesNames
            ) {
                val filtered = allSeries.filter { group ->
                    (!favoritesOnly || group.hasFavorite) &&
                        (!downloadedOnly || group.hasDownloaded) &&
                        (seriesSortMode != SeriesSortMode.Unfinished || group.hasUnfinished)
                }
                // Deduplicate Recent spotlight series when sorted by Recent/Added (unless filtered),
                // but keep ALL series when scanning A–Z, Book Count, or Unfinished.
                val deduped = if (
                    (seriesSortMode == SeriesSortMode.Recent || seriesSortMode == SeriesSortMode.RecentlyAdded) &&
                    !favoritesOnly && !downloadedOnly
                ) {
                    filtered.filter { it.name !in spotlightSeriesNames }
                } else {
                    filtered
                }
                when (seriesSortMode) {
                    SeriesSortMode.Recent -> deduped.sortedWith(
                        compareByDescending<SeriesCatalogGroup> { it.lastPlayedAt }
                            .thenByDescending { it.addedAt }
                            .thenBy { it.name.lowercase() }
                    )
                    SeriesSortMode.RecentlyAdded -> deduped.sortedWith(
                        compareByDescending<SeriesCatalogGroup> { it.addedAt }
                            .thenBy { it.name.lowercase() }
                    )
                    SeriesSortMode.AZ -> deduped.sortedBy { it.name.lowercase() }
                    SeriesSortMode.BookCount -> deduped.sortedWith(
                        compareByDescending<SeriesCatalogGroup> { it.books.size }
                            .thenBy { it.name.lowercase() }
                    )
                    SeriesSortMode.Unfinished -> deduped.sortedWith(
                        compareByDescending<SeriesCatalogGroup> { it.lastPlayedAt }
                            .thenBy { it.name.lowercase() }
                    )
                }
            }

            // 3. Conditional Local Audiobooks beyond Slot 2
            val additionalLocalSingles = remember(localSingleBooks, slot2LocalBook, localSortAZ) {
                val rest = if (slot2LocalBook != null) {
                    localSingleBooks.filter { it.book_id != slot2LocalBook.book_id }
                } else {
                    emptyList()
                }
                if (localSortAZ) rest.sortedBy { it.title.lowercase() } else rest
            }

            val haptics = rememberShroviaHaptics()

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = ShroviaTheme.spacing.large,
                    end = ShroviaTheme.spacing.large,
                    top = ShroviaTheme.spacing.small,
                    bottom = ShroviaTheme.glass.playerBar
                ),
                horizontalArrangement = Arrangement.spacedBy(ShroviaTheme.spacing.medium),
                verticalArrangement = Arrangement.spacedBy(ShroviaTheme.spacing.medium)
            ) {
                // 2. Smart 2-Slot RECENT Spotlight
                if (slot1Series != null) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = "RECENT",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.1.sp,
                            color = ShroviaTheme.colors.textSecondary,
                            modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                        )
                    }
                    item {
                        SeriesCatalogCard(
                            group = slot1Series,
                            stackedGlassRim = true,
                            showActiveBadge = slot1Series.isActive,
                            onClick = {
                                haptics.lightTick()
                                selectedSeries = slot1Series.name
                            }
                        )
                    }
                    if (slot2LocalBook != null) {
                        item {
                            LocalSingleSpotlightCard(
                                book = slot2LocalBook,
                                onClick = {
                                    haptics.lightTick()
                                    onBookClick(slot2LocalBook)
                                }
                            )
                        }
                    } else if (slot2FallbackSeries != null) {
                        item {
                            SeriesCatalogCard(
                                group = slot2FallbackSeries,
                                stackedGlassRim = true,
                                showActiveBadge = slot2FallbackSeries.isActive,
                                onClick = {
                                    haptics.lightTick()
                                    selectedSeries = slot2FallbackSeries.name
                                }
                            )
                        }
                    }
                }

                // 3. SERIES (N) Header + Unified Control Bar ([★] [↓] [⇅ Recent ↓] [⊞])
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "SERIES (${displayedSeries.size})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.1.sp,
                            color = ShroviaTheme.colors.textSecondary
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Quick Favorites Toggle
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .frostedGlassPill(shape = CircleShape, active = favoritesOnly)
                                    .clickable {
                                        haptics.lightTick()
                                        favoritesOnly = !favoritesOnly
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (favoritesOnly) Icons.Default.Star else Icons.Default.StarBorder,
                                    contentDescription = "Favorites only",
                                    tint = if (favoritesOnly) ShroviaTheme.colors.accentSecondary else ShroviaTheme.colors.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            // Quick Downloaded Only Toggle
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .frostedGlassPill(shape = CircleShape, active = downloadedOnly)
                                    .clickable {
                                        haptics.lightTick()
                                        downloadedOnly = !downloadedOnly
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DownloadDone,
                                    contentDescription = "Downloaded only",
                                    tint = if (downloadedOnly) ShroviaTheme.colors.accentSecondary else ShroviaTheme.colors.textSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            // Sort Pill
                            val sortShape = RoundedCornerShape(ShroviaTheme.shapes.pill)
                            Row(
                                modifier = Modifier
                                    .height(34.dp)
                                    .frostedGlassPill(shape = sortShape, active = false)
                                    .clickable {
                                        haptics.lightTick()
                                        showSeriesSortSheet = true
                                    }
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SwapVert,
                                    contentDescription = null,
                                    tint = ShroviaTheme.colors.textSecondary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "${seriesSortMode.shortLabel} ↓",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ShroviaTheme.colors.textPrimary,
                                    maxLines = 1
                                )
                            }
                            // View Toggle ([⊞] / [☰])
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .frostedGlassPill(shape = CircleShape, active = seriesListMode)
                                    .clickable {
                                        haptics.lightTick()
                                        seriesListMode = !seriesListMode
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (seriesListMode) Icons.Default.ViewAgenda else Icons.Default.GridView,
                                    contentDescription = "Toggle Series Layout",
                                    tint = if (seriesListMode) ShroviaTheme.colors.accentSecondary else ShroviaTheme.colors.textSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }

                if (displayedSeries.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text(
                                text = "No series match the active filter.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ShroviaTheme.colors.textSecondary,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                } else if (seriesListMode) {
                    items(displayedSeries, key = { "series_row_${it.name}" }, span = { GridItemSpan(maxLineSpan) }) { group ->
                        SeriesCatalogRow(
                            group = group,
                            onClick = {
                                haptics.lightTick()
                                selectedSeries = group.name
                            }
                        )
                    }
                } else {
                    items(displayedSeries, key = { "series_${it.name}" }) { group ->
                        SeriesCatalogCard(
                            group = group,
                            stackedGlassRim = true,
                            showActiveBadge = false,
                            onClick = {
                                haptics.lightTick()
                                selectedSeries = group.name
                            }
                        )
                    }
                }

                // 4. Conditional LOCAL AUDIOBOOKS (N) Section (Hidden if count == 0)
                if (additionalLocalSingles.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp, bottom = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "LOCAL AUDIOBOOKS (${additionalLocalSingles.size})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.1.sp,
                                color = ShroviaTheme.colors.textSecondary
                            )
                            val localSortShape = RoundedCornerShape(ShroviaTheme.shapes.pill)
                            Surface(
                                onClick = {
                                    haptics.lightTick()
                                    localSortAZ = !localSortAZ
                                },
                                shape = localSortShape,
                                color = Color.Transparent,
                                modifier = Modifier
                                    .height(30.dp)
                                    .frostedGlassPill(shape = localSortShape, active = false)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.SwapVert,
                                        contentDescription = null,
                                        tint = ShroviaTheme.colors.textSecondary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = if (localSortAZ) "A–Z ↓" else "Recent ↓",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ShroviaTheme.colors.textPrimary
                                    )
                                }
                            }
                        }
                    }
                    items(additionalLocalSingles, key = { "local_${it.book_id}" }, span = { GridItemSpan(maxLineSpan) }) { book ->
                        LocalAudiobookRow(
                            book = book,
                            onClick = { onBookClick(book) },
                            onDetailsClick = { onDetailsClick(book) }
                        )
                    }
                }
            }

            if (showSeriesSortSheet) {
                SeriesSortBottomSheet(
                    currentMode = seriesSortMode,
                    onSelectMode = {
                        seriesSortMode = it
                        showSeriesSortSheet = false
                    },
                    onDismiss = { showSeriesSortSheet = false }
                )
            }
        }
        return
    }

    if (viewMode == LibraryViewMode.Grid) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 160.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = ShroviaTheme.glass.playerBar),
            horizontalArrangement = Arrangement.spacedBy(ShroviaTheme.spacing.medium),
            verticalArrangement = Arrangement.spacedBy(ShroviaTheme.spacing.xlarge)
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
            contentPadding = PaddingValues(bottom = ShroviaTheme.glass.playerBar),
            verticalArrangement = Arrangement.spacedBy(ShroviaTheme.spacing.xlarge)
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
                .padding(horizontal = ShroviaTheme.spacing.large)
                .padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Continue Listening",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = ShroviaTheme.colors.textPrimary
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
                    color = ShroviaTheme.colors.accentPrimary
                )
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = ShroviaTheme.colors.accentPrimary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = ShroviaTheme.spacing.large),
            horizontalArrangement = Arrangement.spacedBy(ShroviaTheme.spacing.small)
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
        color = ShroviaTheme.colors.bgCard,
        border = BorderStroke(1.dp, ShroviaTheme.colors.borderColor),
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
                    .background(ShroviaTheme.colors.bgSurface)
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
                    color = ShroviaTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = book.author ?: "Audiobook",
                    style = MaterialTheme.typography.labelSmall,
                    color = ShroviaTheme.colors.textMuted,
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
                            .background(ShroviaTheme.colors.textMuted.copy(alpha = 0.2f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress.coerceIn(0.02f, 1f))
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(ShroviaTheme.colors.accentSecondary)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (progress > 0f) "${(progress * 100).toInt()}%" else formatDuration(book.duration_ms),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = FontWeight.Medium,
                        color = ShroviaTheme.colors.accentSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Right: Mini Play circle button
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(ShroviaTheme.colors.accentPrimary.copy(alpha = 0.15f))
                    .border(BorderStroke(1.dp, ShroviaTheme.colors.accentPrimary.copy(alpha = 0.35f)), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Play",
                    tint = ShroviaTheme.colors.accentPrimary,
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
            .padding(horizontal = ShroviaTheme.spacing.large),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Your Books",
            style = MaterialTheme.typography.titleLarge,
            color = ShroviaTheme.colors.textPrimary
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
        Spacer(modifier = Modifier.width(ShroviaTheme.spacing.small))

        val isLight = ShroviaTheme.colors.isLightTheme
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
                color = if (isLight) Color(0xFFFBF8F3) else ShroviaTheme.colors.bgSurface,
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
                        color = ShroviaTheme.colors.textPrimary
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = ShroviaTheme.colors.textMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            DropdownMenu(
                expanded = sortExpanded,
                onDismissRequest = { sortExpanded = false },
                modifier = Modifier.background(ShroviaTheme.colors.bgElevated)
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
            .clip(RoundedCornerShape(ShroviaTheme.shapes.small))
            .combinedClickable(
                onClick = onClick,
                onLongClick = { showMenu = true }
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(ShroviaTheme.shapes.small))
                .background(ShroviaTheme.colors.bgCard)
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
                    color = ShroviaTheme.colors.bgBase.copy(alpha = 0.78f),
                    border = BorderStroke(1.dp, ShroviaTheme.colors.accentPrimary.copy(alpha = 0.6f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Offline",
                            tint = ShroviaTheme.colors.accentPrimary,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = "Offline",
                            style = MaterialTheme.typography.labelSmall,
                            color = ShroviaTheme.colors.textPrimary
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
                    color = ShroviaTheme.colors.bgBase.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, ShroviaTheme.colors.borderColor.copy(alpha = 0.5f))
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "More",
                            tint = ShroviaTheme.colors.textPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    modifier = Modifier.background(ShroviaTheme.colors.bgElevated)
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
                    color = ShroviaTheme.colors.bgBase.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, ShroviaTheme.colors.borderColor.copy(alpha = 0.5f))
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Favorite,
                            contentDescription = "Favorite",
                            tint = ShroviaTheme.colors.accentSecondary,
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
                color = ShroviaTheme.colors.bgBase.copy(alpha = 0.6f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Headphones,
                        contentDescription = null,
                        tint = ShroviaTheme.colors.textPrimary,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = formatDuration(book.duration_ms),
                        style = MaterialTheme.typography.labelSmall,
                        color = ShroviaTheme.colors.textPrimary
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
                color = ShroviaTheme.colors.bgBase.copy(alpha = 0.6f),
                border = BorderStroke(1.dp, ShroviaTheme.colors.borderColor)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Play",
                        tint = ShroviaTheme.colors.textPrimary,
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
                    .background(ShroviaTheme.colors.bgCard)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .height(3.dp)
                        .background(ShroviaTheme.colors.accentSecondary)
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
            color = ShroviaTheme.colors.textPrimary
        )
        Text(
            text = book.author ?: "Unknown Author",
            style = MaterialTheme.typography.labelSmall,
            color = ShroviaTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = formatDuration(book.duration_ms) + " · " + formatFileSize(book.file_size),
            style = MaterialTheme.typography.labelSmall,
            color = ShroviaTheme.colors.textMuted,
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
        color = ShroviaTheme.colors.bgCard,
        shape = RoundedCornerShape(ShroviaTheme.shapes.medium),
        border = BorderStroke(1.dp, ShroviaTheme.colors.borderColor)
    ) {
        Row(
            modifier = Modifier.padding(ShroviaTheme.spacing.small),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(64.dp)) {
                BookCover(
                    coverPath = book.cover_art_path,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(ShroviaTheme.shapes.small))
                )
                if (isDownloaded) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(3.dp),
                        shape = CircleShape,
                        color = ShroviaTheme.colors.bgBase.copy(alpha = 0.85f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Offline",
                            tint = ShroviaTheme.colors.accentPrimary,
                            modifier = Modifier
                                .padding(2.dp)
                                .size(13.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(ShroviaTheme.spacing.medium))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = ShroviaTheme.colors.textPrimary
                )
                Text(
                    text = book.author ?: "Unknown Author",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = ShroviaTheme.colors.textSecondary
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = formatDuration(book.duration_ms) + " · " + book.format.uppercase() + " · " + formatFileSize(book.file_size),
                    style = MaterialTheme.typography.labelSmall,
                    color = ShroviaTheme.colors.textMuted
                )
                bookProgress(book)?.let { progress ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(50))
                            .background(ShroviaTheme.colors.bgElevated)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress)
                                .height(3.dp)
                                .background(ShroviaTheme.colors.accentSecondary)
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
                        tint = ShroviaTheme.colors.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    modifier = Modifier.background(ShroviaTheme.colors.bgElevated)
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
                color = ShroviaTheme.colors.accentSecondary
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Play",
                        tint = ShroviaTheme.colors.onAccentSecondary,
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
            .padding(ShroviaTheme.spacing.xxlarge),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = ShroviaTheme.colors.textMuted
        )
        Spacer(modifier = Modifier.height(ShroviaTheme.spacing.large))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = ShroviaTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(ShroviaTheme.spacing.small))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = ShroviaTheme.colors.textSecondary,
            textAlign = TextAlign.Center
        )
        if (searchQuery.isNotBlank()) {
            Spacer(modifier = Modifier.height(ShroviaTheme.spacing.large))
            OutlinedButton(onClick = onClearSearch) {
                Text("Clear search")
            }
        }
    }
}

@Composable
private fun ScanProgressBanner(status: com.shrovia.player.repository.ScanStatus) {
    val isError = status.errorMessage != null
    val accent = if (isError) ShroviaTheme.colors.statusError else ShroviaTheme.colors.accentPrimary
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ShroviaTheme.spacing.large),
        color = accent.copy(alpha = 0.1f),
        shape = RoundedCornerShape(ShroviaTheme.shapes.medium)
    ) {
        Column(modifier = Modifier.padding(ShroviaTheme.spacing.medium)) {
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
                Spacer(modifier = Modifier.width(ShroviaTheme.spacing.small))
                Text(
                    text = if (isError) "Scan failed" else "Scanning library...",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isError) ShroviaTheme.colors.statusError else ShroviaTheme.colors.textPrimary
                )
            }
            if (status.currentPath != null) {
                Text(
                    text = status.currentPath ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    color = ShroviaTheme.colors.textMuted,
                    maxLines = 1
                )
            }
            if (isError) {
                Text(
                    text = status.errorMessage ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    color = ShroviaTheme.colors.statusError,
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
            .padding(ShroviaTheme.spacing.xxlarge),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        ShroviaLogo(size = 96.dp)
        Spacer(modifier = Modifier.height(ShroviaTheme.spacing.large))
        Text(
            text = "Your library is empty",
            style = MaterialTheme.typography.headlineSmall,
            color = ShroviaTheme.colors.textPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(ShroviaTheme.spacing.small))
        Text(
            text = "Connect a folder containing your audiobooks to start listening.",
            style = MaterialTheme.typography.bodyMedium,
            color = ShroviaTheme.colors.textSecondary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(ShroviaTheme.spacing.xlarge))
        if (isAddGated) {
            // UI-only gate: second folder blocked — show Pro hint inline, no direct folder pick.
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(ShroviaTheme.shapes.card),
                color = ShroviaTheme.colors.bgCard,
                border = BorderStroke(1.dp, ShroviaTheme.colors.accentSecondary.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = ShroviaTheme.spacing.large,
                            vertical = ShroviaTheme.spacing.medium
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(ShroviaTheme.colors.accentSecondary.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = ShroviaTheme.colors.accentSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(ShroviaTheme.spacing.small))
                    Text(
                        text = "Multi-folder is Pro — 1 folder free",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = ShroviaTheme.colors.textPrimary,
                        modifier = Modifier.weight(1f),
                        maxLines = 2
                    )
                    Spacer(modifier = Modifier.width(ShroviaTheme.spacing.small))
                    Button(
                        onClick = onProClick,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ShroviaTheme.colors.accentSecondary,
                            contentColor = ShroviaTheme.colors.onAccentSecondary
                        ),
                        shape = RoundedCornerShape(ShroviaTheme.shapes.pill),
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
                    containerColor = ShroviaTheme.colors.accentSecondary,
                    contentColor = ShroviaTheme.colors.onAccentSecondary
                ),
                shape = RoundedCornerShape(ShroviaTheme.shapes.button)
            ) {
                Text("Choose Audiobook Folder")
            }
        }
    }
}

/** "3h 5m" / "42m". Shared with the Details sheet; kept unit-tested. */
internal fun formatDuration(ms: Long): String = com.shrovia.player.util.formatDurationHm(ms)


private enum class SeriesSortMode(val shortLabel: String, val fullLabel: String) {
    Recent("Recent", "Recently Played"),
    RecentlyAdded("Added", "Recently Added"),
    AZ("A–Z", "Alphabetical (A–Z)"),
    BookCount("Count", "Book Count"),
    Unfinished("Unfinished", "Unfinished First")
}

private data class SeriesCatalogGroup(
    val name: String,
    val books: List<BookSummary>,
    val totalDurationMs: Long,
    val lastPlayedAt: Long,
    val addedAt: Long,
    val hasFavorite: Boolean,
    val hasDownloaded: Boolean,
    val isActive: Boolean,
    val hasUnfinished: Boolean
)

/**
 * Series Card with distinct physical stacked-glass rim at the top edge
 * (hinting at multiple volumes inside) and frosted book-count pill.
 */
@Composable
private fun SeriesCatalogCard(
    group: SeriesCatalogGroup,
    stackedGlassRim: Boolean = true,
    showActiveBadge: Boolean = false,
    onClick: () -> Unit
) {
    val firstBook = group.books.first()
    val cardShape = RoundedCornerShape(22.dp)
    val specularChamferBorder = BorderStroke(
        width = 1.dp,
        brush = Brush.verticalGradient(
            0.00f to Color.White.copy(alpha = 0.85f),
            0.18f to Color.White.copy(alpha = 0.22f),
            0.80f to Color.White.copy(alpha = 0.04f),
            1.00f to Color.White.copy(alpha = 0.18f)
        )
    )
    val glassBodyBrush = Brush.verticalGradient(
        0.00f to Color.White.copy(alpha = 0.20f),
        0.28f to Color(0xB3182234),
        1.00f to Color(0xE60B101A)
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        // Subtle stacked glass rim sitting strictly ABOVE the card (never overlapping cover art)
        if (stackedGlassRim) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .height(5.dp)
                    .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
                    .background(Color.White.copy(alpha = 0.16f))
                    .border(
                        width = 0.75.dp,
                        color = Color.White.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)
                    )
            )
        }
        Surface(
            onClick = onClick,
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
                            color = Color.Black.copy(alpha = 0.50f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                        ) {
                            Text(
                                text = "${group.books.size} ${if (group.books.size == 1) "Book" else "Books"}",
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
                        text = group.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (showActiveBadge) {
                            "${group.books.size} Books • Active"
                        } else {
                            firstBook.author ?: "Series Collection"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (showActiveBadge) ShroviaTheme.colors.accentSecondary else Color(0xFF94A3B8),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Local Single Book Spotlight Card: clean single-layer glass plate
 * with subtle duration + Local ✓ pill (no stacked rim, no book-count badge).
 */
@Composable
private fun LocalSingleSpotlightCard(
    book: BookSummary,
    onClick: () -> Unit
) {
    val cardShape = RoundedCornerShape(22.dp)
    val glassBorder = BorderStroke(
        width = 1.dp,
        brush = Brush.verticalGradient(
            0.00f to ShroviaTheme.colors.accentSecondary.copy(alpha = 0.65f),
            0.25f to Color.White.copy(alpha = 0.20f),
            1.00f to Color.White.copy(alpha = 0.14f)
        )
    )
    val glassBodyBrush = Brush.verticalGradient(
        0.00f to Color.White.copy(alpha = 0.16f),
        0.28f to Color(0xB3182234),
        1.00f to Color(0xE60B101A)
    )
    Surface(
        onClick = onClick,
        shape = cardShape,
        color = Color.Transparent,
        border = glassBorder,
        modifier = Modifier
            .fillMaxWidth()
            .shadow(10.dp, cardShape, ambientColor = Color.Black.copy(alpha = 0.45f))
            .clip(cardShape)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(glassBodyBrush)
        ) {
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
                        coverPath = book.cover_art_path,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${formatDuration(book.duration_ms)} • Local ✓",
                    style = MaterialTheme.typography.labelSmall,
                    color = ShroviaTheme.colors.accentSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SeriesCatalogRow(
    group: SeriesCatalogGroup,
    onClick: () -> Unit
) {
    val firstBook = group.books.first()
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BookCover(
                coverPath = firstBook.cover_art_path,
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(10.dp))
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = group.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = ShroviaTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${group.books.size} ${if (group.books.size == 1) "Book" else "Books"} • ${formatDuration(group.totalDurationMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ShroviaTheme.colors.textSecondary,
                    maxLines = 1
                )
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = ShroviaTheme.colors.textMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * Compact horizontal glass row for standalone Local Audiobooks,
 * contrasting visually against the 2-column Series cards above.
 */
@Composable
private fun LocalAudiobookRow(
    book: BookSummary,
    onClick: () -> Unit,
    onDetailsClick: () -> Unit
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BookCover(
                coverPath = book.cover_art_path,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(10.dp))
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = listOfNotNull(book.title, book.author).joinToString(" • "),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = ShroviaTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                val ext = book.file_path.substringAfterLast('.', "M4B").substringBefore('?').uppercase()
                Text(
                    text = "${formatDuration(book.duration_ms)} • $ext • ${formatFileSize(book.file_size)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ShroviaTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                onClick = onDetailsClick,
                shape = RoundedCornerShape(50),
                color = ShroviaTheme.colors.accentSecondary.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, ShroviaTheme.colors.accentSecondary.copy(alpha = 0.45f))
            ) {
                Text(
                    text = "Local ✓",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = ShroviaTheme.colors.accentSecondary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeriesSortBottomSheet(
    currentMode: SeriesSortMode,
    onSelectMode: (SeriesSortMode) -> Unit,
    onDismiss: () -> Unit
) {
    val haptics = rememberShroviaHaptics()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ShroviaTheme.colors.bgElevated,
        contentColor = ShroviaTheme.colors.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Sort Series",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = ShroviaTheme.colors.textPrimary,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            SeriesSortMode.entries.forEach { mode ->
                val selected = mode == currentMode
                val itemShape = RoundedCornerShape(14.dp)
                Surface(
                    onClick = {
                        haptics.lightTick()
                        onSelectMode(mode)
                    },
                    shape = itemShape,
                    color = Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .frostedGlassPill(shape = itemShape, active = selected)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = mode.fullLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) ShroviaTheme.colors.accentSecondary else ShroviaTheme.colors.textPrimary
                        )
                        if (selected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = ShroviaTheme.colors.accentSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
