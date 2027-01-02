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


internal enum class SeriesSortMode(val shortLabel: String, val fullLabel: String) {
    Recent("Recent", "Recently Played"),
    RecentlyAdded("Added", "Recently Added"),
    AZ("A–Z", "Alphabetical (A–Z)"),
    BookCount("Count", "Book Count"),
    Unfinished("Unfinished", "Unfinished First")
}

internal data class SeriesCatalogGroup(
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
internal fun SeriesCatalogCard(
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
internal fun LocalSingleSpotlightCard(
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
internal fun SeriesCatalogRow(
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
internal fun LocalAudiobookRow(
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
internal fun SeriesSortBottomSheet(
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
