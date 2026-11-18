package com.book.player.ui.repair

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.book.player.model.BookSummary
import com.book.player.ui.components.GlassCard
import com.book.player.ui.library.components.BookCover
import com.book.player.ui.theme.BookPlayerTheme
import com.book.player.ui.theme.BookPlayerTypography

@Composable
fun RepairScreen(
    viewModel: RepairViewModel,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPro: Boolean = true,
    onProClick: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsState()

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
        RepairTopBar(onBackClick = onBackClick)

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = BookPlayerTheme.spacing.large, vertical = BookPlayerTheme.spacing.medium)
        ) {
            if (!isPro) {
                item {
                    ProLockBanner(onProClick = onProClick)
                }
            }
            item {
                Text(
                    text = "We'll analyze and fix common issues in your audiobook to improve compatibility and metadata accuracy.",
                    style = MaterialTheme.typography.bodySmall,
                    color = BookPlayerTheme.colors.textMuted,
                    modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)
                )
            }

            if (uiState.books.isEmpty()) {
                item {
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = BookPlayerTheme.spacing.xlarge),
                        color = BookPlayerTheme.colors.bgGlass
                    ) {
                        Column(
                            modifier = Modifier.padding(BookPlayerTheme.spacing.xxlarge),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoStories,
                                contentDescription = null,
                                tint = BookPlayerTheme.colors.accentPrimary,
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.medium))
                            Text(
                                text = "No M4B audiobooks found",
                                style = MaterialTheme.typography.titleMedium,
                                color = BookPlayerTheme.colors.textPrimary
                            )
                            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.small))
                            Text(
                                text = "Scan your library to add audiobooks, then return here to repair them.",
                                style = MaterialTheme.typography.bodySmall,
                                color = BookPlayerTheme.colors.textMuted
                            )
                        }
                    }
                }
            } else {
                if (uiState.books.size > 1) {
                    item {
                        Box(modifier = if (!isPro) Modifier.alpha(0.5f) else Modifier) {
                            BookSelector(
                                books = uiState.books,
                                selected = uiState.selectedBook,
                                onSelected = if (isPro) viewModel::selectBook else { _ -> },
                                enabled = isPro,
                                modifier = Modifier.padding(vertical = BookPlayerTheme.spacing.large)
                            )
                        }
                    }
                }

                uiState.selectedBook?.let { book ->
                    item {
                        BookInfoSection(book = book, chapterCount = uiState.info?.chapter_count)
                    }
                    item {
                        PrivacyNote()
                    }
                    item {
                        ProcessSteps(phase = uiState.phase)
                    }
                    item {
                        WhatWeFixGrid()
                    }
                    item {
                        when (uiState.phase) {
                            RepairPhase.Done -> SuccessPanel(
                                path = uiState.repairedPath,
                                replaceError = uiState.replaceError,
                                onReplace = { viewModel.replaceOriginal() },
                                onRescan = { viewModel.refreshLibrary() },
                                onRepairAnother = { viewModel.resetRepair() }
                            )
                            RepairPhase.Error -> ErrorPanel(
                                message = uiState.errorMessage,
                                onRetry = { viewModel.runRepair() }
                            )
                            else -> {}
                        }
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(140.dp)) }
        }
    }

    RepairBottomBar(
        phase = uiState.phase,
        onRepairClick = { if (isPro) viewModel.runRepair() },
        isPro = isPro,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .then(if (!isPro) Modifier.alpha(0.5f) else Modifier)
    )
    }
}

@Composable
private fun ProLockBanner(onProClick: () -> Unit) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = BookPlayerTheme.spacing.medium),
        color = BookPlayerTheme.colors.bgGlass,
        border = BorderStroke(1.dp, BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(BookPlayerTheme.spacing.large),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.accentSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.medium))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "M4B Repair is Pro — fix metadata & structure with Pro",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = BookPlayerTheme.colors.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.small))
                    Surface(
                        shape = RoundedCornerShape(BookPlayerTheme.shapes.pill),
                        color = BookPlayerTheme.colors.accentSecondary,
                        border = BorderStroke(1.dp, BookPlayerTheme.colors.borderColor)
                    ) {
                        Text(
                            text = "PRO",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = BookPlayerTheme.colors.onAccentSecondary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.small))
                Surface(
                    onClick = onProClick,
                    shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                    color = BookPlayerTheme.colors.accentSecondary,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "See Pro",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = BookPlayerTheme.colors.onAccentSecondary,
                        modifier = Modifier.padding(vertical = 10.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun RepairTopBar(onBackClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = BookPlayerTheme.spacing.large, vertical = BookPlayerTheme.spacing.medium)
    ) {
        Surface(
            onClick = onBackClick,
            shape = CircleShape,
            color = BookPlayerTheme.colors.bgGlass,
            border = BorderStroke(1.dp, BookPlayerTheme.colors.borderColor),
            modifier = Modifier.size(40.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.ChevronLeft,
                    contentDescription = "Go back",
                    tint = BookPlayerTheme.colors.textPrimary
                )
            }
        }
        Text(
            text = "Repair Audiobook",
            style = BookPlayerTypography.serifTitle,
            color = BookPlayerTheme.colors.textPrimary,
            modifier = Modifier.align(Alignment.Center)
        )
    }
}

