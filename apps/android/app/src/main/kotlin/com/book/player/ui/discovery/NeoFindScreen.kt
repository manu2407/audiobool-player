package com.book.player.ui.discovery

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.book.player.discovery.DiscoveryUiState
import com.book.player.discovery.NeoFindEngine
import com.book.player.discovery.catalog.CatalogBook
import com.book.player.ui.components.GlassCard
import com.book.player.ui.theme.BookPlayerTheme

/**
 * Neo-Find — the primary Discover experience.
 *
 * Queries the live LibexDB catalog (with Apple Books/iTunes as a secondary
 * source), caches every successful response in SQLite, and ranks the results
 * against the user's real local library. When the device is offline with no
 * cache it shows an honest retry state, never fabricated books.
 */
@Composable
fun NeoFindView(
    uiState: DiscoveryUiState,
    onBack: () -> Unit = {},
    onSelectGenre: (String) -> Unit,
    onTogglePersonalization: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onBookClick: (CatalogBook) -> Unit = {},
    onResolveAudio: (CatalogBook) -> Unit = {},
    onToggleSave: (CatalogBook) -> Unit = {},
    onMarkAsListened: (CatalogBook) -> Unit = {},
    onHideBook: (CatalogBook) -> Unit = {},
    embedded: Boolean = false,
    onRetry: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onOpenSourceSearch: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showInfo by remember { mutableStateOf(false) }
    var showTagPicker by remember { mutableStateOf(false) }
    var showSavedSheet by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = if (embedded) 0.dp else BookPlayerTheme.spacing.medium)
    ) {
        if (embedded) {
            DiscoverHomeHeader(
                uiState = uiState,
                onRefresh = onRefresh,
                onOpenSaved = { showSavedSheet = true },
                onOpenSourceSearch = onOpenSourceSearch,
                onToggleInfo = { showInfo = !showInfo }
            )
        } else {
            NeoFindTopBar(
                onBack = onBack,
                showInfo = showInfo,
                onToggleInfo = { showInfo = !showInfo }
            )
        }

        AnimatedVisibility(visible = showInfo) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = BookPlayerTheme.colors.bgElevated,
                border = BorderStroke(1.dp, BookPlayerTheme.colors.borderColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                Text(
                    text = "Live audiobook search across LibexDB and Apple Books. " +
                        "Results are cached on device and ranked against the authors, narrators, " +
                        "and series already in your library.",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                    color = BookPlayerTheme.colors.textSecondary,
                    lineHeight = 15.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.small))

        // Instant, always-visible search bar.
        NeoFindSearchBar(
            query = uiState.neoFindQuery,
            onQueryChange = onQueryChange,
            onSearch = onSearch,
            onClear = {
                onQueryChange("")
                onRetry()
            }
        )

        Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.small))

        NeoFindPersonalizationToggle(
            isPersonalized = uiState.neoFindPersonalized,
            onToggle = onTogglePersonalization
        )

        Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.small))

        NeoFindActiveTagBar(
            selectedGenre = uiState.neoFindGenre,
            onSelectGenre = onSelectGenre,
            onOpenTagPicker = { showTagPicker = true }
        )

        Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.small))

        if (uiState.neoFindFromCache && !uiState.isOffline && uiState.neoFindBooks.isNotEmpty()) {
            CachedCatalogNotice(onRefresh = onRefresh)
            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.small))
        }

        val contentModifier = Modifier
            .fillMaxWidth()
            .weight(1f)

        when {
            uiState.neoFindLoading -> NeoFindLoading(modifier = contentModifier)

            uiState.neoFindBooks.isEmpty() && uiState.neoFindError != null -> {
                NeoFindUnavailableState(
                    message = uiState.neoFindError,
                    isOffline = uiState.isOffline,
                    savedCount = uiState.savedBooks.size,
                    onRetry = onRetry,
                    onOpenSaved = { showSavedSheet = true },
                    modifier = contentModifier
                )
            }

            uiState.neoFindBooks.isEmpty() -> {
                NeoFindEmptyState(
                    query = uiState.neoFindQuery,
                    genre = uiState.neoFindGenre,
                    modifier = contentModifier
                )
            }

            else -> {
                NeoFindResultsGrid(
                    uiState = uiState,
                    onBookClick = onBookClick,
                    onOpenSaved = { showSavedSheet = true },
                    modifier = contentModifier
                )
            }
        }
    }

    if (showTagPicker) {
        NeoFindTagPickerSheet(
            selectedGenre = uiState.neoFindGenre,
            onSelectGenre = onSelectGenre,
            onDismiss = { showTagPicker = false }
        )
    }

    if (showSavedSheet) {
        SavedWishlistSheet(
            savedBooks = uiState.savedBooks,
            onDismiss = { showSavedSheet = false },
            onBookClick = { book ->
                showSavedSheet = false
                onBookClick(book)
            },
            onRemove = onToggleSave
        )
    }
}

