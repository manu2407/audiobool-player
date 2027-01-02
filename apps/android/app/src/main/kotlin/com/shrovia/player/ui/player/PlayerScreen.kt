package com.shrovia.player.ui.player

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.shrovia.player.model.Chapter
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
import com.shrovia.player.ui.player.components.StreamStatusStrip
import com.shrovia.player.ui.player.fluid.AmbientEngine
import com.shrovia.player.ui.player.fluid.AmbientFluidBackdrop
import com.shrovia.player.ui.player.fluid.CoverPalette
import com.shrovia.player.ui.player.fluid.FluidPalette
import com.shrovia.player.ui.theme.ShroviaSprings
import com.shrovia.player.ui.theme.ShroviaTheme
import com.shrovia.player.ui.theme.frostedGlassPill
import com.shrovia.player.ui.theme.rememberReducedMotion
import com.shrovia.player.ui.theme.rememberShroviaHaptics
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
    var isTouchLocked by remember { mutableStateOf(false) }
    var showZoneHints by remember { mutableStateOf(false) }
    var lockPulseNonce by remember { mutableIntStateOf(0) }
    val coroutineScopeForHaptics = rememberCoroutineScope()
    val haptics = rememberShroviaHaptics(scope = coroutineScopeForHaptics)
    val sleepMode by controller.sleepTimerMode.collectAsStateWithLifecycle()
    val currentSpeed by controller.playbackState.map { it.speed }
        .distinctUntilChanged().collectAsStateWithLifecycle(initialValue = 1f)

    LaunchedEffect(book?.book_id) {
        if (book != null) {
            showZoneHints = true
            kotlinx.coroutines.delay(3500)
            showZoneHints = false
        }
    }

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
                    com.shrovia.player.kestrel.KestrelPlugin.resolveUiCoverModel(p)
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

            // Shade the status-bar inset too, so the cover glow does not form a bright band above the player bar.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsTopHeight(WindowInsets.statusBars)
                    .align(Alignment.TopCenter)
                    .background(ShroviaTheme.colors.bgBase.copy(alpha = 0.92f))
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
                        PillIconButton(
                            onClick = { if (!isTouchLocked) onBackClick() },
                            enabled = !isTouchLocked
                        ) {
                            Icon(
                                Icons.Default.KeyboardArrowDown,
                                contentDescription = "Close",
                                tint = ShroviaTheme.colors.textPrimary.copy(alpha = if (isTouchLocked) 0.45f else 1f)
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LiquidGlassPillButton(
                                onClick = { if (!isTouchLocked) showSpeedSheet = true },
                                enabled = !isTouchLocked,
                                minWidth = 44.dp
                            ) {
                                Text(
                                    text = "${formatSpeed(currentSpeed)}x",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ShroviaTheme.colors.textPrimary.copy(alpha = if (isTouchLocked) 0.45f else 1f),
                                    modifier = Modifier.padding(horizontal = 10.dp)
                                )
                            }
                            PillIconButton(
                                onClick = { if (!isTouchLocked) showSleepSheet = true },
                                enabled = !isTouchLocked,
                                active = sleepMode != SleepTimerMode.Off
                            ) {
                                Icon(
                                    Icons.Default.Bedtime,
                                    contentDescription = "Sleep Timer",
                                    tint = ShroviaTheme.colors.textPrimary.copy(alpha = if (isTouchLocked) 0.45f else 1f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            PillIconButton(
                                onClick = { showBookmarkSheet = true },
                                enabled = true,
                                active = bookmarks.isNotEmpty()
                            ) {
                                Icon(
                                    Icons.Default.BookmarkBorder,
                                    contentDescription = "Bookmarks",
                                    tint = ShroviaTheme.colors.textPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            PillIconButton(
                                onClick = {
                                    haptics.firmConfirm()
                                    isTouchLocked = !isTouchLocked
                                },
                                active = isTouchLocked,
                                useCustomHaptic = true,
                                pulseNonce = lockPulseNonce
                            ) {
                                Icon(
                                    imageVector = if (isTouchLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                    contentDescription = if (isTouchLocked) "Unlock" else "Lock",
                                    tint = if (isTouchLocked) ShroviaTheme.colors.accentSecondary else ShroviaTheme.colors.textPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Box {
                            PillIconButton(
                                onClick = { if (!isTouchLocked) showMoreMenu = true },
                                enabled = !isTouchLocked
                            ) {
                                Icon(
                                    Icons.Default.MoreVert,
                                    contentDescription = "More",
                                    tint = ShroviaTheme.colors.textPrimary.copy(alpha = if (isTouchLocked) 0.45f else 1f)
                                )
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

                // Playback error banner (self-collecting: recomposes only on error changes)
                ErrorBanner(controller)

                // Scrollable content (Title above artwork, gesture cover stage, scrubber, chapter pill)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = ShroviaTheme.spacing.large)
                        .padding(top = 6.dp, bottom = ShroviaTheme.glass.dock),
                    horizontalAlignment = Alignment.Start
                ) {
                    // Metadata ABOVE Artwork + Sleep Timer Countdown Pill on the right
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = book?.series ?: book?.title ?: "",
                                style = ShroviaTheme.typography.serifTitle,
                                color = ShroviaTheme.colors.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!book?.series.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = book?.title ?: "",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ShroviaTheme.colors.textPrimary.copy(alpha = 0.92f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = listOfNotNull(
                                    "By ${book?.author ?: "Unknown Author"}",
                                    book?.narrator?.let { "Narrated by $it" }
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = ShroviaTheme.colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        SleepChip(
                            controller = controller,
                            enabled = !isTouchLocked,
                            onChipClick = { if (!isTouchLocked) showSleepSheet = true }
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Interactive Gesture Cover Stage (Left -15s | Center Play/Pause | Right +30s)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { coords ->
                                if (rootSize == IntSize.Zero) return@onGloballyPositioned
                                val pos = coords.positionInRoot()
                                val size = coords.size
                                val cx = (pos.x + size.width / 2f) / rootSize.width
                                val cy = (pos.y + size.height / 2f) / rootSize.height
                                coverCenterX = cx.coerceIn(0f, 1f)
                                coverCenterY = cy.coerceIn(0f, 1f)
                                coverRadiusW = (size.width * 0.55f / rootSize.width).coerceIn(0.12f, 0.6f)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        PlayerArtwork(
                            coverArtPath = book?.cover_art_path,
                            isPlaying = playing,
                            accentColor = Color(fluidPalette.ac1R, fluidPalette.ac1G, fluidPalette.ac1B),
                            showZoneHints = showZoneHints,
                            isTouchLocked = isTouchLocked,
                            onDismissHint = { showZoneHints = false },
                            onLockedReject = { lockPulseNonce++ },
                            onPlayPause = { controller.onPlayPauseTapped() },
                            onRewind = { controller.skipBy(-30) },
                            onForward = { controller.skipBy(30) }
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Slim Seeker + timestamps (disabled when touch-locked)
                    SeekSection(controller, enabled = !isTouchLocked)

                    Spacer(modifier = Modifier.height(8.dp))

                    val isStream = book?.file_path?.let {
                        com.shrovia.player.kestrel.KestrelPlugin.isStreamingUri(it)
                    } == true
                    if (isStream) {
                        StreamStatusStrip()
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    // Bottom Chapter Selector Liquid Glass Card
                    if (chapters.isNotEmpty()) {
                        val chapShape = RoundedCornerShape(18.dp)
                        val chapInteraction = remember { MutableInteractionSource() }
                        val chapPressed by chapInteraction.collectIsPressedAsState()
                        val reducedMotion = rememberReducedMotion()
                        val chapScale by animateFloatAsState(
                            targetValue = if (chapPressed && !isTouchLocked && !reducedMotion) 0.988f else 1f,
                            animationSpec = when {
                                reducedMotion -> tween(0)
                                chapPressed -> ShroviaSprings.PressDown
                                else -> ShroviaSprings.SpongeRebound
                            },
                            label = "chapPillScale"
                        )
                        val chapTranslatePx by animateFloatAsState(
                            targetValue = if (chapPressed && !isTouchLocked && !reducedMotion) with(LocalDensity.current) { 1.dp.toPx() } else 0f,
                            animationSpec = when {
                                reducedMotion -> tween(0)
                                chapPressed -> ShroviaSprings.PressDown
                                else -> ShroviaSprings.SpongeRebound
                            },
                            label = "chapPillTranslate"
                        )
                        Surface(
                            onClick = {
                                if (!isTouchLocked) {
                                    haptics.lightTick()
                                    showChapterSheet = true
                                }
                            },
                            enabled = !isTouchLocked,
                            interactionSource = chapInteraction,
                            shape = chapShape,
                            color = Color.Transparent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    scaleX = chapScale
                                    scaleY = chapScale
                                    translationY = chapTranslatePx
                                }
                                .alpha(if (isTouchLocked) 0.55f else 1f)
                                .shadow(14.dp, chapShape, ambientColor = Color.Black.copy(alpha = 0.45f))
                                .frostedGlassPill(shape = chapShape, active = false)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(ShroviaTheme.shapes.pill),
                                    color = ShroviaTheme.colors.accentPrimary.copy(alpha = 0.20f),
                                    border = BorderStroke(1.dp, ShroviaTheme.colors.accentPrimary.copy(alpha = 0.45f))
                                ) {
                                    Text(
                                        text = "Ch. ${(currentChapter?.chapter_index ?: 0) + 1} / ${chapters.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ShroviaTheme.colors.accentPrimaryLight,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                                Text(
                                    text = currentChapter?.title ?: chapters.firstOrNull()?.title ?: "",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = ShroviaTheme.colors.textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = ShroviaTheme.colors.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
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
            SleepTimerSheetHost(
                controller = controller,
                onDismiss = { showSleepSheet = false }
            )
        }

        completedBook?.let { finished ->
            if (com.shrovia.player.kestrel.KestrelPlugin.isStreamingUri(finished.file_path)) {
                LaunchedEffect(finished.book_id) { controller.consumeCompleted() }
                return@let
            }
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
private fun LiquidGlassPillButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    active: Boolean = false,
    useCustomHaptic: Boolean = false,
    pulseNonce: Int = 0,
    minWidth: androidx.compose.ui.unit.Dp = 40.dp,
    content: @Composable () -> Unit
) {
    val pillShape = RoundedCornerShape(ShroviaTheme.shapes.pill)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = rememberReducedMotion()
    val haptics = rememberShroviaHaptics()
    val pulseScale = remember { Animatable(1f) }
    LaunchedEffect(pulseNonce) {
        if (pulseNonce > 0 && !reducedMotion) {
            pulseScale.animateTo(1.18f, ShroviaSprings.PressDown)
            pulseScale.animateTo(1f, ShroviaSprings.SpongeRebound)
        }
    }
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && enabled && !reducedMotion) 0.96f else 1f,
        animationSpec = when {
            reducedMotion -> tween(0)
            isPressed -> ShroviaSprings.PressDown
            else -> ShroviaSprings.SpongeRebound
        },
        label = "glassPillScale"
    )
    Surface(
        onClick = {
            if (!useCustomHaptic) haptics.lightTick()
            onClick()
        },
        enabled = enabled,
        interactionSource = interactionSource,
        shape = pillShape,
        color = Color.Transparent,
        modifier = Modifier
            .height(40.dp)
            .widthIn(min = minWidth)
            .graphicsLayer {
                val combined = pressScale * pulseScale.value
                scaleX = combined
                scaleY = combined
            }
            .shadow(12.dp, pillShape, ambientColor = Color.Black.copy(alpha = 0.42f))
            .frostedGlassPill(shape = pillShape, active = active)
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
private fun PillIconButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    active: Boolean = false,
    useCustomHaptic: Boolean = false,
    pulseNonce: Int = 0,
    content: @Composable () -> Unit
) {
    LiquidGlassPillButton(
        onClick = onClick,
        enabled = enabled,
        active = active,
        useCustomHaptic = useCustomHaptic,
        pulseNonce = pulseNonce,
        minWidth = 40.dp,
        content = content
    )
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

private enum class CoverTapZone { REWIND, CENTER, FORWARD }

@Composable
private fun PlayerArtwork(
    coverArtPath: String?,
    isPlaying: Boolean,
    accentColor: Color = ShroviaTheme.colors.accentSecondary,
    showZoneHints: Boolean = false,
    isTouchLocked: Boolean = false,
    onDismissHint: () -> Unit = {},
    onLockedReject: () -> Unit = {},
    onPlayPause: (() -> Unit)? = null,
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
    val reducedMotion = rememberReducedMotion()
    val coroutineScope = rememberCoroutineScope()
    val haptics = rememberShroviaHaptics(scope = coroutineScope)
    val density = LocalDensity.current

    val scaleAnim = remember { Animatable(if (isPlaying || reducedMotion) 1f else 0.985f) }
    val tiltYAnim = remember { Animatable(0f) }
    val shakeXAnim = remember { Animatable(0f) }
    var flashZone by remember { mutableStateOf<CoverTapZone?>(null) }
    var skipAccumulatedSec by remember { mutableIntStateOf(0) }
    var lastSkipZone by remember { mutableStateOf<CoverTapZone?>(null) }

    LaunchedEffect(isPlaying, reducedMotion) {
        val target = if (isPlaying || reducedMotion) 1f else 0.985f
        if (reducedMotion) {
            scaleAnim.snapTo(target)
        } else {
            scaleAnim.animateTo(target, ShroviaSprings.SpongeRebound)
        }
    }

    LaunchedEffect(flashZone, skipAccumulatedSec) {
        if (flashZone != null) {
            kotlinx.coroutines.delay(450)
            flashZone = null
        }
    }

    LaunchedEffect(skipAccumulatedSec, lastSkipZone) {
        if (skipAccumulatedSec != 0) {
            kotlinx.coroutines.delay(700)
            skipAccumulatedSec = 0
            lastSkipZone = null
        }
    }

    val cardShape = RoundedCornerShape(ShroviaTheme.shapes.card)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 380.dp)
            .aspectRatio(1f)
            .graphicsLayer {
                scaleX = scaleAnim.value
                scaleY = scaleAnim.value
                rotationY = tiltYAnim.value
                translationX = shakeXAnim.value
                cameraDistance = 16f * density.density
            }
            .shadow(
                elevation = glow.dp,
                shape = cardShape,
                ambientColor = ringColor,
                spotColor = ringColor
            )
            .clip(cardShape)
            .background(
                brush = Brush.verticalGradient(
                    listOf(ShroviaTheme.colors.bgElevated, ShroviaTheme.colors.bgCard)
                ),
                shape = cardShape
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.28f),
                        Color.White.copy(alpha = 0.04f),
                        Color.White.copy(alpha = 0.14f)
                    )
                ),
                shape = cardShape
            )
            .pointerInput(isTouchLocked, isPlaying, reducedMotion, onPlayPause, onRewind, onForward) {
                val shakePx = with(density) { 6.dp.toPx() }
                val smallShakePx = with(density) { 3.dp.toPx() }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val ratio = down.position.x / size.width.toFloat().coerceAtLeast(1f)
                    val zone = when {
                        ratio < 0.30f -> CoverTapZone.REWIND
                        ratio > 0.70f -> CoverTapZone.FORWARD
                        else -> CoverTapZone.CENTER
                    }

                    if (isTouchLocked && zone != CoverTapZone.CENTER) {
                        haptics.lockedReject()
                        onLockedReject()
                        if (!reducedMotion) {
                            coroutineScope.launch {
                                shakeXAnim.animateTo(-shakePx, tween(45))
                                shakeXAnim.animateTo(shakePx, tween(55))
                                shakeXAnim.animateTo(-smallShakePx, tween(45))
                                shakeXAnim.animateTo(0f, tween(45))
                            }
                        }
                        waitForUpOrCancellation()?.consume()
                        return@awaitEachGesture
                    }

                    // Immediate subtle micro-push on finger-DOWN (haptics carry the click)
                    if (!reducedMotion) {
                        coroutineScope.launch {
                            val targetScale = if (zone == CoverTapZone.CENTER) 0.985f else 0.99f
                            val targetTilt = when (zone) {
                                CoverTapZone.REWIND -> -2.2f
                                CoverTapZone.FORWARD -> 2.2f
                                CoverTapZone.CENTER -> 0f
                            }
                            launch { scaleAnim.animateTo(targetScale, ShroviaSprings.PressDown) }
                            launch { tiltYAnim.animateTo(targetTilt, ShroviaSprings.PressDown) }
                        }
                    }

                    val up = waitForUpOrCancellation()
                    val stayedInside = up != null &&
                        up.position.x >= -24f && up.position.x <= size.width + 24f &&
                        up.position.y >= -24f && up.position.y <= size.height + 24f

                    if (stayedInside) {
                        up?.consume()
                        onDismissHint()
                        when (zone) {
                            CoverTapZone.REWIND -> {
                                haptics.softPush()
                                skipAccumulatedSec = if (lastSkipZone == CoverTapZone.REWIND) skipAccumulatedSec - 30 else -30
                                lastSkipZone = CoverTapZone.REWIND
                                flashZone = CoverTapZone.REWIND
                                onRewind?.invoke()
                            }
                            CoverTapZone.FORWARD -> {
                                haptics.softPush()
                                skipAccumulatedSec = if (lastSkipZone == CoverTapZone.FORWARD) skipAccumulatedSec + 30 else 30
                                lastSkipZone = CoverTapZone.FORWARD
                                flashZone = CoverTapZone.FORWARD
                                onForward?.invoke()
                            }
                            CoverTapZone.CENTER -> {
                                haptics.firmConfirm()
                                flashZone = CoverTapZone.CENTER
                                onPlayPause?.invoke()
                            }
                        }
                    }

                    if (!reducedMotion) {
                        val expectedPlaying = if (stayedInside && zone == CoverTapZone.CENTER) !isPlaying else isPlaying
                        val reboundScale = if (expectedPlaying) 1.0f else 0.985f
                        coroutineScope.launch {
                            launch { tiltYAnim.animateTo(0f, ShroviaSprings.SpongeRebound) }
                            launch { scaleAnim.animateTo(reboundScale, ShroviaSprings.SpongeRebound) }
                        }
                    }
                }
            }
    ) {
        if (coverFileExists(coverArtPath)) {
            val ctx = LocalContext.current
            val coverModel = remember(coverArtPath) {
                com.shrovia.player.kestrel.KestrelPlugin.resolveUiCoverModel(coverArtPath)
            }
            val blurredBackdropRequest = remember(coverModel, ctx) {
                ImageRequest.Builder(ctx)
                    .data(coverModel)
                    .size(24, 24)
                    .crossfade(false)
                    .build()
            }
            var isNonSquareCover by remember(coverArtPath) { mutableStateOf(false) }

            // 1. Softly blurred ambient backdrop filling the 1:1 stage (works on all API levels)
            AsyncImage(
                model = blurredBackdropRequest,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(20.dp)
                    .alpha(0.82f),
                contentScale = ContentScale.Crop
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.24f),
                                Color.Black.copy(alpha = 0.38f)
                            )
                        )
                    )
            )

            // 2. Crisp uncropped cover poster (edge-to-edge if 1:1, framed glass card if A4/portrait)
            val posterPad by animateDpAsState(
                targetValue = if (isNonSquareCover) 10.dp else 0.dp,
                animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                label = "posterPad"
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(posterPad),
                contentAlignment = Alignment.Center
            ) {
                val posterShape = RoundedCornerShape(if (isNonSquareCover) 14.dp else ShroviaTheme.shapes.card)
                AsyncImage(
                    model = coverModel,
                    contentDescription = null,
                    modifier = Modifier
                        .then(
                            if (isNonSquareCover) {
                                Modifier
                                    .shadow(
                                        elevation = 14.dp,
                                        shape = posterShape,
                                        ambientColor = Color.Black.copy(alpha = 0.55f),
                                        spotColor = Color.Black.copy(alpha = 0.55f)
                                    )
                                    .clip(posterShape)
                                    .border(
                                        width = 1.dp,
                                        brush = Brush.verticalGradient(
                                            colors = listOf(
                                                Color.White.copy(alpha = 0.36f),
                                                Color.White.copy(alpha = 0.12f)
                                            )
                                        ),
                                        shape = posterShape
                                    )
                            } else {
                                Modifier.fillMaxSize()
                            }
                        ),
                    contentScale = if (isNonSquareCover) ContentScale.Fit else ContentScale.Crop,
                    onSuccess = { state ->
                        val d = state.result.drawable
                        val w = d.intrinsicWidth
                        val h = d.intrinsicHeight
                        if (w > 0 && h > 0) {
                            val ratio = w.toFloat() / h.toFloat()
                            isNonSquareCover = ratio < 0.90f || ratio > 1.10f
                        }
                    }
                )
            }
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

        // 2. Paused cue (only when paused, melts away smoothly once playing)
        AnimatedVisibility(
            visible = !isPlaying && flashZone == null && !showZoneHints,
            enter = fadeIn(tween(260, easing = FastOutSlowInEasing)) +
                scaleIn(initialScale = 0.90f, animationSpec = tween(260, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(260, easing = FastOutSlowInEasing)) +
                scaleOut(targetScale = 0.94f, animationSpec = tween(260, easing = FastOutSlowInEasing)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.25f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.Black.copy(alpha = 0.40f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f))
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Play",
                        tint = Color.White.copy(alpha = 0.90f),
                        modifier = Modifier
                            .padding(18.dp)
                            .size(34.dp)
                    )
                }
            }
        }

        // 3. Tap-flash layer (radial dark scrim + frosted badge fading over 450ms)
        Row(modifier = Modifier.fillMaxSize()) {
            val rewindLabel = if (lastSkipZone == CoverTapZone.REWIND && skipAccumulatedSec < 0) {
                "${skipAccumulatedSec}s"
            } else {
                "-30s"
            }
            val forwardLabel = if (lastSkipZone == CoverTapZone.FORWARD && skipAccumulatedSec > 0) {
                "+${skipAccumulatedSec}s"
            } else {
                "+30s"
            }
            CoverZoneOverlay(
                visible = flashZone == CoverTapZone.REWIND,
                flashing = true,
                tint = Color(0xFFE5A93C),
                icon = Icons.Default.Replay30,
                label = rewindLabel,
                modifier = Modifier.weight(0.30f).fillMaxHeight()
            )
            CoverZoneOverlay(
                visible = flashZone == CoverTapZone.CENTER,
                flashing = true,
                tint = ShroviaTheme.colors.accentPrimary,
                icon = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                label = if (isPlaying) "Pause" else "Play",
                modifier = Modifier.weight(0.40f).fillMaxHeight()
            )
            CoverZoneOverlay(
                visible = flashZone == CoverTapZone.FORWARD,
                flashing = true,
                tint = Color(0xFF4EAE87),
                icon = Icons.Default.Forward30,
                label = forwardLabel,
                modifier = Modifier.weight(0.30f).fillMaxHeight()
            )
        }

        // 4. Color-graded onboarding overlay (auto-fades after 3.5s or on first tap)
        AnimatedVisibility(
            visible = showZoneHints,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(450)),
            modifier = Modifier.fillMaxSize()
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                CoverZoneOverlay(
                    visible = true,
                    flashing = false,
                    tint = Color(0xFFE5A93C),
                    icon = Icons.Default.Replay30,
                    label = "-30s",
                    modifier = Modifier.weight(0.30f).fillMaxHeight()
                )
                CoverZoneOverlay(
                    visible = true,
                    flashing = false,
                    tint = ShroviaTheme.colors.accentPrimary,
                    icon = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    label = if (isPlaying) "Pause" else "Play",
                    modifier = Modifier.weight(0.40f).fillMaxHeight()
                )
                CoverZoneOverlay(
                    visible = true,
                    flashing = false,
                    tint = Color(0xFF4EAE87),
                    icon = Icons.Default.Forward30,
                    label = "+30s",
                    modifier = Modifier.weight(0.30f).fillMaxHeight()
                )
            }
        }
    }
}

@Composable
private fun CoverZoneOverlay(
    visible: Boolean,
    flashing: Boolean,
    tint: Color,
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier
) {
    val bgAlpha by animateFloatAsState(
        targetValue = if (visible) (if (flashing) 0.36f else 0.22f) else 0f,
        animationSpec = tween(
            durationMillis = if (visible) 180 else 420,
            easing = FastOutSlowInEasing
        ),
        label = "zoneBg"
    )
    Box(
        modifier = modifier.background(tint.copy(alpha = bgAlpha)),
        contentAlignment = Alignment.Center
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                scaleIn(initialScale = 0.88f, animationSpec = ShroviaSprings.PressDown),
            exit = fadeOut(tween(320, easing = FastOutSlowInEasing)) +
                scaleOut(targetScale = 0.92f, animationSpec = tween(320, easing = FastOutSlowInEasing))
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.48f),
                border = BorderStroke(1.5.dp, tint.copy(alpha = 0.85f))
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }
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

/** Liquid Glass sleep timer countdown pill; recomposes only while a timer runs. */
@Composable
private fun SleepChip(
    controller: PlayerController,
    enabled: Boolean = true,
    onChipClick: () -> Unit
) {
    val mode by controller.sleepTimerMode.collectAsStateWithLifecycle()
    val remaining by controller.sleepTimerRemaining.collectAsStateWithLifecycle()
    if (mode == SleepTimerMode.Off) return
    val timerText = when {
        remaining > 0 -> formatSleepTime(remaining)
        mode == SleepTimerMode.EndOfChapter -> "End Ch."
        else -> return
    }
    val pillShape = RoundedCornerShape(18.dp)
    val glassRim = BorderStroke(
        width = 1.25.dp,
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.42f),
                Color.White.copy(alpha = 0.14f),
                Color.White.copy(alpha = 0.05f)
            )
        )
    )
    Surface(
        onClick = onChipClick,
        enabled = enabled,
        shape = pillShape,
        color = ShroviaTheme.colors.bgSurface.copy(alpha = 0.86f),
        border = glassRim,
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.45f)
            .shadow(12.dp, pillShape, ambientColor = Color.Black.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Bedtime,
                contentDescription = "Sleep Timer",
                tint = ShroviaTheme.colors.accentPrimaryLight,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = timerText,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = ShroviaTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SleepTimerSheetHost(controller: PlayerController, onDismiss: () -> Unit) {
    val mode by controller.sleepTimerMode.collectAsStateWithLifecycle()
    val remaining by controller.sleepTimerRemaining.collectAsStateWithLifecycle()
    val shakeToSnoozeEnabled by controller.shakeToSnoozeEnabled.collectAsStateWithLifecycle()
    SleepTimerSheet(
        onSelectCountdown = { controller.setSleepTimer(it) },
        onSelectEndOfChapter = { controller.setSleepTimerEndOfChapter() },
        onTurnOff = { controller.cancelSleepTimer() },
        shakeToSnoozeEnabled = shakeToSnoozeEnabled,
        onToggleShakeToSnooze = { controller.setShakeToSnooze(it) },
        isTimerActive = mode != SleepTimerMode.Off && remaining > 0,
        onSnoozeClick = { controller.snoozeSleepTimer() },
        onDismiss = onDismiss
    )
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
private fun SeekSection(controller: PlayerController, enabled: Boolean = true) {
    val state by controller.playbackState.collectAsStateWithLifecycle()
    val chapters by controller.chapters.collectAsStateWithLifecycle()
    val showChapterMarks by controller.showChapterMarks.collectAsStateWithLifecycle()
    val progress = if (state.durationMs > 0) state.positionMs.toFloat() / state.durationMs else 0f
    val pct = (progress * 100f).toInt().coerceIn(0, 100)
    val remMs = (state.durationMs - state.positionMs).coerceAtLeast(0L)

    Column(modifier = Modifier.alpha(if (enabled) 1f else 0.55f)) {
        SlimSeekBar(
            progress = progress,
            onSeek = { if (enabled) controller.seek((it * state.durationMs).toLong()) },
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
            Text("-" + formatTime(remMs), style = MaterialTheme.typography.labelSmall, color = ShroviaTheme.colors.textMuted)
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "$pct% Completed · ${formatTime(remMs)} remaining of ${formatTime(state.durationMs)}",
            style = MaterialTheme.typography.labelSmall,
            color = ShroviaTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun SpeedPanelAction(
    controller: PlayerController,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val speedFlow = remember(controller) {
        controller.playbackState.map { it.speed }.distinctUntilChanged()
    }
    val speed by speedFlow.collectAsStateWithLifecycle(initialValue = 1f)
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

private fun formatSpeed(speed: Float): String {
    return if (speed == speed.toInt().toFloat()) speed.toInt().toString() else "%.2f".format(speed)
}

/** Cached existence check — avoids disk stat on every recomposition (position ticker recomposes 2x/s). */
@Composable
private fun coverFileExists(path: String?): Boolean =
    path != null && androidx.compose.runtime.remember(path) {
        if (com.shrovia.player.kestrel.KestrelPlugin.isStreamingUri(path)) true else File(path).exists()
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

private fun formatTime(ms: Long): String = com.shrovia.player.util.formatClockTime(ms)

private fun formatTotal(ms: Long): String {
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}
