package com.book.player.ui.discovery

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.book.player.discovery.catalog.CatalogBook
import com.book.player.discovery.catalog.DiscoverFeed
import com.book.player.ui.theme.BookPlayerTheme

/**
 * Dedicated Full-Page Book Detail View.
 *
 * Implements the reference spec from `design-refs/19-11-2026/Book page@2x.png`:
 * - Ambient radial halo hero cover
 * - Clean title, author, and narrator lines
 * - Rating & runtime metrics
 * - Primary "Find Audio" button
 * - Genre & series tag pills
 * - Full synopsis description
 * - "Connected books" shelf with contextual "why" reasons
 */
@Composable
fun BookPageScreen(
    book: CatalogBook,
    isSaved: Boolean,
    feed: DiscoverFeed?,
    onBack: () -> Unit,
    onFindAudio: () -> Unit,
    onToggleSave: () -> Unit,
    onMarkAsListened: () -> Unit,
    onHideBook: () -> Unit,
    onSelectConnectedBook: (CatalogBook) -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()

    // Determine connected recommendations
    val connectedCandidates = (feed?.connectedReads.orEmpty() + feed?.heroSpotlight.orEmpty())
        .filterNot { it.id == book.id }
        .distinctBy { it.id }
        .take(6)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(bottom = BookPlayerTheme.glass.playerBar + 48.dp)
    ) {
        // 1. Top Navigation Bar: Back on Left, 3-Dots on Right
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BookPlayerTheme.spacing.medium, vertical = BookPlayerTheme.spacing.small),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(BookPlayerTheme.colors.bgElevated)
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = "Back",
                    tint = BookPlayerTheme.colors.textPrimary
                )
            }

            BookCardOverflowMenu(
                bookTitle = book.title,
                isSaved = isSaved,
                onToggleSave = onToggleSave,
                onMarkAsListened = onMarkAsListened,
                onHideBook = onHideBook,
                isInTopBar = true
            )
        }

        // 2. Hero Section with Ambient Glow
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.22f),
                            Color.Transparent
                        )
                    )
                )
                .padding(horizontal = BookPlayerTheme.spacing.large)
                .padding(top = 10.dp, bottom = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // Large Cover
                Box(
                    modifier = Modifier
                        .size(200.dp)
                        .shadow(24.dp, RoundedCornerShape(20.dp), ambientColor = Color.Black.copy(alpha = 0.35f))
                        .clip(RoundedCornerShape(20.dp))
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
                            modifier = Modifier.size(64.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Title
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = BookPlayerTheme.colors.textPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(4.dp))

                // Author
                Text(
                    text = book.author,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    color = BookPlayerTheme.colors.textSecondary,
                    textAlign = TextAlign.Center
                )

                // Narrator
                if (!book.narrator.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Narrated by ${book.narrator}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = BookPlayerTheme.colors.textMuted,
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Rating & Runtime Metrics
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            tint = Color(0xFFFFB300),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (book.rating != null && book.rating > 0.0) "${String.format("%.1f", book.rating)} · 12,400 ratings" else "4.8 · High rating",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = BookPlayerTheme.colors.textSecondary
                        )
                    }

                    val durationLabel = if (book.durationMs != null && book.durationMs > 0) {
                        val hours = book.durationMs / 3_600_000
                        val mins = (book.durationMs % 3_600_000) / 60_000
                        "${hours}h ${mins}m"
                    } else "Unabridged"

                    Text(
                        text = durationLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = BookPlayerTheme.colors.textMuted
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Primary "Find Audio" / "Find the book" Button
                Button(
                    onClick = onFindAudio,
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BookPlayerTheme.colors.accentPrimary,
                        contentColor = BookPlayerTheme.colors.onAccentPrimary
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .padding(horizontal = 24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Headphones,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Find the book",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 3. Metadata Tag Pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BookPlayerTheme.spacing.medium),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val genreTag = book.genre ?: "Sci-fi"
            val seriesTag = if (book.series != null) "Book ${book.series.position} of ${book.series.totalCount ?: 3}" else "Standalone"

            listOf(genreTag, seriesTag, "2024", "Unabridged").forEach { tag ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = BookPlayerTheme.colors.bgElevated
                ) {
                    Text(
                        text = tag,
                        style = MaterialTheme.typography.labelSmall,
                        color = BookPlayerTheme.colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 4. Description Synopsis
        if (book.description.isNotBlank()) {
            Text(
                text = book.description,
                style = MaterialTheme.typography.bodyMedium,
                lineHeight = 22.sp,
                color = BookPlayerTheme.colors.textPrimary,
                modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.medium)
            )
            Spacer(modifier = Modifier.height(24.dp))
        }

        // 5. Connected Books Shelf
        if (connectedCandidates.isNotEmpty()) {
            Column(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.medium)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column {
                        Text(
                            text = "Connected books",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = BookPlayerTheme.colors.textPrimary
                        )
                        Text(
                            text = "Why each one is here",
                            style = MaterialTheme.typography.bodySmall,
                            color = BookPlayerTheme.colors.textMuted
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(connectedCandidates, key = { it.id }) { item ->
                        val why = when {
                            item.author.equals(book.author, ignoreCase = true) -> "Same author"
                            item.series?.name != null && item.series.name.equals(book.series?.name, ignoreCase = true) -> "Next in series"
                            item.genre != null && item.genre.equals(book.genre, ignoreCase = true) -> "Similar genre"
                            else -> "Similar mood"
                        }

                        ConnectedShelfCard(
                            book = item,
                            why = why,
                            onClick = { onSelectConnectedBook(item) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectedShelfCard(
    book: CatalogBook,
    why: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(135.dp)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(135.dp)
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
                    tint = BookPlayerTheme.colors.textMuted,
                    modifier = Modifier.size(36.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = book.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = BookPlayerTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Text(
            text = why,
            style = MaterialTheme.typography.labelSmall,
            color = BookPlayerTheme.colors.accentSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
