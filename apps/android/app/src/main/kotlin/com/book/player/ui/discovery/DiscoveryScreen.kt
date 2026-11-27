package com.book.player.ui.discovery

import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import com.book.player.discovery.BookDetailsState
import com.book.player.discovery.DiscoverSubPage
import com.book.player.discovery.DiscoveryBook
import com.book.player.discovery.DiscoveryKeys
import com.book.player.discovery.DiscoveryPlugins
import com.book.player.discovery.DiscoveryViewModel
import com.book.player.discovery.DownloadUiState
import com.book.player.discovery.catalog.CatalogBook
import com.book.player.discovery.catalog.CreatorProfile
import com.book.player.discovery.catalog.ReleaseFormat
import com.book.player.discovery.catalog.ResolvedRelease
import com.book.player.discovery.catalog.SeriesContinuation
import com.book.player.discovery.download.ArchiveFiles
import com.book.player.ui.components.GlassCard
import com.book.player.ui.theme.BookPlayerTheme

/**
 * Production Discover & Search Screen:
 * - Decoupled Two-Tier Architecture (Tier 1 Public Catalog & Discover Hub + Tier 2 RaveBSD Audio Resolver).
 * - Guaranteed Zero Repetition across all shelves.
 * - Hardware / Gesture Back navigation returns safely to Discover Hub.
 */
@Composable
fun DiscoveryScreen(
    viewModel: DiscoveryViewModel,
    enabledPluginIds: Set<String>,
    onOpenPlugins: () -> Unit,
    onPickFolder: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val downloads by viewModel.downloads.collectAsState()
    val confirm by viewModel.confirm.collectAsState()
    val details by viewModel.details.collectAsState()

    // Hardware and gesture back handler returns from book page, subpage or search to hub
    BackHandler(enabled = uiState.selectedBookPage != null) {
        viewModel.closeBookPage()
    }

    BackHandler(enabled = uiState.selectedBookPage == null && uiState.activeSubPage != null) {
        viewModel.closeSubPage()
    }

    BackHandler(enabled = uiState.selectedBookPage == null && uiState.isSearching && uiState.activeSubPage == null) {
        viewModel.exitSearch()
    }

    // Sources the user enabled
    val searchable = DiscoveryPlugins.CLEAN.filter { plugin ->
        plugin.id in enabledPluginIds &&
            (!plugin.needsPairing || plugin.id == DiscoveryKeys.PLUGIN_RAVEBSD)
    }
    val bridgeOn = DiscoveryKeys.PLUGIN_BRIDGE in enabledPluginIds

    val selected = uiState.selectedSource.takeIf { id ->
        searchable.any { it.id == id } || (bridgeOn && id == DiscoveryKeys.PLUGIN_BRIDGE)
    } ?: searchable.firstOrNull()?.id ?: DiscoveryKeys.PLUGIN_LIBEX

    LaunchedEffect(selected) { viewModel.onSourceSelected(selected) }

    LaunchedEffect(uiState.snackbarMessage) {
        if (uiState.snackbarMessage != null) {
            delay(4000)
            viewModel.clearSnackbarMessage()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (uiState.selectedBookPage != null) {
            val selectedBook = uiState.selectedBookPage!!
            val isSaved = uiState.savedBooks.any { it.id == selectedBook.id }
            BookPageScreen(
                book = selectedBook,
                isSaved = isSaved,
                feed = uiState.discoverFeed,
                onBack = viewModel::closeBookPage,
                onFindAudio = { viewModel.resolveBookAudio(selectedBook) },
                onToggleSave = { viewModel.toggleSaveBook(selectedBook) },
                onMarkAsListened = { viewModel.markAsListened(selectedBook) },
                onHideBook = { viewModel.hideBook(selectedBook) },
                onSelectConnectedBook = viewModel::openBookPage,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = BookPlayerTheme.spacing.large)
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = BookPlayerTheme.spacing.medium)
                    .padding(top = BookPlayerTheme.spacing.large)
            ) {
                if (uiState.activeSubPage != null) {
                    if (uiState.activeSubPage == com.book.player.discovery.DiscoverSubPage.NEO_FIND) {
                        NeoFindView(
                            uiState = uiState,
                            onBack = viewModel::closeSubPage,
                            onSelectGenre = viewModel::selectNeoFindGenre,
                            onTogglePersonalization = viewModel::toggleNeoFindPersonalization,
                            onQueryChange = viewModel::onNeoFindQueryChanged,
                            onSearch = viewModel::executeNeoFindSearch,
                            onBookClick = viewModel::openBookPage,
                            onResolveAudio = viewModel::resolveBookAudio,
                            onToggleSave = viewModel::toggleSaveBook,
                            onMarkAsListened = viewModel::markAsListened,
                            onHideBook = viewModel::hideBook
                        )
                    } else {
                        DiscoverSubPageView(
                            subPage = uiState.activeSubPage!!,
                            feed = uiState.discoverFeed,
                            savedBooks = uiState.savedBooks,
                            onBack = viewModel::closeSubPage,
                            onSwitchSubPage = viewModel::openSubPage,
                            onResolveAudio = viewModel::resolveBookAudio,
                            onToggleSave = viewModel::toggleSaveBook,
                            onMarkAsListened = viewModel::markAsListened,
                            onHideBook = viewModel::hideBook
                        )
                    }
                } else if (uiState.isSearching) {
                SearchTopBar(
                    query = uiState.query,
                    onQueryChange = viewModel::onQueryChanged,
                    onSearch = viewModel::search,
                    onBack = viewModel::exitSearch,
                    onClear = { viewModel.onQueryChanged("") }
                )

                Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.small))

                // Source Filter Chips
                SourceFilterChips(
                    searchable = searchable,
                    bridgeOn = bridgeOn,
                    selected = selected,
                    onSelectSource = viewModel::onSourceSelected
                )

                Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.medium))

                // Search Results List
                SearchResultsView(
                    uiState = uiState,
                    downloads = downloads,
                    onBookClick = viewModel::onBookClick,
                    onDownloadClick = { book -> viewModel.onDownloadClick(book, onPickFolder) },
                    onDismissDownloadState = viewModel::dismissDownloadState,
                    onCatalogBookClick = viewModel::resolveBookAudio
                )
            } else {
                // The live Neo-Find engine is the Discover front page:
                // instant search, dynamic genre chips, and a cover-first grid
                // scored against the user's real library.
                NeoFindView(
                    uiState = uiState,
                    embedded = true,
                    onBack = {},
                    onSelectGenre = viewModel::selectNeoFindGenre,
                    onTogglePersonalization = viewModel::toggleNeoFindPersonalization,
                    onQueryChange = viewModel::onNeoFindQueryChanged,
                    onSearch = viewModel::executeNeoFindSearch,
                    onBookClick = viewModel::openBookPage,
                    onResolveAudio = viewModel::resolveBookAudio,
                    onToggleSave = viewModel::toggleSaveBook,
                    onMarkAsListened = viewModel::markAsListened,
                    onHideBook = viewModel::hideBook,
                    onRetry = viewModel::retryNeoFind,
                    onRefresh = viewModel::refreshDiscover,
                    onOpenSourceSearch = { viewModel.startSearch() }
                )
            }
        }
    }

    // ---- Sheets and Dialogs ----

        // Tier 2 Scored Release Candidate Sheet
        uiState.resolvingBook?.let { resolvingBook ->
            CandidateReleasesSheet(
                book = resolvingBook,
                candidates = uiState.candidateReleases,
                isLoading = uiState.isResolving,
                onDismiss = viewModel::dismissResolving
            )
        }

        // Archive.org / LibriVox Confirm Download Dialog
        confirm?.let { pending ->
            AlertDialog(
                onDismissRequest = viewModel::dismissConfirm,
                containerColor = BookPlayerTheme.colors.bgElevated,
                shape = RoundedCornerShape(BookPlayerTheme.shapes.dialog),
                title = {
                    Text(
                        text = "Download to library?",
                        style = MaterialTheme.typography.titleMedium,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                },
                text = {
                    Text(
                        text = "${pending.book.title}\n${pending.file.name} · ${pending.sizeLabel}\n\nSaves into your library folder and appears in Library when the scan finishes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textSecondary
                    )
                },
                confirmButton = {
                    TextButton(onClick = viewModel::confirmDownload) {
                        Text("Download", color = BookPlayerTheme.colors.accentPrimary, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::dismissConfirm) {
                        Text("Not now", color = BookPlayerTheme.colors.textSecondary)
                    }
                }
            )
        }

        // Legacy RaveBSD Direct Link Resolver Sheet
        details?.let { state ->
            RavebsdDetailsSheet(
                state = state,
                onDismiss = viewModel::dismissDetails,
                onRetry = { viewModel.onBookClick(state.book) }
            )
        }

    // Floating Undo Dismiss Snackbar
    AnimatedVisibility(
        visible = uiState.snackbarMessage != null,
        enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 }),
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = BookPlayerTheme.glass.playerBar + 12.dp)
            .padding(horizontal = 16.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = BookPlayerTheme.colors.bgElevated,
            tonalElevation = 6.dp,
            shadowElevation = 8.dp,
            border = BorderStroke(1.dp, BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.35f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = uiState.snackbarMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = BookPlayerTheme.colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(12.dp))
                TextButton(
                    onClick = viewModel::undoLastDismiss,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "UNDO",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = BookPlayerTheme.colors.accentPrimary
                    )
                }
            }
        }
    }
}
}