@Composable
private fun DiscoverHomeHeader(
    uiState: DiscoveryUiState,
    onRefresh: () -> Unit,
    onOpenSaved: () -> Unit,
    onOpenSourceSearch: () -> Unit,
    onToggleInfo: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = BookPlayerTheme.spacing.small),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Discover",
                style = BookPlayerTheme.typography.serifHeader,
                color = BookPlayerTheme.colors.textPrimary
            )
            Text(
                text = when {
                    uiState.isOffline && uiState.neoFindBooks.isNotEmpty() -> "Offline · showing cached catalog"
                    uiState.isOffline -> "Offline"
                    uiState.neoFindPersonalized -> "Live audiobooks, ranked for your library"
                    else -> "Live audiobooks, worldwide charts"
                },
                style = MaterialTheme.typography.bodySmall,
                color = BookPlayerTheme.colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        HeaderIconButton(
            icon = Icons.Default.Info,
            description = "About live discovery",
            onClick = onToggleInfo
        )
        HeaderIconButton(
            icon = Icons.Default.TravelExplore,
            description = "Search other sources",
            onClick = onOpenSourceSearch
        )
        Box {
            HeaderIconButton(
                icon = Icons.Default.BookmarkBorder,
                description = "Saved audiobooks",
                onClick = onOpenSaved
            )
            if (uiState.savedBooks.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 2.dp, end = 2.dp)
                        .size(15.dp)
                        .clip(CircleShape)
                        .background(BookPlayerTheme.colors.accentPrimary),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = uiState.savedBooks.size.coerceAtMost(9).toString(),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                        fontWeight = FontWeight.Bold,
                        color = BookPlayerTheme.colors.onAccentPrimary
                    )
                }
            }
        }
        HeaderIconButton(
            icon = Icons.Default.Refresh,
            description = "Refresh live catalog",
            onClick = onRefresh
        )
    }
}