@Composable
private fun BookSelector(
    books: List<BookSummary>,
    selected: BookSummary?,
    onSelected: (BookSummary) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.medium)
    ) {
        items(books) { book ->
            val isSelected = book.book_id == selected?.book_id
            val borderColor by animateColorAsState(
                targetValue = if (isSelected) BookPlayerTheme.colors.accentSecondary else BookPlayerTheme.colors.borderColor,
                label = "border"
            )
            Surface(
                onClick = { if (enabled) onSelected(book) },
                enabled = enabled,
                shape = RoundedCornerShape(BookPlayerTheme.shapes.medium),
                color = if (isSelected) BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.12f) else BookPlayerTheme.colors.bgGlass,
                border = BorderStroke(if (isSelected) 2.dp else 1.dp, borderColor)
            ) {
                Row(
                    modifier = Modifier.padding(BookPlayerTheme.spacing.small),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BookCover(
                        coverPath = book.cover_art_path,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(BookPlayerTheme.shapes.small))
                    )
                    Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.small))
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.labelMedium,
                        color = BookPlayerTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 140.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun BookInfoSection(book: BookSummary, chapterCount: Int?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = BookPlayerTheme.spacing.medium),
        horizontalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.large),
        verticalAlignment = Alignment.Top
    ) {
        BookCover(
            coverPath = book.cover_art_path,
            modifier = Modifier
                .width(112.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(BookPlayerTheme.shapes.medium))
                .shadow(
                    elevation = 12.dp,
                    shape = RoundedCornerShape(BookPlayerTheme.shapes.medium),
                    ambientColor = BookPlayerTheme.colors.shadowColor
                )
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = book.title,
                style = BookPlayerTypography.serifSection,
                color = BookPlayerTheme.colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = book.author ?: "Unknown Author",
                style = MaterialTheme.typography.bodySmall,
                color = BookPlayerTheme.colors.accentPrimary
            )
            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.small))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Headphones,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.textMuted,
                    modifier = Modifier.size(12.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = formatDuration(book.duration_ms),
                    style = MaterialTheme.typography.labelSmall,
                    color = BookPlayerTheme.colors.textMuted
                )
                Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.small))
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(12.dp)
                        .background(BookPlayerTheme.colors.borderColor)
                )
                Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.small))
                Icon(
                    imageVector = Icons.Default.MenuBook,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.textMuted,
                    modifier = Modifier.size(12.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (chapterCount != null) "$chapterCount Chapters" else "Chapters",
                    style = MaterialTheme.typography.labelSmall,
                    color = BookPlayerTheme.colors.textMuted
                )
                Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.small))
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(12.dp)
                        .background(BookPlayerTheme.colors.borderColor)
                )
                Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.small))
                Text(
                    text = "M4B",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = BookPlayerTheme.colors.textSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(BookPlayerTheme.colors.bgCardHover)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun PrivacyNote() {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = BookPlayerTheme.spacing.large)
    ) {
        Row(
            modifier = Modifier.padding(BookPlayerTheme.spacing.medium),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Shield,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.accentPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.medium))
            Column {
                Text(
                    text = "We'll keep your original file safe and create a repaired copy.",
                    style = MaterialTheme.typography.bodySmall,
                    color = BookPlayerTheme.colors.textPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = BookPlayerTheme.colors.textMuted,
                        modifier = Modifier.size(10.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Your data is never shared or uploaded.",
                        style = MaterialTheme.typography.labelSmall,
                        color = BookPlayerTheme.colors.textMuted
                    )
                }
            }
        }
    }
}

private data class StepSpec(
    val title: String,
    val subtitle: String,
    val icon: ImageVector
)