// -----------------------------------------------------------------------------
// Top Bars
// -----------------------------------------------------------------------------

@Composable
private fun DiscoverHubTopBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onStartSearch: () -> Unit,
    onRefresh: () -> Unit = {}
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Discover",
                    style = BookPlayerTheme.typography.serifHeader,
                    color = BookPlayerTheme.colors.textPrimary
                )
                Text(
                    text = "Curated audiobooks, voices & series",
                    style = MaterialTheme.typography.bodyMedium,
                    color = BookPlayerTheme.colors.textMuted
                )
            }
            IconButton(onClick = onRefresh) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Refresh catalog",
                    tint = BookPlayerTheme.colors.textSecondary
                )
            }
        }
        Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.medium))

        // Large Search Affordance Field
        TextField(
            value = query,
            onValueChange = {
                onQueryChange(it)
                if (it.isNotEmpty()) onStartSearch()
            },
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text(
                    text = "Search titles, narrators, authors, series…",
                    color = BookPlayerTheme.colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.accentPrimary
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onStartSearch() }),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = BookPlayerTheme.colors.bgCard,
                unfocusedContainerColor = BookPlayerTheme.colors.bgCard,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                focusedTextColor = BookPlayerTheme.colors.textPrimary,
                unfocusedTextColor = BookPlayerTheme.colors.textPrimary,
                cursorColor = BookPlayerTheme.colors.accentPrimary
            )
        )
    }
}

@Composable
private fun SearchTopBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onBack: () -> Unit,
    onClear: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.Default.ArrowBack,
                contentDescription = "Back to Discover Hub",
                tint = BookPlayerTheme.colors.textPrimary
            )
        }

        TextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.weight(1f),
            placeholder = {
                Text(
                    text = "Search titles or authors…",
                    color = BookPlayerTheme.colors.textMuted,
                    maxLines = 1
                )
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = onClear) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear search",
                            tint = BookPlayerTheme.colors.textMuted
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = BookPlayerTheme.colors.bgCard,
                unfocusedContainerColor = BookPlayerTheme.colors.bgCard,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                focusedTextColor = BookPlayerTheme.colors.textPrimary,
                unfocusedTextColor = BookPlayerTheme.colors.textPrimary,
                cursorColor = BookPlayerTheme.colors.accentPrimary
            )
        )
    }
}

@Composable
private fun SourceFilterChips(
    searchable: List<com.book.player.discovery.DiscoveryPluginMeta>,
    bridgeOn: Boolean,
    selected: String,
    onSelectSource: (String) -> Unit
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(searchable, key = { it.id }) { plugin ->
            val isSelected = selected == plugin.id
            Surface(
                onClick = { onSelectSource(plugin.id) },
                shape = RoundedCornerShape(50),
                color = if (isSelected) BookPlayerTheme.colors.accentSecondary
                else BookPlayerTheme.colors.bgCard
            ) {
                Text(
                    text = plugin.displayName,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) BookPlayerTheme.colors.onAccentSecondary else BookPlayerTheme.colors.textSecondary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }
    }
}

// -----------------------------------------------------------------------------
// Discover Hub Content (Zero Duplicate Shelves)
// -----------------------------------------------------------------------------

@Composable
private fun DiscoverHubContent(
    feed: com.book.player.discovery.catalog.DiscoverFeed?,
    savedBooks: List<CatalogBook>,
    playingPreviewUrl: String?,
    isPreviewPlaying: Boolean,
    onPlayVoiceSample: (String?) -> Unit,
    onResolveAudio: (CatalogBook) -> Unit,
    onToggleSave: (CatalogBook) -> Unit,
    onSelectNarrator: (String) -> Unit,
    onSelectAuthor: (String) -> Unit,
    onOpenSubPage: (com.book.player.discovery.DiscoverSubPage) -> Unit,
    onMarkAsListened: (CatalogBook) -> Unit,
    onHideBook: (CatalogBook) -> Unit
) {
    val heroes = feed?.heroSpotlight.orEmpty()
    val continuations = feed?.seriesContinuations.orEmpty()
    val connected = feed?.connectedReads.orEmpty()
    val narrators = feed?.topNarrators.orEmpty()
    val authors = feed?.topAuthors.orEmpty()

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(22.dp),
        contentPadding = PaddingValues(bottom = BookPlayerTheme.glass.playerBar + 24.dp)
    ) {
        // 1. Hero Spotlight Carousel
        if (heroes.isNotEmpty()) {
            item(key = "hero_spotlight", contentType = "hero") {
                HeroSpotlightShelf(
                    heroes = heroes,
                    savedBooks = savedBooks,
                    playingPreviewUrl = playingPreviewUrl,
                    isPreviewPlaying = isPreviewPlaying,
                    onPlayVoiceSample = onPlayVoiceSample,
                    onResolveAudio = onResolveAudio,
                    onToggleSave = onToggleSave,
                    onMarkAsListened = onMarkAsListened,
                    onHideBook = onHideBook
                )
            }
        }

        // 2. Series Progression Shelf (Next In Series)
        if (continuations.isNotEmpty()) {
            item(key = "series_continuations", contentType = "series") {
                SeriesProgressionShelf(
                    continuations = continuations,
                    savedBooks = savedBooks,
                    onFindAudio = onResolveAudio,
                    onToggleSave = onToggleSave,
                    onSeeAll = { onOpenSubPage(com.book.player.discovery.DiscoverSubPage.SERIES_SAGAS) },
                    onMarkAsListened = onMarkAsListened,
                    onHideBook = onHideBook
                )
            }
        }

        // 3. Connected Reads Shelf
        if (connected.isNotEmpty()) {
            item(key = "connected_reads", contentType = "connected") {
                ConnectedReadsShelf(
                    books = connected,
                    savedBooks = savedBooks,
                    onBookClick = onResolveAudio,
                    onToggleSave = onToggleSave,
                    onSeeAll = { onOpenSubPage(com.book.player.discovery.DiscoverSubPage.CONNECTED_READS) },
                    onMarkAsListened = onMarkAsListened,
                    onHideBook = onHideBook
                )
            }
        }

        // 4. Master Narrators Row (Circular Avatars - No Duplicate Covers!)
        if (narrators.isNotEmpty()) {
            item(key = "master_narrators", contentType = "narrators") {
                MasterNarratorsRow(
                    narrators = narrators,
                    onNarratorClick = onSelectNarrator
                )
            }
        }

        // 5. Author Spotlight Row
        if (authors.isNotEmpty()) {
            item(key = "author_spotlight", contentType = "authors") {
                AuthorSpotlightRow(
                    authors = authors,
                    onAuthorClick = onSelectAuthor
                )
            }
        }

        // 5.5 Neo-Find Experimental Lab Launcher Banner
        item(key = "neo_find_launcher", contentType = "banner") {
            NeoFindLauncherBanner(
                onLaunch = { onOpenSubPage(com.book.player.discovery.DiscoverSubPage.NEO_FIND) }
            )
        }

        // 6. Saved / Wishlist Audiobooks Shelf
        if (savedBooks.isNotEmpty()) {
            item(key = "saved_discoveries", contentType = "saved") {
                SavedDiscoveriesShelf(
                    books = savedBooks,
                    onBookClick = onResolveAudio,
                    onRemove = onToggleSave
                )
            }
        }
    }
}