@Composable
private fun HeaderIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick, modifier = Modifier.size(36.dp)) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = BookPlayerTheme.colors.textSecondary,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun NeoFindTopBar(
    onBack: () -> Unit,
    showInfo: Boolean,
    onToggleInfo: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = BookPlayerTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.Default.ArrowBack,
                contentDescription = "Back",
                tint = BookPlayerTheme.colors.textPrimary
            )
        }
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Neo-Find",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = BookPlayerTheme.colors.textPrimary
            )
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.15f)
            ) {
                Text(
                    text = "LIVE",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = BookPlayerTheme.colors.accentSecondary,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    fontSize = 9.sp
                )
            }
        }
        IconButton(onClick = onToggleInfo, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = "About Neo-Find",
                tint = if (showInfo) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.textMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun NeoFindPersonalizationToggle(
    isPersonalized: Boolean,
    onToggle: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = BookPlayerTheme.colors.bgElevated,
        border = BorderStroke(1.dp, BookPlayerTheme.colors.borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val personalBg by animateColorAsState(
                targetValue = if (isPersonalized) BookPlayerTheme.colors.accentPrimary else Color.Transparent,
                label = "personalizedBackground"
            )
            val personalText = if (isPersonalized) BookPlayerTheme.colors.onAccentPrimary else BookPlayerTheme.colors.textSecondary

            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(personalBg)
                    .clickable { if (!isPersonalized) onToggle() }
                    .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = personalText,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Personalized",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isPersonalized) FontWeight.Bold else FontWeight.Medium,
                        color = personalText
                    )
                }
            }

            val rawBg by animateColorAsState(
                targetValue = if (!isPersonalized) BookPlayerTheme.colors.accentSecondary else Color.Transparent,
                label = "globalBackground"
            )
            val rawText = if (!isPersonalized) BookPlayerTheme.colors.onAccentSecondary else BookPlayerTheme.colors.textSecondary

            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(rawBg)
                    .clickable { if (isPersonalized) onToggle() }
                    .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Public,
                        contentDescription = null,
                        tint = rawText,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Global Trends",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (!isPersonalized) FontWeight.Bold else FontWeight.Medium,
                        color = rawText
                    )
                }
            }
        }
    }
}

