package com.shrovia.player.ui.player

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.shrovia.player.model.Chapter
import com.shrovia.player.playback.NetworkSpeedometer
import com.shrovia.player.playback.PlayerController
import com.shrovia.player.playback.PlaybackState
import com.shrovia.player.playback.SleepTimerMode
import com.shrovia.player.ui.components.ShroviaBackground
import com.shrovia.player.ui.components.GlassCard
import com.shrovia.player.ui.player.components.BookmarkSheet
import com.shrovia.player.ui.player.components.ChapterSelectionSheet
import com.shrovia.player.ui.player.components.SleepTimerSheet
import com.shrovia.player.ui.player.components.SlimSeekBar
import com.shrovia.player.ui.player.components.SpeedSheet
import com.shrovia.player.ui.player.fluid.AmbientEngine
import com.shrovia.player.ui.player.fluid.AmbientFluidBackdrop
import com.shrovia.player.ui.player.fluid.CoverPalette
import com.shrovia.player.ui.player.fluid.FluidPalette
import com.shrovia.player.ui.theme.ShroviaTheme
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun PlayerScreen(
    controller: PlayerController,
    onBackClick: () -> Unit,
    isPro: Boolean = true,
    onProClick: () -> Unit = {}
) {
    val book by controller.currentBook.collectAsStateWithLifecycle()
    val chapters by controller.chapters.collectAsStateWithLifecycle()
    val currentChapter by controller.currentChapter.collectAsStateWithLifecycle()
    val bookmarks by controller.bookmarks.collectAsStateWithLifecycle()
    val completedBook by controller.completedBook.collectAsStateWithLifecycle()
    val sleepTimerMode by controller.sleepTimerMode.collectAsStateWithLifecycle()
    val sleepTimerRemaining by controller.sleepTimerRemaining.collectAsStateWithLifecycle()
    val shakeToSnoozeEnabled by controller.shakeToSnoozeEnabled.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    // Rarely-changing playback flags, split from the hot position flow so the
    // 500 ms position ticks never recompose this screen body.
    val playing by produceState(false, controller) {
        controller.playbackState.map { it.isPlaying }.distinctUntilChanged().collect { value = it }
    }
    val buffering by produceState(false, controller) {
        controller.playbackState.map { it.isBuffering }.distinctUntilChanged().collect { value = it }
    }

    // Fluid engine + palette (spec: palette extracted once per cover, state lives in engine).
    // Playback-driven values (isPlaying, energy target) are pushed from a flow
    // collector below — the screen body no longer recomposes on every tick.
    val fluidEngine = remember { AmbientEngine() }
    FluidBinding(controller, fluidEngine)
    val themeBgInt = ShroviaTheme.colors.bgBase.toArgb()
    val themeAcInt = ShroviaTheme.colors.accentSecondary.toArgb()
    val fluidPalette by produceState<FluidPalette>(
        initialValue = run {
            val titleHue = ((book?.title?.hashCode() ?: 0) and 0x7FFFFFFF) % 360
            val bookColor = Color.hsv(titleHue.toFloat(), 0.78f, 0.92f)
            val compColor = Color.hsv((titleHue + 150f) % 360f, 0.65f, 0.95f)
            FluidPalette.fallback(
                android.graphics.Color.red(themeBgInt) / 255f, android.graphics.Color.green(themeBgInt) / 255f, android.graphics.Color.blue(themeBgInt) / 255f,
                bookColor.red, bookColor.green, bookColor.blue,
                compColor.red, compColor.green, compColor.blue
            )
        },
        key1 = book?.cover_art_path ?: book?.title
    ) {
        val path = book?.cover_art_path
        value = if (path != null && File(path).exists()) {
            withContext(Dispatchers.IO) { CoverPalette.extract(path, themeBgInt, themeAcInt) } ?: value
        } else {
            val titleHue = ((book?.title?.hashCode() ?: 0) and 0x7FFFFFFF) % 360
            val bookColor = Color.hsv(titleHue.toFloat(), 0.78f, 0.92f)
            val compColor = Color.hsv((titleHue + 150f) % 360f, 0.65f, 0.95f)
            FluidPalette.fallback(
                android.graphics.Color.red(themeBgInt) / 255f, android.graphics.Color.green(themeBgInt) / 255f, android.graphics.Color.blue(themeBgInt) / 255f,
                bookColor.red, bookColor.green, bookColor.blue,
                compColor.red, compColor.green, compColor.blue
            )
        }
    }

    // Cover geometry for the fluid's cover-centered field (normalized 0..1).
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    var coverCenterX by remember { mutableFloatStateOf(0.5f) }
    var coverCenterY by remember { mutableFloatStateOf(0.32f) }
    var coverRadiusW by remember { mutableFloatStateOf(0.38f) }

    var showChapterSheet by remember { mutableStateOf(false) }
    var showBookmarkSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }

    // Settings deep-links: open Sleep / Bookmarks sheets on arrival.
    val sheetRequest by controller.sheetRequest.collectAsStateWithLifecycle()
    LaunchedEffect(sheetRequest) {
        when (sheetRequest) {
            PlayerController.PlayerSheetRequest.Sleep -> {
                showSleepSheet = true
                controller.consumeSheetRequest()
            }
            PlayerController.PlayerSheetRequest.Bookmarks -> {
                showBookmarkSheet = true
                controller.consumeSheetRequest()
            }
            PlayerController.PlayerSheetRequest.None -> Unit
        }
    }

    if (book == null) {
        // Consume stale deep-links so they don't fire on the next loaded book.
        LaunchedEffect(sheetRequest) {
            if (sheetRequest != PlayerController.PlayerSheetRequest.None) {
                controller.consumeSheetRequest()
            }
        }
        EmptyPlayerView(onBackClick)
        return
    }

    ShroviaBackground {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { rootSize = it }
        ) {
            // Immersive backdrop: blurred cover at low opacity
            if (book?.cover_art_path != null && coverFileExists(book?.cover_art_path)) {
                val coverModel = remember(book?.cover_art_path) {
                    val p = book?.cover_art_path!!
                    if (p.startsWith("http://") || p.startsWith("https://")) p else File(p)
                }
                AsyncImage(
                    model = coverModel,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(50.dp),
                    contentScale = ContentScale.Crop,
                    alpha = 0.13f
                )
            }

            // Fluid atmosphere — drawn above the cover blur so it reads (spec: 1/2 res, GPU shader).
            AmbientFluidBackdrop(
                engine = fluidEngine,
                palette = fluidPalette,
                coverCenterX = coverCenterX,
                coverCenterY = coverCenterY,
                coverRadiusW = coverRadiusW,
                modifier = Modifier.fillMaxSize()
            )

            // Feathered gradient — very light so fluid colour breathes
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                ShroviaTheme.colors.bgBase.copy(alpha = 0.02f),
                                ShroviaTheme.colors.bgBase.copy(alpha = 0.08f),
                                ShroviaTheme.colors.bgBase.copy(alpha = 0.28f)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                // Top Bar (pinned with soft scrim gradient)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    ShroviaTheme.colors.bgBase.copy(alpha = 0.92f),
                                    ShroviaTheme.colors.bgBase.copy(alpha = 0.60f),
                                    Color.Transparent
                                )
                            )
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = ShroviaTheme.spacing.large, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PillIconButton(onClick = onBackClick) {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Close", tint = ShroviaTheme.colors.textPrimary)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Now Playing",
                                style = MaterialTheme.typography.labelMedium,
                                color = ShroviaTheme.colors.textSecondary
                            )
                            val isStream = book?.file_path?.let { it.startsWith("http://") || it.startsWith("https://") } == true
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = ShroviaTheme.colors.bgCard,
                                border = BorderStroke(1.dp, ShroviaTheme.colors.borderColor)
                            ) {
                                Text(
                                    text = if (isStream) "Stream" else "Local",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ShroviaTheme.colors.accentPrimary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                            if (isStream) {
                                StreamSpeedBadge()
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SleepChip(controller, onChipClick = { showSleepSheet = true })
                            Box {
                                PillIconButton(onClick = { showMoreMenu = true }) {
                                    Icon(Icons.Default.MoreVert, contentDescription = "More", tint = ShroviaTheme.colors.textPrimary)
                                }
                                DropdownMenu(
                                    expanded = showMoreMenu,
                                    onDismissRequest = { showMoreMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Chapters") },
                                        leadingIcon = { Icon(Icons.Default.MenuBook, contentDescription = null) },
                                        onClick = { showMoreMenu = false; showChapterSheet = true }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Playback Speed") },
                                        leadingIcon = { Icon(Icons.Default.Speed, contentDescription = null) },
                                        onClick = { showMoreMenu = false; showSpeedSheet = true }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Sleep Timer") },
                                        leadingIcon = { Icon(Icons.Default.Bedtime, contentDescription = null) },
                                        onClick = { showMoreMenu = false; showSleepSheet = true }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Bookmarks") },
                                        leadingIcon = { Icon(Icons.Default.Bookmark, contentDescription = null) },
                                        onClick = { showMoreMenu = false; showBookmarkSheet = true }
                                    )
                                    SkipSilenceMenuItem(controller)
                                    ChapterMarksMenuItem(controller)
                                }
                            }
                        }
                    }
                }

                // Playback error banner (self-collecting: recomposes only on error changes)
                ErrorBanner(controller)

                // Scrollable content
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = ShroviaTheme.spacing.large)
                        .padding(top = 4.dp, bottom = ShroviaTheme.glass.dock),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Artwork with glow — also feeds the fluid's cover center.
                    Box(
                        modifier = Modifier.onGloballyPositioned { coords ->
                            if (rootSize == IntSize.Zero) return@onGloballyPositioned
                            val pos = coords.positionInRoot()
                            val size = coords.size
                            val cx = (pos.x + size.width / 2f) / rootSize.width
                            val cy = (pos.y + size.height / 2f) / rootSize.height
                            coverCenterX = cx.coerceIn(0f, 1f)
                            coverCenterY = cy.coerceIn(0f, 1f)
                            coverRadiusW = (size.width * 0.55f / rootSize.width).coerceIn(0.12f, 0.6f)
                        }
                    ) {
                        PlayerArtwork(
                            coverArtPath = book?.cover_art_path,
                            isPlaying = playing,
                            accentColor = Color(fluidPalette.ac1R, fluidPalette.ac1G, fluidPalette.ac1B),
                            onRewind = { controller.skipBy(-15) },
                            onForward = { controller.skipBy(30) }
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Metadata
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = book?.title ?: "",
                            style = ShroviaTheme.typography.serifTitle,
                            color = ShroviaTheme.colors.textPrimary,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable(onClick = {})
                        ) {
                            Text(
                                text = book?.author ?: "Unknown Author",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                color = ShroviaTheme.colors.accentPrimary
                            )
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = null,
                                tint = ShroviaTheme.colors.accentPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        if (book?.narrator != null || book?.series != null) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = listOfNotNull(
                                    book?.series,
                                    book?.narrator?.let { "Narrated by $it" }
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.labelMedium,
                                color = ShroviaTheme.colors.textMuted,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Chapter card (single entry point to the chapter sheet)
                    if (chapters.isNotEmpty()) {
                        GlassCard(
                            onClick = { showChapterSheet = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Chapter ${(currentChapter?.chapter_index ?: 0) + 1} of ${chapters.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ShroviaTheme.colors.accentSecondary,
                                        maxLines = 1
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = currentChapter?.title ?: chapters.firstOrNull()?.title ?: "",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = ShroviaTheme.colors.textPrimary
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = ShroviaTheme.colors.textMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }

                    // Slim Seeker + timestamps (self-collecting leaves)
                    SeekSection(controller)

                    Spacer(modifier = Modifier.height(14.dp))

                    // Transport Controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PlayerIconButton(Icons.Default.Replay30, "Rewind 30s") { controller.skipBy(-30) }
                        PlayerIconButton(Icons.Default.SkipPrevious, "Previous Chapter", large = true) { controller.jumpToChapter(-1) }

                        Surface(
                            onClick = { controller.onPlayPauseTapped() },
                            modifier = Modifier
                                .size(72.dp)
                                .shadow(
                                    elevation = 20.dp,
                                    shape = RoundedCornerShape(50),
                                    ambientColor = ShroviaTheme.colors.accentSecondary.copy(alpha = 0.5f),
                                    spotColor = ShroviaTheme.colors.accentSecondary.copy(alpha = 0.5f)
                                ),
                            shape = RoundedCornerShape(50),
                            color = ShroviaTheme.colors.accentSecondary
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (buffering && !playing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(32.dp),
                                        color = ShroviaTheme.colors.onAccentSecondary,
                                        strokeWidth = 3.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = "Play/Pause",
                                        modifier = Modifier.size(36.dp),
                                        tint = ShroviaTheme.colors.onAccentSecondary
                                    )
                                }
                            }
                        }

                        PlayerIconButton(Icons.Default.SkipNext, "Next Chapter", large = true) { controller.jumpToChapter(1) }
                        PlayerIconButton(Icons.Default.Forward30, "Forward 30s") { controller.skipBy(30) }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Secondary glass panel: speed / sleep / bookmark / chapters
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SpeedPanelAction(controller, onOpen = { showSpeedSheet = true }, modifier = Modifier.weight(1f))
                            PanelDivider()
                            SleepPanelAction(controller, onOpen = { showSleepSheet = true }, modifier = Modifier.weight(1f))
                            PanelDivider()
                            PanelAction(
                                icon = Icons.Default.BookmarkBorder,
                                label = "Bookmarks",
                                modifier = Modifier.weight(1f)
                            ) { showBookmarkSheet = true }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Stats glass panel (self-collecting: position-driven values only)
                    StatsPanel(
                        controller = controller,
                        totalMs = book?.duration_ms ?: 0L,
                        currentChapter = currentChapter
                    )
                }
            }
        }

        // Sheets
        if (showChapterSheet) {
            ChapterSelectionSheet(
                chapters = chapters,
                currentChapterId = currentChapter?.chapter_id,
                onChapterClick = {
                    controller.seek(it.start_ms)
                    showChapterSheet = false
                },
                onDismiss = { showChapterSheet = false }
            )
        }

        if (showBookmarkSheet) {
            BookmarkSheet(
                bookmarks = bookmarks,
                onBookmarkClick = {
                    controller.seek(it.position_ms)
                    showBookmarkSheet = false
                },
                onDeleteClick = { controller.deleteBookmark(it.id) },
                onDismiss = { showBookmarkSheet = false },
                isPro = isPro,
                onProClick = onProClick,
                controller = controller
            )
        }

        if (showSpeedSheet) {
            // Only collected while the sheet is open.
            val sheetSpeed by controller.playbackState.map { it.speed }
                .distinctUntilChanged().collectAsStateWithLifecycle(initialValue = 1f)
            SpeedSheet(
                currentSpeed = sheetSpeed,
                onSpeedSelected = { controller.setSpeedForBook(it) },
                onDismiss = { showSpeedSheet = false }
            )
        }

        if (showSleepSheet) {
            SleepTimerSheet(
                onSelectCountdown = { controller.setSleepTimer(it) },
                onSelectEndOfChapter = { controller.setSleepTimerEndOfChapter() },
                onTurnOff = { controller.cancelSleepTimer() },
                shakeToSnoozeEnabled = shakeToSnoozeEnabled,
                onToggleShakeToSnooze = { controller.setShakeToSnooze(it) },
                isTimerActive = sleepTimerMode != SleepTimerMode.Off && sleepTimerRemaining > 0,
                onSnoozeClick = { controller.snoozeSleepTimer() },
                onDismiss = { showSleepSheet = false }
            )
        }

        completedBook?.let { finished ->
            val sizeMb = finished.file_size / (1024 * 1024)
            AlertDialog(
                onDismissRequest = { controller.consumeCompleted() },
                icon = {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = ShroviaTheme.colors.accentSecondary,
                        modifier = Modifier.size(36.dp)
                    )
                },
                title = {
                    Text(
                        text = "Book Completed!",
                        style = MaterialTheme.typography.headlineSmall,
                        color = ShroviaTheme.colors.textPrimary,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "You've finished listening to \"${finished.title}\".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ShroviaTheme.colors.textPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = if (sizeMb > 0) {
                                "Would you like to keep this in your library or free up $sizeMb MB of device storage?"
                            } else {
                                "Would you like to keep this in your library or remove the file?"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = ShroviaTheme.colors.textMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            coroutineScope.launch {
                                controller.deleteFinishedBook(context, finished)
                                onBackClick()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        ),
                        shape = RoundedCornerShape(ShroviaTheme.shapes.pill)
                    ) {
                        Text(
                            text = if (sizeMb > 0) "Free $sizeMb MB" else "Delete File",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onError
                        )
                    }
                },
                dismissButton = {
                    OutlinedButton(
                        onClick = { controller.consumeCompleted() },
                        shape = RoundedCornerShape(ShroviaTheme.shapes.pill),
                        border = BorderStroke(1.dp, ShroviaTheme.colors.borderColor)
                    ) {
                        Text(
                            text = "Keep in Library",
                            color = ShroviaTheme.colors.textPrimary
                        )
                    }
                },
                containerColor = ShroviaTheme.colors.bgElevated
            )
        }
    }
}