// -----------------------------------------------------------------------------
// Shelf 1: Hero Spotlight Carousel / Card
// -----------------------------------------------------------------------------

@Composable
private fun HeroSpotlightShelf(
    heroes: List<CatalogBook>,
    savedBooks: List<CatalogBook>,
    playingPreviewUrl: String?,
    isPreviewPlaying: Boolean,
    onPlayVoiceSample: (String?) -> Unit,
    onResolveAudio: (CatalogBook) -> Unit,
    onToggleSave: (CatalogBook) -> Unit,
    onMarkAsListened: (CatalogBook) -> Unit,
    onHideBook: (CatalogBook) -> Unit
) {
    if (heroes.isEmpty()) return

    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "FEATURED SPOTLIGHT",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = BookPlayerTheme.colors.accentPrimary,
                letterSpacing = 1.sp
            )

            if (heroes.size > 1) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.15f)
                ) {
                    Text(
                        text = "${heroes.size} Curated",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = BookPlayerTheme.colors.accentPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (heroes.size == 1) {
            val hero = heroes.first()
            HeroSpotlightCard(
                book = hero,
                isSaved = savedBooks.any { it.id == hero.id },
                isPlayingSample = isPreviewPlaying && playingPreviewUrl == hero.sampleAudioUrl,
                onPlaySample = { onPlayVoiceSample(hero.sampleAudioUrl) },
                onFindAudio = { onResolveAudio(hero) },
                onToggleSave = { onToggleSave(hero) },
                onMarkAsListened = { onMarkAsListened(hero) },
                onHideBook = { onHideBook(hero) },
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(horizontal = 2.dp)
            ) {
                items(heroes, key = { it.id }, contentType = { "hero_spotlight" }) { hero ->
                    HeroSpotlightCard(
                        book = hero,
                        isSaved = savedBooks.any { it.id == hero.id },
                        isPlayingSample = isPreviewPlaying && playingPreviewUrl == hero.sampleAudioUrl,
                        onPlaySample = { onPlayVoiceSample(hero.sampleAudioUrl) },
                        onFindAudio = { onResolveAudio(hero) },
                        onToggleSave = { onToggleSave(hero) },
                        onMarkAsListened = { onMarkAsListened(hero) },
                        onHideBook = { onHideBook(hero) },
                        modifier = Modifier.width(325.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun BookCardOverflowMenu(
    bookTitle: String,
    isSaved: Boolean = false,
    onToggleSave: (() -> Unit)? = null,
    onMarkAsListened: () -> Unit,
    onHideBook: () -> Unit,
    modifier: Modifier = Modifier,
    isInTopBar: Boolean = false
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        if (isInTopBar) {
            IconButton(
                onClick = { expanded = true },
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(BookPlayerTheme.colors.bgElevated)
            ) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = "Options for $bookTitle",
                    tint = BookPlayerTheme.colors.textPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        } else {
            IconButton(
                onClick = { expanded = true },
                modifier = Modifier
                    .size(28.dp)
                    .background(
                        if (BookPlayerTheme.colors.isLightTheme) Color.Black.copy(alpha = 0.42f)
                        else Color.Black.copy(alpha = 0.58f),
                        CircleShape
                    )
            ) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = "Options for $bookTitle",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .background(BookPlayerTheme.colors.bgElevated)
                .border(1.dp, BookPlayerTheme.colors.borderColor, RoundedCornerShape(12.dp))
        ) {
            if (onToggleSave != null) {
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = if (isSaved) "Remove from Wishlist" else "Save to Wishlist",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = if (isSaved) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.textPrimary
                            )
                            Text(
                                text = if (isSaved) "Remove from your saved shelf" else "Keep in wishlist to find later",
                                style = MaterialTheme.typography.labelSmall,
                                color = BookPlayerTheme.colors.textMuted
                            )
                        }
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = if (isSaved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            contentDescription = null,
                            tint = if (isSaved) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    onClick = {
                        expanded = false
                        onToggleSave()
                    }
                )

                Divider(color = BookPlayerTheme.colors.borderColor.copy(alpha = 0.4f))
            }

            DropdownMenuItem(
                text = {
                    Column {
                        Text(
                            text = "Mark as Already Listened",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = BookPlayerTheme.colors.textPrimary
                        )
                        Text(
                            text = "Hides book & advances saga to next sequel",
                            style = MaterialTheme.typography.labelSmall,
                            color = BookPlayerTheme.colors.textMuted
                        )
                    }
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = BookPlayerTheme.colors.statusSuccess,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    expanded = false
                    onMarkAsListened()
                }
            )

            Divider(color = BookPlayerTheme.colors.borderColor.copy(alpha = 0.4f))

            DropdownMenuItem(
                text = {
                    Column {
                        Text(
                            text = "Don't Recommend Again",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = BookPlayerTheme.colors.textPrimary
                        )
                        Text(
                            text = "Hide completely from Discover Hub",
                            style = MaterialTheme.typography.labelSmall,
                            color = BookPlayerTheme.colors.textMuted
                        )
                    }
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.VisibilityOff,
                        contentDescription = null,
                        tint = BookPlayerTheme.colors.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    expanded = false
                    onHideBook()
                }
            )
        }
    }
}

@Composable
private fun HeroSpotlightCard(
    book: CatalogBook,
    isSaved: Boolean,
    isPlayingSample: Boolean,
    onPlaySample: () -> Unit,
    onFindAudio: () -> Unit,
    onToggleSave: () -> Unit,
    onMarkAsListened: () -> Unit,
    onHideBook: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
    ) {
        Column(modifier = Modifier.padding(BookPlayerTheme.spacing.large)) {
            // Pill tag
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.15f)
                ) {
                    Text(
                        text = "FEATURED SPOTLIGHT",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = BookPlayerTheme.colors.accentPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                BookCardOverflowMenu(
                    bookTitle = book.title,
                    isSaved = isSaved,
                    onToggleSave = onToggleSave,
                    onMarkAsListened = onMarkAsListened,
                    onHideBook = onHideBook
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                // High-res cover container with fallback
                Box(
                    modifier = Modifier
                        .size(110.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(BookPlayerTheme.colors.bgCard),
                    contentAlignment = Alignment.Center
                ) {
                    if (book.coverUrl != null) {
                        AsyncImage(
                            model = book.coverUrl,
                            contentDescription = book.title,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.AutoStories,
                            contentDescription = null,
                            tint = BookPlayerTheme.colors.accentPrimary,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = BookPlayerTheme.colors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = book.author,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = BookPlayerTheme.colors.textSecondary
                    )

                    if (book.narrator != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = null,
                                tint = BookPlayerTheme.colors.accentSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Voiced by ${book.narrator}",
                                style = MaterialTheme.typography.bodySmall,
                                color = BookPlayerTheme.colors.accentSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (book.rating != null && book.rating > 0) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = Color(0xFFFFB300),
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = String.format("%.1f", book.rating),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = BookPlayerTheme.colors.textSecondary
                            )
                        }
                    }

                    if (book.recommendationReason != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = BookPlayerTheme.colors.accentPrimary,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = book.recommendationReason,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = BookPlayerTheme.colors.accentPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (book.description.isNotBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = book.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = BookPlayerTheme.colors.textMuted,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (book.sampleAudioUrl != null) {
                    OutlinedButton(
                        onClick = onPlaySample,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = BookPlayerTheme.colors.accentPrimary
                        )
                    ) {
                        Icon(
                            imageVector = if (isPlayingSample) Icons.Default.Pause else Icons.Default.GraphicEq,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isPlayingSample) "Pause Audition" else "Audition (30s)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Button(
                    onClick = onFindAudio,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BookPlayerTheme.colors.accentPrimary,
                        contentColor = BookPlayerTheme.colors.onAccentPrimary
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Find Audio",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// Shelf 2: Series Progression Teaser Shelf (Hub Preview)
// -----------------------------------------------------------------------------

@Composable
private fun SeriesProgressionShelf(
    continuations: List<SeriesContinuation>,
    savedBooks: List<CatalogBook> = emptyList(),
    onFindAudio: (CatalogBook) -> Unit,
    onToggleSave: ((CatalogBook) -> Unit)? = null,
    onSeeAll: () -> Unit,
    onMarkAsListened: (CatalogBook) -> Unit,
    onHideBook: (CatalogBook) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "CONTINUE YOUR SAGA",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = BookPlayerTheme.colors.accentSecondary,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "Next chapters for your series",
                    style = MaterialTheme.typography.bodySmall,
                    color = BookPlayerTheme.colors.textMuted
                )
            }

            TextButton(
                onClick = onSeeAll,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "See All (${continuations.size}) ›",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = BookPlayerTheme.colors.accentSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = 2.dp)
        ) {
            items(
                items = continuations.take(5),
                key = { "${it.seriesName}_${it.nextBook.id}" },
                contentType = { "series_teaser" }
            ) { cont ->
                val isSaved = savedBooks.any { it.id == cont.nextBook.id }
                SeriesTeaserCard(
                    cont = cont,
                    isSaved = isSaved,
                    onClick = { onFindAudio(cont.nextBook) },
                    onToggleSave = if (onToggleSave != null) { { onToggleSave(cont.nextBook) } } else null,
                    onMarkAsListened = { onMarkAsListened(cont.nextBook) },
                    onHideBook = { onHideBook(cont.nextBook) }
                )
            }

            if (continuations.size > 5) {
                item(key = "see_more_sagas") {
                    SeeMoreCard(
                        remainingCount = continuations.size - 5,
                        label = "more series",
                        onClick = onSeeAll
                    )
                }
            }
        }
    }
}

@Composable
private fun SeriesTeaserCard(
    cont: SeriesContinuation,
    isSaved: Boolean = false,
    onClick: () -> Unit,
    onToggleSave: (() -> Unit)? = null,
    onMarkAsListened: () -> Unit,
    onHideBook: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(135.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(135.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(BookPlayerTheme.colors.bgCard)
        ) {
            if (cont.nextBook.coverUrl != null) {
                AsyncImage(
                    model = cont.nextBook.coverUrl,
                    contentDescription = cont.nextBook.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.AutoStories,
                        contentDescription = null,
                        tint = BookPlayerTheme.colors.accentSecondary,
                        modifier = Modifier.size(36.dp)
                    )
                }
            }

            // Book N: Next Up pill in top-start corner
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = Color.Black.copy(alpha = 0.72f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(5.dp)
            ) {
                Text(
                    text = "Book ${cont.position}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    fontWeight = FontWeight.Bold,
                    color = BookPlayerTheme.colors.accentSecondary,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }

            // Subtle Wishlist badge if saved
            if (isSaved) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.22f),
                    border = BorderStroke(1.dp, BookPlayerTheme.colors.accentPrimary),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Bookmark,
                        contentDescription = "Saved to Wishlist",
                        tint = BookPlayerTheme.colors.accentPrimary,
                        modifier = Modifier.padding(2.dp).size(12.dp)
                    )
                }
            }

            // Consolidated single 3-dots overflow menu in top-end corner
            BookCardOverflowMenu(
                bookTitle = cont.nextBook.title,
                isSaved = isSaved,
                onToggleSave = onToggleSave,
                onMarkAsListened = onMarkAsListened,
                onHideBook = onHideBook,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = cont.nextBook.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = BookPlayerTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "After ${cont.currentBookTitle}",
            style = MaterialTheme.typography.labelSmall,
            color = BookPlayerTheme.colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (cont.nextBook.recommendationReason != null) {
            Text(
                text = "✨ ${cont.nextBook.recommendationReason}",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = BookPlayerTheme.colors.accentSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        } else if (cont.nextBook.narrator != null) {
            Text(
                text = "🎙 ${cont.nextBook.narrator}",
                style = MaterialTheme.typography.labelSmall,
                color = BookPlayerTheme.colors.accentSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SeeMoreCard(
    remainingCount: Int,
    label: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(135.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(BookPlayerTheme.colors.bgElevated)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ArrowForward,
                contentDescription = null,
                tint = BookPlayerTheme.colors.accentPrimary,
                modifier = Modifier.size(26.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "+$remainingCount $label",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = BookPlayerTheme.colors.textPrimary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "Tap to view",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = BookPlayerTheme.colors.textMuted
            )
        }
    }
}

// -----------------------------------------------------------------------------
// Shelf 3: Connected Reads Shelf (Hub Preview)
// -----------------------------------------------------------------------------

@Composable
private fun ConnectedReadsShelf(
    books: List<CatalogBook>,
    savedBooks: List<CatalogBook>,
    onBookClick: (CatalogBook) -> Unit,
    onToggleSave: (CatalogBook) -> Unit,
    onSeeAll: () -> Unit,
    onMarkAsListened: (CatalogBook) -> Unit,
    onHideBook: (CatalogBook) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "CONNECTED READS",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = BookPlayerTheme.colors.textSecondary,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "Curated for your library",
                    style = MaterialTheme.typography.bodySmall,
                    color = BookPlayerTheme.colors.textMuted
                )
            }

            TextButton(
                onClick = onSeeAll,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "See All (${books.size}) ›",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = BookPlayerTheme.colors.accentPrimary
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = 2.dp)
        ) {
            items(books.take(5), key = { it.id }, contentType = { "connected_card" }) { book ->
                val isSaved = savedBooks.any { it.id == book.id }
                ConnectedBookCard(
                    book = book,
                    isSaved = isSaved,
                    onClick = { onBookClick(book) },
                    onToggleSave = { onToggleSave(book) },
                    onMarkAsListened = { onMarkAsListened(book) },
                    onHideBook = { onHideBook(book) }
                )
            }

            if (books.size > 5) {
                item(key = "see_more_connected") {
                    SeeMoreCard(
                        remainingCount = books.size - 5,
                        label = "more books",
                        onClick = onSeeAll
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectedBookCard(
    book: CatalogBook,
    isSaved: Boolean,
    onClick: () -> Unit,
    onToggleSave: () -> Unit,
    onMarkAsListened: () -> Unit = {},
    onHideBook: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .width(135.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(135.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(BookPlayerTheme.colors.bgCard)
        ) {
            if (book.coverUrl != null) {
                AsyncImage(
                    model = book.coverUrl,
                    contentDescription = book.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.AutoStories,
                        contentDescription = null,
                        tint = BookPlayerTheme.colors.textMuted,
                        modifier = Modifier.size(36.dp)
                    )
                }
            }

            // Genre badge overlay on cover bottom-left
            if (book.genre != null) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(5.dp)
                ) {
                    Text(
                        text = book.genre,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = Color.White.copy(alpha = 0.95f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }

            // Subtle Wishlist badge if saved
            if (isSaved) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.22f),
                    border = BorderStroke(1.dp, BookPlayerTheme.colors.accentPrimary),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Bookmark,
                        contentDescription = "Saved to Wishlist",
                        tint = BookPlayerTheme.colors.accentPrimary,
                        modifier = Modifier.padding(2.dp).size(12.dp)
                    )
                }
            }

            // Single Consolidated 3-Dots Menu at Top-End
            BookCardOverflowMenu(
                bookTitle = book.title,
                isSaved = isSaved,
                onToggleSave = onToggleSave,
                onMarkAsListened = onMarkAsListened,
                onHideBook = onHideBook,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = book.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = BookPlayerTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = book.author,
            style = MaterialTheme.typography.labelSmall,
            color = BookPlayerTheme.colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (book.recommendationReason != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 2.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.accentPrimary,
                    modifier = Modifier.size(10.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = book.recommendationReason,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    fontWeight = FontWeight.Medium,
                    color = BookPlayerTheme.colors.accentPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else if (book.narrator != null) {
            Text(
                text = "🎙 ${book.narrator}",
                style = MaterialTheme.typography.labelSmall,
                color = BookPlayerTheme.colors.accentSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// -----------------------------------------------------------------------------
// Dedicated Full-Page View: Sagas & Connected Exploration (No Pager Conflict)
// -----------------------------------------------------------------------------

@Composable
private fun DiscoverSubPageView(
    subPage: DiscoverSubPage,
    feed: com.book.player.discovery.catalog.DiscoverFeed?,
    savedBooks: List<CatalogBook>,
    onBack: () -> Unit,
    onSwitchSubPage: (DiscoverSubPage) -> Unit,
    onResolveAudio: (CatalogBook) -> Unit,
    onToggleSave: (CatalogBook) -> Unit,
    onMarkAsListened: (CatalogBook) -> Unit,
    onHideBook: (CatalogBook) -> Unit
) {
    val continuations = feed?.seriesContinuations.orEmpty()
    val connected = feed?.connectedReads.orEmpty()

    Column(modifier = Modifier.fillMaxSize()) {
        // 1. Navigation Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(BookPlayerTheme.colors.bgElevated)
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = "Back to Discover Hub",
                    tint = BookPlayerTheme.colors.textPrimary
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = if (subPage == DiscoverSubPage.SERIES_SAGAS) "Continue Your Saga" else "Connected Reads",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = BookPlayerTheme.colors.textPrimary
                )
                Text(
                    text = if (subPage == DiscoverSubPage.SERIES_SAGAS)
                        "${continuations.size} direct sequels for your library"
                    else
                        "${connected.size} recommendations tailored to your taste",
                    style = MaterialTheme.typography.bodySmall,
                    color = BookPlayerTheme.colors.textMuted
                )
            }
        }

        // 2. Tab Switcher Pills between Sagas and Connected
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val isSagas = subPage == DiscoverSubPage.SERIES_SAGAS
            Surface(
                shape = RoundedCornerShape(50),
                color = if (isSagas) BookPlayerTheme.colors.accentSecondary else BookPlayerTheme.colors.bgElevated,
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSwitchSubPage(DiscoverSubPage.SERIES_SAGAS) }
            ) {
                Text(
                    text = "Series Sagas (${continuations.size})",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isSagas) BookPlayerTheme.colors.onAccentSecondary else BookPlayerTheme.colors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(vertical = 10.dp)
                )
            }

            Surface(
                shape = RoundedCornerShape(50),
                color = if (!isSagas) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.bgElevated,
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSwitchSubPage(DiscoverSubPage.CONNECTED_READS) }
            ) {
                Text(
                    text = "Connected (${connected.size})",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (!isSagas) BookPlayerTheme.colors.onAccentPrimary else BookPlayerTheme.colors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(vertical = 10.dp)
                )
            }
        }

        // 3. Tab Content
        if (subPage == DiscoverSubPage.SERIES_SAGAS) {
            // Full vertical list of series continuations
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = BookPlayerTheme.glass.playerBar + 32.dp)
            ) {
                items(continuations, key = { "${it.seriesName}_${it.nextBook.id}" }) { cont ->
                    val isSaved = savedBooks.any { it.id == cont.nextBook.id }
                    SeriesContinuationDetailedCard(
                        cont = cont,
                        isSaved = isSaved,
                        onFindAudio = { onResolveAudio(cont.nextBook) },
                        onToggleSave = { onToggleSave(cont.nextBook) },
                        onMarkAsListened = { onMarkAsListened(cont.nextBook) },
                        onHideBook = { onHideBook(cont.nextBook) }
                    )
                }
            }
        } else {
            // Connected Reads in rich 2-column grid with genre filter chips
            var selectedGenreFilter by remember { mutableStateOf<String?>(null) }
            val genres = remember(connected) {
                listOf("All") + connected.mapNotNull { it.genre }.distinct()
            }
            val filteredBooks = remember(connected, selectedGenreFilter) {
                if (selectedGenreFilter == null || selectedGenreFilter == "All") connected
                else connected.filter { it.genre == selectedGenreFilter }
            }

            Column {
                // Genre Filter Chips
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 12.dp)
                ) {
                    items(genres) { g ->
                        val isSel = (g == "All" && selectedGenreFilter == null) || (g == selectedGenreFilter)
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (isSel) BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.2f) else BookPlayerTheme.colors.bgElevated,
                            border = if (isSel) BorderStroke(1.dp, BookPlayerTheme.colors.accentPrimary) else null,
                            modifier = Modifier.clickable {
                                selectedGenreFilter = if (g == "All") null else g
                            }
                        ) {
                            Text(
                                text = g,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSel) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.textMuted,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(bottom = BookPlayerTheme.glass.playerBar + 32.dp)
                ) {
                    items(filteredBooks, key = { it.id }) { book ->
                        val isSaved = savedBooks.any { it.id == book.id }
                        ConnectedBookGridCard(
                            book = book,
                            isSaved = isSaved,
                            onClick = { onResolveAudio(book) },
                            onToggleSave = { onToggleSave(book) },
                            onMarkAsListened = { onMarkAsListened(book) },
                            onHideBook = { onHideBook(book) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SeriesContinuationDetailedCard(
    cont: SeriesContinuation,
    isSaved: Boolean,
    onFindAudio: () -> Unit,
    onToggleSave: () -> Unit,
    onMarkAsListened: () -> Unit,
    onHideBook: () -> Unit
) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onFindAudio)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Series Title & Top-Right Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = cont.seriesName.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = BookPlayerTheme.colors.accentSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isSaved) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.15f),
                            modifier = Modifier.padding(end = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Bookmark,
                                    contentDescription = null,
                                    tint = BookPlayerTheme.colors.accentPrimary,
                                    modifier = Modifier.size(11.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "Wishlist",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = BookPlayerTheme.colors.accentPrimary,
                                    fontSize = 9.sp
                                )
                            }
                        }
                    }
                    BookCardOverflowMenu(
                        bookTitle = cont.nextBook.title,
                        isSaved = isSaved,
                        onToggleSave = onToggleSave,
                        onMarkAsListened = onMarkAsListened,
                        onHideBook = onHideBook
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Stepper Flow
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = BookPlayerTheme.colors.statusSuccess.copy(alpha = 0.15f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = BookPlayerTheme.colors.statusSuccess,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = cont.currentBookTitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = BookPlayerTheme.colors.statusSuccess,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.textMuted,
                    modifier = Modifier.padding(horizontal = 6.dp).size(14.dp)
                )

                Surface(
                    shape = RoundedCornerShape(50),
                    color = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.15f)
                ) {
                    Text(
                        text = "Book ${cont.position}: Next Up",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = BookPlayerTheme.colors.accentPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Book Details Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(BookPlayerTheme.colors.bgCard),
                    contentAlignment = Alignment.Center
                ) {
                    if (cont.nextBook.coverUrl != null) {
                        AsyncImage(
                            model = cont.nextBook.coverUrl,
                            contentDescription = cont.nextBook.title,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.AutoStories,
                            contentDescription = null,
                            tint = BookPlayerTheme.colors.accentSecondary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = cont.nextBook.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = BookPlayerTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "by ${cont.nextBook.author}",
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (cont.nextBook.recommendationReason != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = BookPlayerTheme.colors.accentSecondary,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = cont.nextBook.recommendationReason,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = BookPlayerTheme.colors.accentSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else if (cont.nextBook.narrator != null) {
                        Text(
                            text = "🎙 ${cont.nextBook.narrator}",
                            style = MaterialTheme.typography.labelSmall,
                            color = BookPlayerTheme.colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Button(
                    onClick = onFindAudio,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BookPlayerTheme.colors.accentSecondary,
                        contentColor = BookPlayerTheme.colors.onAccentSecondary
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("Find Audio", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun ConnectedBookGridCard(
    book: CatalogBook,
    isSaved: Boolean,
    onClick: () -> Unit,
    onToggleSave: () -> Unit,
    onMarkAsListened: () -> Unit,
    onHideBook: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(BookPlayerTheme.colors.bgCard)
        ) {
            if (book.coverUrl != null) {
                AsyncImage(
                    model = book.coverUrl,
                    contentDescription = book.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.AutoStories,
                        contentDescription = null,
                        tint = BookPlayerTheme.colors.textMuted,
                        modifier = Modifier.size(36.dp)
                    )
                }
            }

            // Genre badge overlay on cover bottom-left
            if (book.genre != null) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(5.dp)
                ) {
                    Text(
                        text = book.genre,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = Color.White.copy(alpha = 0.95f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }

            // Subtle Wishlist badge if saved
            if (isSaved) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.22f),
                    border = BorderStroke(1.dp, BookPlayerTheme.colors.accentPrimary),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Bookmark,
                        contentDescription = "Saved to Wishlist",
                        tint = BookPlayerTheme.colors.accentPrimary,
                        modifier = Modifier.padding(2.dp).size(12.dp)
                    )
                }
            }

            // Single Consolidated 3-Dots Menu at Top-End
            BookCardOverflowMenu(
                bookTitle = book.title,
                isSaved = isSaved,
                onToggleSave = onToggleSave,
                onMarkAsListened = onMarkAsListened,
                onHideBook = onHideBook,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = book.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = BookPlayerTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = book.author,
            style = MaterialTheme.typography.labelSmall,
            color = BookPlayerTheme.colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (book.recommendationReason != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 2.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.accentPrimary,
                    modifier = Modifier.size(10.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = book.recommendationReason,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    fontWeight = FontWeight.Medium,
                    color = BookPlayerTheme.colors.accentPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else if (book.narrator != null) {
            Text(
                text = "🎙 ${book.narrator}",
                style = MaterialTheme.typography.labelSmall,
                color = BookPlayerTheme.colors.accentSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// -----------------------------------------------------------------------------
// Shelf 4: Master Narrators Row (Voice Avatar Chips)
// -----------------------------------------------------------------------------

@Composable
private fun MasterNarratorsRow(
    narrators: List<CreatorProfile>,
    onNarratorClick: (String) -> Unit
) {
    Column {
        Text(
            text = "MASTER NARRATORS",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = BookPlayerTheme.colors.textSecondary,
            letterSpacing = 1.sp
        )
        Text(
            text = "Distinct voice signatures & audio awards",
            style = MaterialTheme.typography.bodySmall,
            color = BookPlayerTheme.colors.textMuted
        )
        Spacer(modifier = Modifier.height(10.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(narrators, key = { it.name }, contentType = { "narrator_chip" }) { creator ->
                NarratorVoiceChip(
                    creator = creator,
                    onClick = { onNarratorClick(creator.name) }
                )
            }
        }
    }
}

@Composable
private fun NarratorVoiceChip(
    creator: CreatorProfile,
    onClick: () -> Unit
) {
    val initials = creator.name.split(" ")
        .mapNotNull { it.firstOrNull()?.toString() }
        .take(2)
        .joinToString("")

    Column(
        modifier = Modifier
            .width(88.dp)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Voice Avatar Chip with Mic Badge (Eliminates repeated covers!)
        Box(contentAlignment = Alignment.BottomEnd) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.35f),
                                BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.25f)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = initials,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = BookPlayerTheme.colors.textPrimary
                )
            }

            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(BookPlayerTheme.colors.accentSecondary),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Mic,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.onAccentSecondary,
                    modifier = Modifier.size(12.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = creator.name,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = BookPlayerTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "${creator.bookCount} Books",
            style = MaterialTheme.typography.labelSmall,
            color = BookPlayerTheme.colors.textMuted,
            textAlign = TextAlign.Center
        )
    }
}

// -----------------------------------------------------------------------------
// Shelf 5: Author Spotlight Row
// -----------------------------------------------------------------------------

@Composable
private fun AuthorSpotlightRow(
    authors: List<CreatorProfile>,
    onAuthorClick: (String) -> Unit
) {
    Column {
        Text(
            text = "AUTHOR SPOTLIGHT",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = BookPlayerTheme.colors.textSecondary,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(10.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(authors, key = { it.name }, contentType = { "author_chip" }) { author ->
                Surface(
                    onClick = { onAuthorClick(author.name) },
                    shape = RoundedCornerShape(14.dp),
                    color = BookPlayerTheme.colors.bgCard
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = author.name.firstOrNull()?.toString().orEmpty(),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = BookPlayerTheme.colors.accentPrimary
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = author.name,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = BookPlayerTheme.colors.textPrimary
                            )
                            Text(
                                text = "${author.bookCount} Titles",
                                style = MaterialTheme.typography.labelSmall,
                                color = BookPlayerTheme.colors.textMuted
                            )
                        }
                    }
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// Shelf 6: Saved / Wishlist Shelf
// -----------------------------------------------------------------------------

@Composable
private fun SavedDiscoveriesShelf(
    books: List<CatalogBook>,
    onBookClick: (CatalogBook) -> Unit,
    onRemove: (CatalogBook) -> Unit
) {
    Column {
        Text(
            text = "SAVED AUDIOBOOKS (${books.size})",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = BookPlayerTheme.colors.accentPrimary,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(10.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(books, key = { it.id }, contentType = { "connected_card" }) { book ->
                ConnectedBookCard(
                    book = book,
                    isSaved = true,
                    onClick = { onBookClick(book) },
                    onToggleSave = { onRemove(book) }
                )
            }
        }
    }
}

// -----------------------------------------------------------------------------
// Search Results View
// -----------------------------------------------------------------------------

@Composable
private fun SearchResultsView(
    uiState: com.book.player.discovery.DiscoveryUiState,
    downloads: Map<String, DownloadUiState>,
    onBookClick: (DiscoveryBook) -> Unit,
    onDownloadClick: (DiscoveryBook) -> Unit,
    onDismissDownloadState: (DiscoveryBook) -> Unit,
    onCatalogBookClick: (CatalogBook) -> Unit
) {
    when {
        uiState.isLoading -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 36.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    color = BookPlayerTheme.colors.accentPrimary,
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Searching catalog & sources…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = BookPlayerTheme.colors.textMuted
                )
            }
        }
        uiState.error != null -> {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = uiState.error,
                    style = MaterialTheme.typography.bodySmall,
                    color = BookPlayerTheme.colors.textSecondary,
                    modifier = Modifier.padding(BookPlayerTheme.spacing.large)
                )
            }
        }
        !uiState.searched -> {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(BookPlayerTheme.spacing.large),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.Explore,
                        contentDescription = null,
                        tint = BookPlayerTheme.colors.accentPrimary,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Type a title, author, or narrator to search across enabled sources.",
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textMuted,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        uiState.results.isEmpty() -> {
            Text(
                text = "No matches found. Try another spelling or switch source tab above.",
                style = MaterialTheme.typography.bodySmall,
                color = BookPlayerTheme.colors.textMuted,
                modifier = Modifier.padding(vertical = 24.dp)
            )
        }
        else -> {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = BookPlayerTheme.glass.playerBar)
            ) {
                items(uiState.results, key = { it.sourceId + ":" + it.remoteId }) { book ->
                    DiscoveryRow(
                        book = book,
                        downloadState = downloads["${book.sourceId}:${book.remoteId}"],
                        onDownload = { onDownloadClick(book) },
                        onDismissState = { onDismissDownloadState(book) },
                        onClick = {
                            if (book.sourceId == DiscoveryKeys.PLUGIN_LIBEX) {
                                onCatalogBookClick(
                                    CatalogBook(
                                        id = "libex-${book.remoteId}",
                                        title = book.title,
                                        author = book.author,
                                        description = book.description,
                                        coverUrl = book.coverUrl
                                    )
                                )
                            } else {
                                onBookClick(book)
                            }
                        }
                    )
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// Candidate Releases Sheet (Tier 2 Scored Audio Releases)
// -----------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CandidateReleasesSheet(
    book: CatalogBook,
    candidates: List<ResolvedRelease>,
    isLoading: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var copyNotice by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = BookPlayerTheme.colors.bgElevated
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = BookPlayerTheme.spacing.large)
                .padding(bottom = BookPlayerTheme.spacing.xlarge)
                .navigationBarsPadding()
        ) {
            // Book Header
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                if (book.coverUrl != null) {
                    AsyncImage(
                        model = book.coverUrl,
                        contentDescription = book.title,
                        modifier = Modifier
                            .size(76.dp)
                            .clip(RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Crop
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                    Text(
                        text = "by ${book.author}",
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textSecondary
                    )
                    if (book.narrator != null) {
                        Text(
                            text = "🎙 Voiced by ${book.narrator}",
                            style = MaterialTheme.typography.labelSmall,
                            color = BookPlayerTheme.colors.accentSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.medium))

            if (isLoading) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = BookPlayerTheme.colors.accentPrimary,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Searching RaveBSD and scoring releases in Rust…",
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textSecondary
                    )
                }
            } else if (candidates.isEmpty()) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "No release matching this book's volume was found on RaveBSD.",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = BookPlayerTheme.colors.textPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "You can search manual release titles in Settings → API Plugins.",
                            style = MaterialTheme.typography.bodySmall,
                            color = BookPlayerTheme.colors.textMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                Text(
                    text = "FOUND RELEASES (${candidates.size})",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = BookPlayerTheme.colors.textMuted
                )
                Spacer(modifier = Modifier.height(8.dp))

                candidates.forEach { rel ->
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            // Badge Row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (rel.isVerified) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = Color(0xFFFFB300).copy(alpha = 0.18f)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Verified,
                                                contentDescription = null,
                                                tint = Color(0xFFFFB300),
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "Verified Release",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFFFFB300)
                                            )
                                        }
                                    }
                                }

                                if (rel.collectionCovers) {
                                    val omnibusLabel = if (rel.collectionStart != null && rel.collectionEnd != null) {
                                        "Omnibus · Books ${rel.collectionStart}–${rel.collectionEnd}"
                                    } else {
                                        "Omnibus · Complete Series"
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.15f)
                                    ) {
                                        Text(
                                            text = omnibusLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = BookPlayerTheme.colors.accentPrimary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                } else if (rel.releaseVolume != null && !rel.collectionRelease) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.12f)
                                    ) {
                                        Text(
                                            text = "Book ${rel.releaseVolume}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = BookPlayerTheme.colors.accentPrimary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                if (rel.seeders != null && rel.seeders > 0) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = BookPlayerTheme.colors.statusSuccess.copy(alpha = 0.15f)
                                    ) {
                                        Text(
                                            text = "⚡ ${rel.seeders} Seeders",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = BookPlayerTheme.colors.statusSuccess,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                val formatLabel = when (rel.format) {
                                    ReleaseFormat.SingleM4bWithChapters -> "Single M4B"
                                    ReleaseFormat.TaggedMp3Collection -> "MP3 Collection"
                                    ReleaseFormat.SingleAudioFile -> "Single Audio"
                                    ReleaseFormat.CompressedZip -> "ZIP Archive"
                                    ReleaseFormat.Unknown -> "Audio Release"
                                }
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.15f)
                                ) {
                                    Text(
                                        text = formatLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = BookPlayerTheme.colors.accentSecondary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                text = rel.rawTitle,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = BookPlayerTheme.colors.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            // Action buttons
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (rel.magnetUrl != null) {
                                    Button(
                                        onClick = {
                                            if (!openLink(context, rel.magnetUrl)) {
                                                copyText(context, "Magnet Link", rel.magnetUrl)
                                                copyNotice = "No torrent app found — magnet copied to clipboard"
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = BookPlayerTheme.colors.accentSecondary,
                                            contentColor = BookPlayerTheme.colors.onAccentSecondary
                                        )
                                    ) {
                                        Text("Open Magnet", fontWeight = FontWeight.Bold)
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            copyText(context, "Magnet Link", rel.magnetUrl)
                                            copyNotice = "Magnet copied to clipboard"
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            contentColor = BookPlayerTheme.colors.accentSecondary
                                        )
                                    ) {
                                        Text("Copy")
                                    }
                                } else {
                                    Button(
                                        onClick = {
                                            // Fallback search RaveBSD query in torrent handler
                                            val queryUrl = "magnet:?xt=urn:btih:&dn=${Uri.encode(rel.rawTitle)}"
                                            openLink(context, queryUrl)
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = BookPlayerTheme.colors.accentSecondary,
                                            contentColor = BookPlayerTheme.colors.onAccentSecondary
                                        )
                                    ) {
                                        Text("Search Release in Torrent App", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            copyNotice?.let { notice ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = notice,
                    style = MaterialTheme.typography.labelSmall,
                    color = BookPlayerTheme.colors.statusSuccess
                )
            }
        }
    }
}

// -----------------------------------------------------------------------------
// Existing Helper Rows and Dialogs
// -----------------------------------------------------------------------------

@Composable
private fun DiscoveryRow(
    book: DiscoveryBook,
    downloadState: DownloadUiState?,
    onDownload: () -> Unit,
    onDismissState: () -> Unit,
    onClick: () -> Unit
) {
    val downloadable = book.sourceId == DiscoveryKeys.PLUGIN_LIBRIVOX ||
        book.sourceId == DiscoveryKeys.PLUGIN_ARCHIVE_ORG
    val clickable = book.sourceId == DiscoveryKeys.PLUGIN_RAVEBSD ||
        book.sourceId == DiscoveryKeys.PLUGIN_LIBEX

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (clickable) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        Column(modifier = Modifier.padding(BookPlayerTheme.spacing.medium)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(BookPlayerTheme.colors.bgCard),
                    contentAlignment = Alignment.Center
                ) {
                    if (book.coverUrl != null) {
                        AsyncImage(
                            model = book.coverUrl,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.AutoStories,
                            contentDescription = null,
                            tint = BookPlayerTheme.colors.textMuted,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = BookPlayerTheme.colors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = book.author,
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (book.description.isNotBlank()) {
                        Text(
                            text = book.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = BookPlayerTheme.colors.textMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (downloadable) {
                    Spacer(modifier = Modifier.width(8.dp))
                    DownloadAction(state = downloadState, onClick = onDownload)
                } else if (clickable) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = "Find audio",
                        tint = BookPlayerTheme.colors.textMuted,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloadAction(state: DownloadUiState?, onClick: () -> Unit) {
    when (state) {
        is DownloadUiState.Resolving ->
            CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                color = BookPlayerTheme.colors.accentPrimary,
                strokeWidth = 2.dp
            )
        is DownloadUiState.Downloading ->
            IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Cancel download",
                    tint = BookPlayerTheme.colors.textSecondary
                )
            }
        is DownloadUiState.Done ->
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = "Downloaded",
                tint = BookPlayerTheme.colors.statusSuccess,
                modifier = Modifier.size(24.dp)
            )
        else ->
            IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = "Download to library",
                    tint = BookPlayerTheme.colors.accentPrimary
                )
            }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RavebsdDetailsSheet(
    state: BookDetailsState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val book = state.book
    val resolved = state.resolved
    var notice by remember(book.remoteId) { mutableStateOf<SheetNotice?>(null) }
    var downloadQueued by remember(book.remoteId) { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = BookPlayerTheme.colors.bgElevated
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = BookPlayerTheme.spacing.large)
                .padding(bottom = BookPlayerTheme.spacing.xlarge)
                .navigationBarsPadding()
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                if (book.coverUrl != null) {
                    AsyncImage(
                        model = book.coverUrl,
                        contentDescription = null,
                        modifier = Modifier
                            .size(96.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.medium))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                    Text(
                        text = book.author,
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textSecondary
                    )
                    if (book.description.isNotBlank()) {
                        Text(
                            text = book.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = BookPlayerTheme.colors.textMuted
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.medium))

            if (state.loading) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = BookPlayerTheme.colors.accentPrimary,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Looking up the download link…",
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textSecondary
                    )
                }
            }

            state.error?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = BookPlayerTheme.colors.statusError
                )
                if (state.canRetry) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onRetry,
                        shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = BookPlayerTheme.colors.accentSecondary
                        )
                    ) {
                        Text("Try again")
                    }
                }
            }

            if (resolved != null) {
                val sizeLabel = if (resolved.filesize > 0) ArchiveFiles.formatBytes(resolved.filesize) else ""
                val facts = listOfNotNull(
                    when (resolved.linkType) {
                        "magnet" -> "Torrent"
                        "direct" -> "Direct file"
                        else -> null
                    },
                    resolved.format.takeIf { it.isNotBlank() }?.uppercase(),
                    sizeLabel.takeIf { it.isNotBlank() },
                    resolved.length.takeIf { it.isNotBlank() },
                    if (resolved.tracks > 0) "${resolved.tracks} tracks" else null
                ).joinToString(" · ")
                if (facts.isNotBlank()) {
                    Text(
                        text = facts,
                        style = MaterialTheme.typography.labelSmall,
                        color = BookPlayerTheme.colors.textMuted
                    )
                    Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.medium))
                }

                if (resolved.magnet.isNotBlank()) {
                    Button(
                        onClick = {
                            if (!openLink(context, resolved.magnet)) {
                                copyText(context, "RaveBSD magnet", resolved.magnet)
                                notice = SheetNotice("No torrent app found — magnet copied instead")
                            }
                        },
                        shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BookPlayerTheme.colors.accentSecondary,
                            contentColor = BookPlayerTheme.colors.onAccentSecondary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Open in torrent app", fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            copyText(context, "RaveBSD magnet", resolved.magnet)
                            notice = SheetNotice("Magnet copied — paste it into your torrent client")
                        },
                        shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = BookPlayerTheme.colors.accentSecondary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Copy magnet")
                    }
                } else if (resolved.directUrl.isNotBlank()) {
                    Button(
                        onClick = {
                            val started = enqueueDownload(context, book, resolved.directUrl, resolved.format)
                            if (started) downloadQueued = true
                            notice = if (started) {
                                SheetNotice("Download started — check your notifications")
                            } else {
                                SheetNotice("Couldn't start the download", error = true)
                            }
                        },
                        enabled = !downloadQueued,
                        shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BookPlayerTheme.colors.accentSecondary,
                            contentColor = BookPlayerTheme.colors.onAccentSecondary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (downloadQueued) "Download started" else "Download file", fontWeight = FontWeight.Bold)
                    }
                }
            }

            notice?.let { message ->
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (message.error) BookPlayerTheme.colors.statusError
                    else BookPlayerTheme.colors.statusSuccess
                )
            }
        }
    }
}

private data class SheetNotice(val text: String, val error: Boolean = false)

private fun copyText(context: Context, label: String, value: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
}

private fun openLink(context: Context, uri: String): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)))
    true
} catch (_: Exception) {
    false
}

private fun enqueueDownload(
    context: Context,
    book: DiscoveryBook,
    url: String,
    format: String
): Boolean = try {
    val ext = format.trim().lowercase()
        .takeIf { it.isNotBlank() && it.all { c -> c.isLetterOrDigit() } }
        ?: url.substringAfterLast('.', "")
            .takeWhile { it.isLetterOrDigit() }
            .take(5)
            .lowercase()
            .takeIf { it.isNotBlank() }
    val fileName = ArchiveFiles.safeSegment(book.title, 80) + if (ext != null) ".$ext" else ""
    val request = DownloadManager.Request(Uri.parse(url))
        .setTitle(book.title)
        .setDescription("RaveBSD")
        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
    } else {
        request.setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, fileName)
    }
    val manager = context.getSystemService(DownloadManager::class.java)
    if (manager == null) false else {
        manager.enqueue(request)
        true
    }
} catch (_: Exception) {
    false
}