private val repairSteps = listOf(
    StepSpec("Analyzing Audiobook", "Reading file and checking structure...", Icons.Default.Analytics),
    StepSpec("Inspecting Metadata", "Checking title, author, narrator, and tags...", Icons.Default.FormatListBulleted),
    StepSpec("Inspecting Chapters", "Reading chapter markers and names...", Icons.Default.MenuBook),
    StepSpec("Repairing Issues", "Fixing metadata, chapters, and structure...", Icons.Default.Build),
    StepSpec("Verifying File", "Validating file integrity and compatibility...", Icons.Default.CheckCircle)
)

private fun stepState(phase: RepairPhase, index: Int): StepState {
    if (phase == RepairPhase.Error) {
        return when {
            index < 3 -> StepState.Done
            index == 3 -> StepState.Error
            else -> StepState.Pending
        }
    }
    val activeOrdinal = when (phase) {
        RepairPhase.Idle -> -1
        RepairPhase.Analyzing -> 0
        RepairPhase.InspectingMetadata -> 1
        RepairPhase.InspectingChapters -> 2
        RepairPhase.Repairing -> 3
        RepairPhase.Done -> 4
        RepairPhase.Error -> 3
    }
    return when {
        index < activeOrdinal -> StepState.Done
        index == activeOrdinal && phase == RepairPhase.Done -> StepState.Done
        index == activeOrdinal -> StepState.Active
        else -> StepState.Pending
    }
}

enum class StepState { Pending, Active, Done, Error }

@Composable
private fun ProcessSteps(phase: RepairPhase) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = BookPlayerTheme.spacing.large)
    ) {
        Box(modifier = Modifier.padding(BookPlayerTheme.spacing.large)) {
            Box(
                modifier = Modifier
                    .padding(start = 20.dp, top = 20.dp, bottom = 20.dp)
                    .width(2.dp)
                    .fillMaxHeight()
                    .background(BookPlayerTheme.colors.borderColor)
            )
            Column {
                repairSteps.forEachIndexed { index, step ->
                    RepairStepRow(
                        spec = step,
                        state = stepState(phase, index),
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RepairStepRow(
    spec: StepSpec,
    state: StepState,
    modifier: Modifier = Modifier
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val iconColor = when (state) {
            StepState.Done, StepState.Active -> BookPlayerTheme.colors.accentSecondary
            StepState.Pending -> BookPlayerTheme.colors.textMuted
            StepState.Error -> MaterialTheme.colorScheme.error
        }
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(
                    when (state) {
                        StepState.Active -> BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.12f)
                        StepState.Done -> BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.18f)
                        StepState.Pending -> BookPlayerTheme.colors.bgCardHover
                        StepState.Error -> MaterialTheme.colorScheme.error.copy(alpha = 0.18f)
                    }
                )
                .then(
                    if (state == StepState.Active) {
                        Modifier.shadow(
                            elevation = 8.dp,
                            shape = CircleShape,
                            ambientColor = BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.5f),
                            spotColor = BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.5f)
                        )
                    } else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = spec.icon,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.medium))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = spec.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = when (state) {
                    StepState.Pending -> BookPlayerTheme.colors.textMuted
                    StepState.Error -> MaterialTheme.colorScheme.error
                    else -> BookPlayerTheme.colors.textPrimary
                }
            )
            if (state == StepState.Active) {
                Text(
                    text = spec.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = BookPlayerTheme.colors.textMuted
                )
            }
        }
        if (state == StepState.Active) {
            val progress by animateFloatAsState(
                targetValue = 0.65f,
                animationSpec = tween(1200),
                label = "stepProgress"
            )
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(BookPlayerTheme.colors.bgCardHover)
            ) {
                StepSpinner(modifier = Modifier.fillMaxSize(), progress = progress)
            }
        } else if (state == StepState.Done) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.accentSecondary,
                    modifier = Modifier.size(14.dp)
                )
            }
        } else if (state == StepState.Error) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun StepSpinner(modifier: Modifier, progress: Float) {
    val accent = BookPlayerTheme.colors.accentSecondary
    Canvas(modifier = modifier) {
        drawArc(
            color = accent,
            startAngle = -90f,
            sweepAngle = 360f * progress,
            useCenter = false,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
            topLeft = Offset(3.dp.toPx(), 3.dp.toPx()),
            size = Size(size.width - 6.dp.toPx(), size.height - 6.dp.toPx())
        )
    }
}