@Composable
private fun PillIconButton(
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(ShroviaTheme.shapes.pill),
        color = ShroviaTheme.colors.bgGlass,
        border = BorderStroke(1.dp, ShroviaTheme.colors.borderColor)
    ) {
        Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
private fun PanelDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(34.dp)
            .background(ShroviaTheme.colors.borderColor)
    )
}

@Composable
private fun PanelAction(
    icon: ImageVector,
    label: String,
    value: String? = null,
    active: Boolean = false,
    iconVisible: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (iconVisible) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) ShroviaTheme.colors.accentPrimary else ShroviaTheme.colors.textSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
        Text(
            text = value ?: label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (active) ShroviaTheme.colors.accentPrimary else ShroviaTheme.colors.textPrimary,
            maxLines = 1
        )
        Text(
            text = if (value != null) label else "",
            style = MaterialTheme.typography.labelSmall,
            color = if (active) ShroviaTheme.colors.accentPrimary else ShroviaTheme.colors.textMuted,
            maxLines = 1
        )
    }
}

@Composable
private fun StatSegment(
    icon: ImageVector,
    value: String,
    label: String,
    showRing: Int? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (showRing != null) {
            val ringAccent = ShroviaTheme.colors.accentPrimary
            Box(
                modifier = Modifier.size(22.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = 3.dp.toPx()
                    drawArc(
                        color = Color.White.copy(alpha = 0.1f),
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                        size = Size(size.width, size.height)
                    )
                    drawArc(
                        color = ringAccent,
                        startAngle = -90f,
                        sweepAngle = 360f * (showRing / 100f),
                        useCenter = false,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                        size = Size(size.width, size.height)
                    )
                }
            }
        } else {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ShroviaTheme.colors.textMuted,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(7.dp))
        Column {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = ShroviaTheme.colors.textPrimary,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = ShroviaTheme.colors.textMuted,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun EmptyPlayerView(onBackClick: () -> Unit) {
    ShroviaBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = ShroviaTheme.spacing.large),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                PillIconButton(onClick = onBackClick) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Close", tint = ShroviaTheme.colors.textPrimary)
                }
                Text(
                    text = "Now Playing",
                    style = MaterialTheme.typography.labelMedium,
                    color = ShroviaTheme.colors.textSecondary
                )
                Spacer(modifier = Modifier.size(40.dp))
            }

            Spacer(modifier = Modifier.weight(1f))

            Box(
                modifier = Modifier
                    .size(120.dp)
                    .shadow(
                        elevation = 20.dp,
                        shape = RoundedCornerShape(ShroviaTheme.shapes.card),
                        ambientColor = ShroviaTheme.colors.accentSecondary.copy(alpha = 0.35f),
                        spotColor = ShroviaTheme.colors.accentSecondary.copy(alpha = 0.35f)
                    )
                    .background(
                        Brush.verticalGradient(
                            listOf(ShroviaTheme.colors.bgElevated, ShroviaTheme.colors.bgCard)
                        ),
                        RoundedCornerShape(ShroviaTheme.shapes.card)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Headphones,
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    tint = ShroviaTheme.colors.accentPrimary
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "Nothing playing yet",
                style = ShroviaTheme.typography.serifTitle,
                color = ShroviaTheme.colors.textPrimary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Pick a book from your library\nto start listening",
                style = MaterialTheme.typography.bodyMedium,
                color = ShroviaTheme.colors.textSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onBackClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ShroviaTheme.colors.accentPrimary,
                    contentColor = ShroviaTheme.colors.onAccentPrimary
                ),
                shape = RoundedCornerShape(50)
            ) {
                Text("Browse Library", fontWeight = FontWeight.SemiBold)
            }

            Spacer(modifier = Modifier.weight(1f))
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun PlayerArtwork(
    coverArtPath: String?,
    isPlaying: Boolean,
    accentColor: Color = ShroviaTheme.colors.accentSecondary,
    onRewind: (() -> Unit)? = null,
    onForward: (() -> Unit)? = null
) {
    val ringColor by animateColorAsState(
        targetValue = accentColor.copy(alpha = if (isPlaying) 0.55f else 0.20f),
        animationSpec = tween(durationMillis = 400),
        label = "ring"
    )
    val glow by animateFloatAsState(
        targetValue = if (isPlaying) 34f else 12f,
        animationSpec = tween(durationMillis = 400),
        label = "glow"
    )
    val haptics = LocalHapticFeedback.current
    var gestureHint by remember { mutableStateOf<String?>(null) }
    var gestureSide by remember { mutableStateOf<Alignment>(Alignment.Center) }

    LaunchedEffect(gestureHint) {
        if (gestureHint != null) {
            kotlinx.coroutines.delay(650)
            gestureHint = null
        }
    }

    Box(
        modifier = Modifier
            .size(230.dp)
            .shadow(
                elevation = glow.dp,
                shape = RoundedCornerShape(ShroviaTheme.shapes.card),
                ambientColor = ringColor,
                spotColor = ringColor
            )
            .clip(RoundedCornerShape(ShroviaTheme.shapes.card))
            .background(
                brush = Brush.verticalGradient(
                    listOf(ShroviaTheme.colors.bgElevated, ShroviaTheme.colors.bgCard)
                ),
                shape = RoundedCornerShape(ShroviaTheme.shapes.card)
            )
            .pointerInput(onRewind, onForward) {
                detectTapGestures(
                    onDoubleTap = { offset ->
                        if (offset.x < size.width / 2f) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            gestureHint = "-15s"
                            gestureSide = Alignment.CenterStart
                            onRewind?.invoke()
                        } else {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            gestureHint = "+30s"
                            gestureSide = Alignment.CenterEnd
                            onForward?.invoke()
                        }
                    }
                )
            }
    ) {
        if (coverFileExists(coverArtPath)) {
            val coverModel = remember(coverArtPath) {
                if (coverArtPath!!.startsWith("http://") || coverArtPath.startsWith("https://")) coverArtPath else File(coverArtPath)
            }
            AsyncImage(
                model = coverModel,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            listOf(accentColor.copy(alpha = 0.25f), Color.Transparent)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.AutoStories,
                    contentDescription = null,
                    modifier = Modifier.size(80.dp),
                    tint = accentColor.copy(alpha = 0.85f)
                )
            }
        }

        // Double-tap visual feedback pill overlay
        if (gestureHint != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.35f)),
                contentAlignment = gestureSide
            ) {
                Surface(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    shape = RoundedCornerShape(50),
                    color = ShroviaTheme.colors.bgElevated.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.6f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (gestureHint == "-15s") Icons.Default.Replay else Icons.Default.FastForward,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = gestureHint ?: "",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = ShroviaTheme.colors.textPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerIconButton(
    icon: ImageVector,
    description: String,
    large: Boolean = false,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            modifier = Modifier.size(if (large) 38.dp else 30.dp),
            tint = ShroviaTheme.colors.textPrimary
        )
    }
}

