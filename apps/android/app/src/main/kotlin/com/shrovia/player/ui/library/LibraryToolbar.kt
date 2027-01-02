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
internal fun LibraryHeader(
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