@Composable
private fun NeoFindSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClear: () -> Unit
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = {
            Text(
                text = "Search live audiobooks, authors, narrators…",
                style = MaterialTheme.typography.bodySmall,
                color = BookPlayerTheme.colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = "Search",
                tint = BookPlayerTheme.colors.accentPrimary
            )
        },
        trailingIcon = {
            if (query.isNotBlank()) {
                IconButton(onClick = onClear) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear",
                        tint = BookPlayerTheme.colors.textMuted
                    )
                }
            }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = BookPlayerTheme.colors.accentPrimary,
            unfocusedBorderColor = BookPlayerTheme.colors.borderColor,
            focusedContainerColor = BookPlayerTheme.colors.bgSurface,
            unfocusedContainerColor = BookPlayerTheme.colors.bgSurface,
            focusedTextColor = BookPlayerTheme.colors.textPrimary,
            unfocusedTextColor = BookPlayerTheme.colors.textPrimary
        ),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun NeoFindActiveTagBar(
    selectedGenre: String,
    onSelectGenre: (String) -> Unit,
    onOpenTagPicker: () -> Unit,
    modifier: Modifier = Modifier
) {
    val quickTags = NeoFindEngine.GENRES.take(6)
    val selectedLabel = NeoFindEngine.GENRES.firstOrNull {
        it.first.equals(selectedGenre, ignoreCase = true)
    }?.second ?: selectedGenre
    val selectedIsQuick = quickTags.any { it.first.equals(selectedGenre, ignoreCase = true) }
    val chips = if (selectedIsQuick || selectedGenre.isBlank()) {
        quickTags
    } else {
        listOf(selectedGenre to selectedLabel) + quickTags
    }

    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 1.dp)
    ) {
        items(chips, key = { it.first }) { (genreKey, label) ->
            val isSelected = genreKey.equals(selectedGenre, ignoreCase = true)
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (isSelected) {
                    BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.16f)
                } else {
                    BookPlayerTheme.colors.bgElevated
                },
                border = BorderStroke(
                    1.dp,
                    if (isSelected) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.borderColor
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .clickable { onSelectGenre(genreKey) }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp)
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = BookPlayerTheme.colors.accentPrimary,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.textSecondary
                    )
                }
            }
        }

        item(key = "__more_tags__") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color.Transparent,
                border = BorderStroke(1.dp, BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.4f)),
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onOpenTagPicker)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = BookPlayerTheme.colors.accentSecondary,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "More tags",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = BookPlayerTheme.colors.accentSecondary
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NeoFindTagPickerSheet(
    selectedGenre: String,
    onSelectGenre: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = BookPlayerTheme.colors.bgElevated,
        dragHandle = {
            BottomSheetDefaults.DragHandle(color = BookPlayerTheme.colors.borderColor)
        },
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BookPlayerTheme.spacing.medium)
                .padding(bottom = 36.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Genres & Tags",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                    Text(
                        text = "Explore the live catalog by genre or topic",
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textMuted
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(BookPlayerTheme.colors.bgSurface)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = BookPlayerTheme.colors.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text(
                        text = "Search or type a custom tag…",
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textMuted
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = BookPlayerTheme.colors.accentPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotBlank()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear",
                                tint = BookPlayerTheme.colors.textMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = BookPlayerTheme.colors.accentPrimary,
                    unfocusedBorderColor = BookPlayerTheme.colors.borderColor,
                    focusedContainerColor = BookPlayerTheme.colors.bgSurface,
                    unfocusedContainerColor = BookPlayerTheme.colors.bgSurface,
                    focusedTextColor = BookPlayerTheme.colors.textPrimary,
                    unfocusedTextColor = BookPlayerTheme.colors.textPrimary
                ),
                modifier = Modifier.fillMaxWidth()
            )

            if (searchQuery.isNotBlank()) {
                val matchesAny = NeoFindEngine.GENRES.any {
                    it.second.contains(searchQuery, ignoreCase = true) ||
                        it.first.contains(searchQuery, ignoreCase = true)
                }
                if (!matchesAny) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                onSelectGenre(searchQuery.trim())
                                onDismiss()
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                tint = BookPlayerTheme.colors.accentPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Search catalog for \"$searchQuery\"",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = BookPlayerTheme.colors.accentPrimary
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                NeoFindEngine.TAG_CATEGORIES.forEach { category ->
                    val filteredTags = if (searchQuery.isBlank()) {
                        category.tags
                    } else {
                        category.tags.filter {
                            it.first.contains(searchQuery, ignoreCase = true) ||
                                it.second.contains(searchQuery, ignoreCase = true)
                        }
                    }

                    if (filteredTags.isNotEmpty()) {
                        item(key = category.categoryName) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = category.categoryName.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = BookPlayerTheme.colors.textMuted,
                                    letterSpacing = 0.5.sp,
                                    modifier = Modifier.padding(bottom = 8.dp)
                                )

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    filteredTags.forEach { (genreKey, displayLabel) ->
                                        val isSelected = selectedGenre.equals(genreKey, ignoreCase = true)
                                        Surface(
                                            shape = RoundedCornerShape(20.dp),
                                            color = if (isSelected) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.bgSurface,
                                            border = BorderStroke(
                                                1.dp,
                                                if (isSelected) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.borderColor
                                            ),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(20.dp))
                                                .clickable {
                                                    onSelectGenre(genreKey)
                                                    onDismiss()
                                                }
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                            ) {
                                                if (isSelected) {
                                                    Icon(
                                                        imageVector = Icons.Default.Check,
                                                        contentDescription = null,
                                                        tint = BookPlayerTheme.colors.onAccentPrimary,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                }
                                                Text(
                                                    text = displayLabel,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (isSelected) BookPlayerTheme.colors.onAccentPrimary else BookPlayerTheme.colors.textPrimary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NeoFindLoading(modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(
                color = BookPlayerTheme.colors.accentPrimary,
                modifier = Modifier.size(32.dp)
            )
            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.small))
            Text(
                text = "Fetching the live catalog…",
                style = MaterialTheme.typography.bodySmall,
                color = BookPlayerTheme.colors.textMuted
            )
        }
    }
}

@Composable
private fun NeoFindUnavailableState(
    message: String,
    isOffline: Boolean,
    savedCount: Int,
    onRetry: () -> Unit,
    onOpenSaved: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(BookPlayerTheme.spacing.large)
        ) {
            Icon(
                imageVector = if (isOffline) Icons.Default.CloudOff else Icons.Default.SearchOff,
                contentDescription = null,
                tint = BookPlayerTheme.colors.textMuted,
                modifier = Modifier.size(46.dp)
            )
            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.medium))
            Text(
                text = if (isOffline) "Offline · Check your connection" else "No audiobooks found",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = BookPlayerTheme.colors.textPrimary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = BookPlayerTheme.colors.textMuted,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))

            Button(
                onClick = onRetry,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BookPlayerTheme.colors.accentPrimary,
                    contentColor = BookPlayerTheme.colors.onAccentPrimary
                )
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Retry", fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.small))
            OutlinedButton(
                onClick = onOpenSaved,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, BookPlayerTheme.colors.borderColor)
            ) {
                Icon(
                    imageVector = Icons.Default.Bookmark,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.accentSecondary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (savedCount > 0) {
                        "Open saved audiobooks ($savedCount)"
                    } else {
                        "Open saved audiobooks"
                    },
                    color = BookPlayerTheme.colors.textPrimary
                )
            }
        }
    }
}