/**
 * Pushes playback-driven values into the ambient engine from a flow
 * collector. Runs per tick without recomposing any UI.
 */
@Composable
private fun FluidBinding(controller: PlayerController, engine: AmbientEngine) {
    LaunchedEffect(controller) {
        controller.playbackState.collect { st ->
            engine.setPlaying(st.isPlaying)
            engine.setAudioTarget(if (st.isPlaying) 0.55f else 0.25f)
        }
    }
}

/** Countdown chip in the top bar; recomposes only while a timer runs. */
@Composable
private fun SleepChip(controller: PlayerController, onChipClick: () -> Unit) {
    val mode by controller.sleepTimerMode.collectAsStateWithLifecycle()
    val remaining by controller.sleepTimerRemaining.collectAsStateWithLifecycle()
    if (mode == SleepTimerMode.Off || remaining <= 0) return
    Surface(
        onClick = onChipClick,
        shape = RoundedCornerShape(ShroviaTheme.shapes.pill),
        color = ShroviaTheme.colors.accentSecondary.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, ShroviaTheme.colors.accentSecondary.copy(alpha = 0.3f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Bedtime,
                contentDescription = null,
                tint = ShroviaTheme.colors.accentPrimary,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = formatSleepTime(remaining),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = ShroviaTheme.colors.accentPrimary
            )
        }
    }
    Spacer(modifier = Modifier.width(8.dp))
}

