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
import com.shrovia.player.util.isBookFinished
import com.shrovia.player.ui.theme.rememberShroviaHaptics
import kotlinx.coroutines.launch

@Composable
internal fun BookContextMenu(
    book: BookSummary,
    onFavoriteClick: () -> Unit,
    onDetailsClick: () -> Unit,
    onDeleteClick: () -> Unit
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
            onFavoriteClick()
        }
    )
    DropdownMenuItem(
        text = { Text("Details") },
        leadingIcon = {
            Icon(Icons.Default.Info, contentDescription = null)
        },
        onClick = {
            onDetailsClick()
        }
    )
    DropdownMenuItem(
        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        onClick = {
            onDeleteClick()
        }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GridBookItem(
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
                    BookContextMenu(
                        book = book,
                        onFavoriteClick = {
                            showMenu = false
                            onFavoriteClick()
                        },
                        onDetailsClick = {
                            showMenu = false
                            onDetailsClick()
                        },
                        onDeleteClick = {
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
internal fun ListBookItem(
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
                    BookContextMenu(
                        book = book,
                        onFavoriteClick = {
                            showMenu = false
                            onFavoriteClick()
                        },
                        onDetailsClick = {
                            showMenu = false
                            onDetailsClick()
                        },
                        onDeleteClick = {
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