@Composable
private fun NeoFindEmptyState(
    query: String,
    genre: String,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(BookPlayerTheme.spacing.large)
        ) {
            Icon(
                imageVector = Icons.Default.SearchOff,
                contentDescription = null,
                tint = BookPlayerTheme.colors.textMuted,
                modifier = Modifier.size(44.dp)
            )
            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.small))
            Text(
                text = "No audiobooks found",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = BookPlayerTheme.colors.textPrimary
            )
            Text(
                text = if (query.isNotBlank()) {
                    "Try a different title, author, or narrator."
                } else {
                    "Try another genre or search term."
                },
                style = MaterialTheme.typography.bodySmall,
                color = BookPlayerTheme.colors.textMuted,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun CachedCatalogNotice(onRefresh: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(BookPlayerTheme.colors.bgElevated)
            .clickable(onClick = onRefresh)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.CloudQueue,
            contentDescription = null,
            tint = BookPlayerTheme.colors.textMuted,
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "Showing cached catalog · tap to refresh",
            style = MaterialTheme.typography.labelSmall,
            color = BookPlayerTheme.colors.textMuted,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = Icons.Default.Refresh,
            contentDescription = null,
            tint = BookPlayerTheme.colors.accentPrimary,
            modifier = Modifier.size(15.dp)
        )
    }
}

@Composable
private fun NeoFindResultsGrid(
    uiState: DiscoveryUiState,
    onBookClick: (CatalogBook) -> Unit,
    onOpenSaved: () -> Unit,
    modifier: Modifier = Modifier
) {
    val title = if (uiState.neoFindQuery.isNotBlank()) {
        "Results for \"${uiState.neoFindQuery.trim()}\""
    } else {
        NeoFindEngine.GENRES.firstOrNull {
            it.first.equals(uiState.neoFindGenre, ignoreCase = true)
        }?.second ?: uiState.neoFindGenre
    }
    val subLabel = when {
        uiState.isOffline && uiState.neoFindFromCache -> "Offline · cached results"
        uiState.neoFindPersonalized -> "Matched to your library"
        else -> "Worldwide live chart"
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.medium),
        verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.large),
        contentPadding = PaddingValues(bottom = BookPlayerTheme.glass.playerBar + 48.dp)
    ) {
        item(span = { GridItemSpan(2) }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                    Text(
                        text = subLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textMuted
                    )
                }
                if (uiState.isOffline) {
                    Text(
                        text = "Cached",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = BookPlayerTheme.colors.accentSecondary
                    )
                }
            }
        }

        gridItems(uiState.neoFindBooks, key = { it.id }) { book ->
            NeoFindBookCard(
                book = book,
                onClick = { onBookClick(book) }
            )
        }
    }
}