@Composable
private fun WhatWeFixGrid() {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = BookPlayerTheme.spacing.large)
    ) {
        Column(modifier = Modifier.padding(BookPlayerTheme.spacing.large)) {
            Text(
                text = "What we fix",
                style = BookPlayerTypography.serifSection,
                color = BookPlayerTheme.colors.textPrimary
            )
            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.medium))
            val tiles = listOf(
                Triple("Metadata", "Title, author, narrator & more", Icons.Default.FormatListBulleted),
                Triple("Cover Art", "Missing or incorrect covers", Icons.Default.Image),
                Triple("Chapters", "Missing, incorrect or unordered chapters", Icons.Default.MenuBook),
                Triple("File Structure", "M4B container & encoding problems", Icons.Default.Analytics),
                Triple("Audio Streams", "Codec, bitrate & stream issues", Icons.Default.GraphicEq),
                Triple("Compatibility", "Optimize for all devices", Icons.Default.Devices)
            )
            tiles.chunked(2).forEach { rowTiles ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = BookPlayerTheme.spacing.medium),
                    horizontalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.medium)
                ) {
                    rowTiles.forEach { (title, subtitle, icon) ->
                        RepairTile(title = title, subtitle = subtitle, icon = icon, modifier = Modifier.weight(1f))
                    }
                    if (rowTiles.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun RepairTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(BookPlayerTheme.shapes.medium))
            .background(BookPlayerTheme.colors.bgCardHover.copy(alpha = 0.5f))
            .border(BorderStroke(1.dp, BookPlayerTheme.colors.borderColor), RoundedCornerShape(BookPlayerTheme.shapes.medium))
            .padding(BookPlayerTheme.spacing.medium),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = BookPlayerTheme.colors.accentSecondary,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.small))
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = BookPlayerTheme.colors.textPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = BookPlayerTheme.colors.textMuted,
                lineHeight = 14.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SuccessPanel(
    path: String?,
    replaceError: String?,
    onReplace: () -> Unit,
    onRescan: () -> Unit,
    onRepairAnother: () -> Unit
) {
    var showReplaceConfirm by remember { mutableStateOf(false) }

    if (showReplaceConfirm) {
        AlertDialog(
            onDismissRequest = { showReplaceConfirm = false },
            containerColor = BookPlayerTheme.colors.bgCard,
            title = {
                Text(
                    text = "Replace Original?",
                    style = BookPlayerTypography.serifSection,
                    color = BookPlayerTheme.colors.textPrimary
                )
            },
            text = {
                Text(
                    text = "The original file will be deleted and the repaired copy will take its place. This cannot be undone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = BookPlayerTheme.colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showReplaceConfirm = false
                    onReplace()
                }) {
                    Text("Delete & Replace", color = BookPlayerTheme.colors.statusError)
                }
            },
            dismissButton = {
                TextButton(onClick = { showReplaceConfirm = false }) {
                    Text("Keep Both", color = BookPlayerTheme.colors.textSecondary)
                }
            }
        )
    }

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = BookPlayerTheme.spacing.large),
        color = BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.3f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(BookPlayerTheme.spacing.large),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = BookPlayerTheme.colors.accentSecondary,
                modifier = Modifier.size(36.dp)
            )
            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.small))
            Text(
                text = "Repair Complete",
                style = BookPlayerTypography.serifSection,
                color = BookPlayerTheme.colors.textPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Your repaired copy is saved next to the original.",
                style = MaterialTheme.typography.bodySmall,
                color = BookPlayerTheme.colors.textMuted
            )
            path?.let {
                Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.small))
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelSmall,
                    color = BookPlayerTheme.colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.medium)
            ) {
                Surface(
                    onClick = onRepairAnother,
                    shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                    color = BookPlayerTheme.colors.bgCardHover,
                    border = BorderStroke(1.dp, BookPlayerTheme.colors.borderColor),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "Repair Another",
                        style = MaterialTheme.typography.labelLarge,
                        color = BookPlayerTheme.colors.textPrimary,
                        modifier = Modifier.padding(vertical = 12.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        overflow = TextOverflow.Ellipsis,
                        maxLines = 1
                    )
                }
                Surface(
                    onClick = onRescan,
                    shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                    color = BookPlayerTheme.colors.accentSecondary,
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            tint = BookPlayerTheme.colors.onAccentSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Rescan Library",
                            style = MaterialTheme.typography.labelLarge,
                            color = BookPlayerTheme.colors.onAccentSecondary
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.medium))
            Surface(
                onClick = { showReplaceConfirm = true },
                shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                color = Color.Transparent,
                border = BorderStroke(1.dp, BookPlayerTheme.colors.statusError.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large, vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = null,
                        tint = BookPlayerTheme.colors.statusError,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Replace Original",
                            style = MaterialTheme.typography.labelLarge,
                            color = BookPlayerTheme.colors.statusError
                        )
                        Text(
                            text = "Delete the original file and keep the repaired copy",
                            style = MaterialTheme.typography.bodySmall,
                            color = BookPlayerTheme.colors.textMuted
                        )
                    }
                }
            }
            replaceError?.let {
                Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.small))
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = BookPlayerTheme.colors.statusError,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun ErrorPanel(
    message: String?,
    onRetry: () -> Unit
) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = BookPlayerTheme.spacing.large),
        color = BookPlayerTheme.colors.statusError.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, BookPlayerTheme.colors.statusError.copy(alpha = 0.3f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(BookPlayerTheme.spacing.large),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = BookPlayerTheme.colors.statusError,
                modifier = Modifier.size(32.dp)
            )
            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.small))
            Text(
                text = "Repair Failed",
                style = BookPlayerTypography.serifSection,
                color = BookPlayerTheme.colors.textPrimary
            )
            message?.let {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = BookPlayerTheme.colors.textMuted,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))
            Surface(
                onClick = onRetry,
                shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                color = BookPlayerTheme.colors.accentSecondary,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Try Again",
                    style = MaterialTheme.typography.labelLarge,
                    color = BookPlayerTheme.colors.onAccentSecondary,
                    modifier = Modifier.padding(vertical = 12.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun RepairBottomBar(
    phase: RepairPhase,
    onRepairClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPro: Boolean = true
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        BookPlayerTheme.colors.bgBase.copy(alpha = 0f),
                        BookPlayerTheme.colors.bgBase
                    )
                )
            )
            .padding(horizontal = BookPlayerTheme.spacing.large, vertical = BookPlayerTheme.spacing.medium)
    ) {
        when (phase) {
            RepairPhase.Idle -> {
                Surface(
                    onClick = onRepairClick,
                    enabled = isPro,
                    shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                    color = BookPlayerTheme.colors.accentSecondary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(
                            elevation = 16.dp,
                            shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                            ambientColor = BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.5f),
                            spotColor = BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.5f)
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 14.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Build,
                            contentDescription = null,
                            tint = BookPlayerTheme.colors.onAccentSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Analyze & Repair",
                            style = MaterialTheme.typography.titleMedium,
                            color = BookPlayerTheme.colors.onAccentSecondary
                        )
                    }
                }
            }
            RepairPhase.Done, RepairPhase.Error -> {
                Spacer(modifier = Modifier.height(8.dp))
            }
            else -> {
                RepairProgressPanel(phase = phase)
            }
        }
    }
}