@Composable
private fun SkipSilenceMenuItem(controller: PlayerController) {
    val skipSilence by controller.playbackState.map { it.skipSilence }
        .distinctUntilChanged().collectAsStateWithLifecycle(initialValue = false)
    DropdownMenuItem(
        text = { Text("Skip Silence") },
        trailingIcon = {
            if (skipSilence) {
                Icon(Icons.Default.Check, contentDescription = null, tint = ShroviaTheme.colors.accentPrimary)
            }
        },
        leadingIcon = { Icon(Icons.Default.FastForward, contentDescription = null) },
        onClick = { controller.setSkipSilenceForBook(!skipSilence) }
    )
}

@Composable
private fun ChapterMarksMenuItem(controller: PlayerController) {
    val showMarks by controller.showChapterMarks.collectAsStateWithLifecycle()
    DropdownMenuItem(
        text = { Text("Chapter Marks on Bar") },
        trailingIcon = {
            if (showMarks) {
                Icon(Icons.Default.Check, contentDescription = null, tint = ShroviaTheme.colors.accentPrimary)
            }
        },
        leadingIcon = { Icon(Icons.Default.Bookmarks, contentDescription = null) },
        onClick = { controller.setShowChapterMarks(!showMarks) }
    )
}

@Composable
private fun StreamSpeedBadge() {
    val snap by NetworkSpeedometer.snapshot.collectAsStateWithLifecycle()
    if (snap.isLocalSource) return
    val speedLabel = when {
        snap.throughputBps >= 1_048_576L -> String.format(java.util.Locale.US, "%.1f MB/s", snap.throughputBps / 1_048_576.0)
        snap.throughputBps >= 1_024L -> "${snap.throughputBps / 1_024L} KB/s"
        else -> snap.tier.label
    }
    val bufMins = snap.plan.maxBufferMs / 60_000
    val bufLabel = if (bufMins >= 1) "${bufMins}m buf" else "${snap.plan.maxBufferMs / 1000}s buf"
    val rttPart = if (snap.latencyMs > 0L) " · ${snap.latencyMs}ms" else ""
    Surface(
        shape = RoundedCornerShape(50),
        color = ShroviaTheme.colors.bgCard.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, ShroviaTheme.colors.borderColor)
    ) {
        Text(
            text = "$speedLabel$rttPart · $bufLabel",
            style = MaterialTheme.typography.labelSmall,
            color = ShroviaTheme.colors.textSecondary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun ErrorBanner(controller: PlayerController) {
    val state by controller.playbackState.collectAsStateWithLifecycle()
    state.error?.let { error ->
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ShroviaTheme.spacing.large, vertical = 4.dp),
            shape = RoundedCornerShape(ShroviaTheme.shapes.card),
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.9f)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = { controller.retryCurrentBook() },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "Retry",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Dismiss",
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier
                        .size(16.dp)
                        .clickable { controller.clearError() }
                )
            }
        }
    }
}