@Composable
private fun NeoFindBookCard(
    book: CatalogBook,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        // Book-cover aspect ratio, no square cropping.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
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
                    imageVector = Icons.Default.MenuBook,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.textMuted,
                    modifier = Modifier.size(36.dp)
                )
            }

            if (book.rating != null && book.rating > 0.0) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color.Black.copy(alpha = 0.68f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            tint = Color(0xFFFFC857),
                            modifier = Modifier.size(11.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = String.format("%.1f", book.rating),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = book.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = BookPlayerTheme.colors.textPrimary,
            maxLines = 2,
            minLines = 1,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 18.sp
        )

        Spacer(modifier = Modifier.height(2.dp))

        Text(
            text = book.author,
            style = MaterialTheme.typography.labelSmall,
            color = BookPlayerTheme.colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 4.dp)
        ) {
            val durationLabel = book.durationMs?.takeIf { it > 0 }?.let { ms ->
                val hours = ms / 3_600_000
                val minutes = (ms % 3_600_000) / 60_000
                if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
            }
            if (durationLabel != null) {
                Text(
                    text = durationLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = BookPlayerTheme.colors.textMuted
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("·", color = BookPlayerTheme.colors.textMuted, fontSize = 10.sp)
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = book.recommendationReason
                    ?: book.genre
                    ?: "Live catalog",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = BookPlayerTheme.colors.accentSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SavedWishlistSheet(
    savedBooks: List<CatalogBook>,
    onDismiss: () -> Unit,
    onBookClick: (CatalogBook) -> Unit,
    onRemove: (CatalogBook) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = BookPlayerTheme.colors.bgElevated,
        dragHandle = { BottomSheetDefaults.DragHandle(color = BookPlayerTheme.colors.borderColor) },
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BookPlayerTheme.spacing.medium)
                .padding(bottom = 32.dp)
        ) {
            Text(
                text = "Saved audiobooks",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = BookPlayerTheme.colors.textPrimary
            )
            Text(
                text = "Available offline, even without a connection",
                style = MaterialTheme.typography.bodySmall,
                color = BookPlayerTheme.colors.textMuted
            )
            Spacer(modifier = Modifier.height(16.dp))

            if (savedBooks.isEmpty()) {
                Text(
                    text = "Nothing saved yet. Tap a book and use Save to keep it here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = BookPlayerTheme.colors.textMuted,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 440.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(savedBooks, key = { it.id }) { book ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onBookClick(book) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 52.dp, height = 74.dp)
                                    .clip(RoundedCornerShape(8.dp))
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
                                        imageVector = Icons.Default.MenuBook,
                                        contentDescription = null,
                                        tint = BookPlayerTheme.colors.textMuted,
                                        modifier = Modifier.size(22.dp)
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
                                    style = MaterialTheme.typography.labelSmall,
                                    color = BookPlayerTheme.colors.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { onRemove(book) }) {
                                Icon(
                                    imageVector = Icons.Default.Bookmark,
                                    contentDescription = "Remove from saved",
                                    tint = BookPlayerTheme.colors.accentSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Kept for the legacy Discover hub composition. The live Neo-Find experience
 * is the front page now, so this banner is no longer shown in the main flow.
 */
@Composable
fun NeoFindLauncherBanner(
    onLaunch: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp)),
        border = BorderStroke(1.dp, BookPlayerTheme.colors.borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(BookPlayerTheme.colors.bgElevated.copy(alpha = 0.45f))
                .padding(BookPlayerTheme.spacing.medium)
        ) {
            Text(
                text = "Neo-Find",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = BookPlayerTheme.colors.textPrimary
            )
            Text(
                text = "Live catalog search, now the main Discover experience.",
                style = MaterialTheme.typography.bodySmall,
                color = BookPlayerTheme.colors.textSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = onLaunch,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BookPlayerTheme.colors.accentPrimary,
                    contentColor = BookPlayerTheme.colors.onAccentPrimary
                )
            ) {
                Text("Open Neo-Find", fontWeight = FontWeight.Bold)
            }
        }
    }
}