@Composable
private fun RepairProgressPanel(phase: RepairPhase) {
    val progress = when (phase) {
        RepairPhase.Analyzing -> 0.25f
        RepairPhase.InspectingMetadata -> 0.45f
        RepairPhase.InspectingChapters -> 0.65f
        RepairPhase.Repairing -> 0.85f
        else -> 1f
    }
    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(600),
        label = "repairProgress"
    )
    val trackColor = BookPlayerTheme.colors.borderColor
    val accent = BookPlayerTheme.colors.accentSecondary
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        color = BookPlayerTheme.colors.bgGlass
    ) {
        Row(
            modifier = Modifier.padding(BookPlayerTheme.spacing.large),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawArc(
                        color = trackColor,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                        topLeft = Offset(3.dp.toPx(), 3.dp.toPx()),
                        size = Size(size.width - 6.dp.toPx(), size.height - 6.dp.toPx())
                    )
                    drawArc(
                        color = accent,
                        startAngle = -90f,
                        sweepAngle = 360f * animatedProgress,
                        useCenter = false,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                        topLeft = Offset(3.dp.toPx(), 3.dp.toPx()),
                        size = Size(size.width - 6.dp.toPx(), size.height - 6.dp.toPx())
                    )
                }
            }
            Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.large))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Repairing...",
                    style = BookPlayerTypography.serifSection,
                    color = BookPlayerTheme.colors.textPrimary
                )
                Text(
                    text = "Please don't close the app",
                    style = MaterialTheme.typography.bodySmall,
                    color = BookPlayerTheme.colors.textMuted
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Analytics,
                        contentDescription = null,
                        tint = BookPlayerTheme.colors.textMuted,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "This may take a few minutes",
                        style = MaterialTheme.typography.labelSmall,
                        color = BookPlayerTheme.colors.textMuted.copy(alpha = 0.7f)
                    )
                }
            }
            Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.medium))
            Text(
                text = "${(animatedProgress * 100).toInt()}%",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = BookPlayerTheme.colors.textPrimary
            )
        }
    }
}

private fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}