/** Seek bar + elapsed/remaining labels; the only per-tick UI on this screen. */
@Composable
private fun SeekSection(controller: PlayerController) {
    val state by controller.playbackState.collectAsStateWithLifecycle()
    val chapters by controller.chapters.collectAsStateWithLifecycle()
    val showChapterMarks by controller.showChapterMarks.collectAsStateWithLifecycle()
    val progress = if (state.durationMs > 0) state.positionMs.toFloat() / state.durationMs else 0f
    SlimSeekBar(
        progress = progress,
        onSeek = { controller.seek((it * state.durationMs).toLong()) },
        durationMs = state.durationMs,
        chapters = chapters,
        showChapterMarks = showChapterMarks,
        previewFormatter = ::formatTime
    )

    Spacer(modifier = Modifier.height(6.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(formatTime(state.positionMs), style = MaterialTheme.typography.labelSmall, color = ShroviaTheme.colors.textSecondary)
        Text("-" + formatTime(maxOf(0, state.durationMs - state.positionMs)), style = MaterialTheme.typography.labelSmall, color = ShroviaTheme.colors.textMuted)
    }
}

@Composable
private fun SpeedPanelAction(
    controller: PlayerController,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val speed by controller.playbackState.map { it.speed }
        .distinctUntilChanged().collectAsStateWithLifecycle(initialValue = 1f)
    PanelAction(
        icon = Icons.Default.Speed,
        iconVisible = false,
        label = "Speed",
        value = "${formatSpeed(speed)}x",
        modifier = modifier
    ) { onOpen() }
}

@Composable
private fun SleepPanelAction(
    controller: PlayerController,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mode by controller.sleepTimerMode.collectAsStateWithLifecycle()
    val remaining by controller.sleepTimerRemaining.collectAsStateWithLifecycle()
    val active = mode != SleepTimerMode.Off && remaining > 0
    PanelAction(
        icon = Icons.Default.Bedtime,
        label = "Sleep",
        value = if (active) formatSleepTime(remaining) else null,
        active = active,
        modifier = modifier
    ) { onOpen() }
}

@Composable
private fun StatsPanel(
    controller: PlayerController,
    totalMs: Long,
    currentChapter: com.shrovia.player.model.Chapter?
) {
    val state by controller.playbackState.collectAsStateWithLifecycle()
    val effectiveTotalMs = if (state.durationMs > 0L) state.durationMs else totalMs
    val completed = if (effectiveTotalMs > 0L) ((state.positionMs * 100) / effectiveTotalMs).toInt().coerceIn(0, 100) else 0
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatSegment(
                icon = Icons.Default.Schedule,
                value = formatTotal(effectiveTotalMs),
                label = "Total Time",
                modifier = Modifier.weight(1f)
            )
            PanelDivider()
            StatSegment(
                icon = Icons.Default.BarChart,
                value = "$completed%",
                label = "Completed",
                showRing = completed,
                modifier = Modifier.weight(1f)
            )
            PanelDivider()
            if (currentChapter != null) {
                StatSegment(
                    icon = Icons.Default.BookmarkBorder,
                    value = formatTotal(maxOf(0L, currentChapter.end_ms - state.positionMs)),
                    label = "Left in Ch.",
                    modifier = Modifier.weight(1f)
                )
                PanelDivider()
            }
            StatSegment(
                icon = Icons.Default.Headphones,
                value = formatTotal(maxOf(0L, effectiveTotalMs - state.positionMs)),
                label = "Left in Book",
                modifier = Modifier.weight(1f)
            )
        }
    }
}

private fun formatSpeed(speed: Float): String {
    return if (speed == speed.toInt().toFloat()) speed.toInt().toString() else "%.2f".format(speed)
}

/** Cached existence check — avoids disk stat on every recomposition (position ticker recomposes 2x/s). */
@Composable
private fun coverFileExists(path: String?): Boolean =
    path != null && androidx.compose.runtime.remember(path) {
        if (path.startsWith("http://") || path.startsWith("https://")) true else File(path).exists()
    }

private fun formatSleepTime(ms: Long): String {
    val totalSec = ms / 1000
    val hours = totalSec / 3600
    val minutes = (totalSec % 3600) / 60
    val seconds = totalSec % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

private fun formatTime(ms: Long): String {
    val seconds = (ms / 1000) % 60
    val minutes = (ms / (1000 * 60)) % 60
    val hours = ms / (1000 * 60 * 60)
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%02d:%02d".format(minutes, seconds)
}

private fun formatTotal(ms: Long): String {
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}