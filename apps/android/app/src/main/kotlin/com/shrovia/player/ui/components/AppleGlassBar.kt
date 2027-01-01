package com.shrovia.player.ui.components

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material.ripple.rememberRipple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shrovia.player.Screen
import com.shrovia.player.playback.PlayerController
import com.shrovia.player.ui.library.components.BookCover
import com.shrovia.player.ui.theme.ShroviaSprings
import com.shrovia.player.ui.theme.ShroviaTheme
import com.shrovia.player.ui.theme.rememberReducedMotion
import com.shrovia.player.ui.theme.rememberShroviaHaptics
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeChild

/**
 * Apple-style Liquid GlassBar: A unified, floating frosted-glass island
 * integrating the Now Playing mini-player and navigation dock.
 *
 * Features:
 * - Real backdrop frosted glass with Chris Banes' Haze sampling
 * - Specular perimeter rim reflection (subtle top-to-bottom white gradient border)
 * - Micro-ambient elevation shadow for floating physical depth
 * - Fluid progress indicator gliding along the glass crest
 * - Tactile, spring-animated fluid pill tab indicator
 */
@Composable
fun AppleGlassBar(
    currentScreen: Screen,
    visibleScreens: List<Screen>,
    onDestinationSelected: (Screen) -> Unit,
    playerController: PlayerController,
    onOpenPlayer: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
    pagerPosition: Float? = null
) {
    val book by playerController.currentBook.collectAsStateWithLifecycle()
    val state by playerController.playbackState.collectAsStateWithLifecycle()
    val currentChapter by playerController.currentChapter.collectAsStateWithLifecycle()

    val isLight = ShroviaTheme.colors.isLightTheme
    val showMiniPlayer = book != null && currentScreen != Screen.Player

    // Progress fraction with linear glide
    val progress = if (state.durationMs > 0) {
        (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)
    } else 0f

    val progressFraction by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(durationMillis = 500, easing = LinearEasing),
        label = "glassProgress"
    )

    // Play/Pause button color states
    val playTint by animateColorAsState(
        targetValue = if (state.isPlaying) ShroviaTheme.colors.accentSecondary else ShroviaTheme.colors.accentPrimary,
        label = "playTint"
    )
    val playIconTint by animateColorAsState(
        targetValue = if (state.isPlaying) ShroviaTheme.colors.onAccentSecondary else ShroviaTheme.colors.onAccentPrimary,
        label = "playIconTint"
    )

    val cornerRadius = if (showMiniPlayer) 26.dp else 30.dp
    val glassShape = RoundedCornerShape(cornerRadius)

    // Specular border: Apple liquid glass reflection rim with top highlight tapering to subtle rim
    val specularBorder = BorderStroke(
        width = 1.25.dp,
        brush = Brush.verticalGradient(
            colors = listOf(
                if (isLight) Color.White.copy(alpha = 0.95f) else Color.White.copy(alpha = 0.42f),
                if (isLight) Color.White.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.14f),
                if (isLight) Color(0xFFD4C8B8).copy(alpha = 0.30f) else Color.White.copy(alpha = 0.05f)
            )
        )
    )

    // Solid opaque dock background: Prevents underlying content and scrolling covers from bleeding through
    val glassBackground = if (isLight) {
        ShroviaTheme.colors.bgElevated
    } else {
        ShroviaTheme.colors.bgSurface
    }

    val shadowAmbient = Color.Black.copy(alpha = if (isLight) 0.10f else 0.42f)
    val shadowSpot = Color.Black.copy(alpha = if (isLight) 0.16f else 0.55f)

    // Frosted glass modifier using HazeChild
    val hazeModifier = hazeState?.let {
        Modifier.hazeChild(
            state = it,
            shape = glassShape,
            tint = if (isLight) Color.White.copy(alpha = 0.25f) else ShroviaTheme.colors.bgSurface.copy(alpha = 0.35f)
        )
    } ?: Modifier

    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 20.dp,
                shape = glassShape,
                ambientColor = shadowAmbient,
                spotColor = shadowSpot
            )
            .clip(glassShape)
            .then(hazeModifier)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = glassShape,
            color = glassBackground,
            border = specularBorder
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                // Frosted Subsurface Scatter Layer: Simulates diffuse scattering inside sandblasted crystal
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    if (isLight) Color.White.copy(alpha = 0.60f) else Color.White.copy(alpha = 0.14f),
                                    if (isLight) Color.White.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.04f),
                                    if (isLight) Color(0xFFE8E0D2).copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.16f)
                                )
                            )
                        )
                )

                // Radial ambient luster across the glass chest
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    if (isLight) Color.White.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.08f),
                                    Color.Transparent
                                )
                            )
                        )
                )

                Column(modifier = Modifier.fillMaxWidth()) {
                    // Micro top specular sheen reflection line
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color.White.copy(alpha = if (isLight) 0.85f else 0.35f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )

                    // 1. MiniPlayer Chamber (collapses when on Player or no book)
                    AnimatedVisibility(
                        visible = showMiniPlayer,
                        enter = expandVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                        exit = shrinkVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = onOpenPlayer
                                )
                        ) {
                            // Fluid micro progress line
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .background(ShroviaTheme.colors.borderColor.copy(alpha = 0.3f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(progressFraction)
                                        .height(3.dp)
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(
                                                    ShroviaTheme.colors.accentSecondary,
                                                    ShroviaTheme.colors.accentPrimary
                                                )
                                            )
                                        )
                                    )
                            }

                            // Tactile Inset MiniPlayer Shelf
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        if (isLight) Color.White.copy(alpha = 0.50f)
                                        else Color.Black.copy(alpha = 0.26f)
                                    )
                                    .border(
                                        width = 0.75.dp,
                                        brush = Brush.verticalGradient(
                                            listOf(
                                                if (isLight) Color.White.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.14f),
                                                if (isLight) Color.White.copy(alpha = 0.20f) else Color.Transparent
                                            )
                                        ),
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Micro Cover
                                BookCover(
                                    coverPath = book?.cover_art_path,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .shadow(elevation = 4.dp, shape = RoundedCornerShape(8.dp))
                                        .clip(RoundedCornerShape(8.dp))
                                        .border(
                                            width = 0.75.dp,
                                            color = if (isLight) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.18f),
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                )

                                Spacer(modifier = Modifier.width(10.dp))

                                // Title & Author/Chapter
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = currentChapter?.let { "Ch. ${it.chapter_index + 1} · ${it.title}" }
                                            ?: book?.title ?: "",
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = ShroviaTheme.colors.textPrimary
                                    )
                                    Text(
                                        text = if (currentChapter != null) book?.title ?: "" else book?.author ?: "",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = ShroviaTheme.colors.textSecondary
                                    )
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                // Tactile Play/Pause Hero Button
                                Surface(
                                    onClick = { playerController.onPlayPauseTapped() },
                                    modifier = Modifier
                                        .size(36.dp)
                                        .shadow(
                                            elevation = 8.dp,
                                            shape = RoundedCornerShape(50),
                                            ambientColor = ShroviaTheme.colors.accentPrimary.copy(alpha = 0.35f),
                                            spotColor = ShroviaTheme.colors.accentPrimary.copy(alpha = 0.50f)
                                        ),
                                    shape = RoundedCornerShape(50),
                                    color = Color.Transparent
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(
                                                Brush.linearGradient(
                                                    listOf(
                                                        if (state.isPlaying) ShroviaTheme.colors.accentSecondary else ShroviaTheme.colors.accentPrimary,
                                                        if (state.isPlaying) ShroviaTheme.colors.accentSecondary.copy(alpha = 0.85f) else ShroviaTheme.colors.accentPrimaryLight
                                                    )
                                                )
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Crossfade(
                                            targetState = state.isPlaying,
                                            animationSpec = tween(durationMillis = 150),
                                            label = "glassPlayIcon"
                                        ) { playing ->
                                            Icon(
                                                imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                contentDescription = if (playing) "Pause" else "Play",
                                                modifier = Modifier.size(19.dp),
                                                tint = if (playing) ShroviaTheme.colors.onAccentSecondary else ShroviaTheme.colors.onAccentPrimary
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.width(6.dp))

                                // Tactile Next Chapter Skip Button
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(if (isLight) Color.White.copy(alpha = 0.60f) else Color.White.copy(alpha = 0.08f))
                                        .clickable { playerController.jumpToChapter(1) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.SkipNext,
                                        contentDescription = "Next chapter",
                                        tint = ShroviaTheme.colors.textPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            // Physical double-line etched glass groove dividing miniplayer and dock
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(0.5.dp)
                                    .background(
                                        if (isLight) Color.Black.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.40f)
                                    )
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(0.5.dp)
                                    .background(
                                        if (isLight) Color.White.copy(alpha = 0.70f) else Color.White.copy(alpha = 0.12f)
                                    )
                            )
                        }
                    }

                    // 2. Navigation Dock Chamber: Continuous Sliding Illuminated Pill
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        val totalWidth = maxWidth
                        val tabCount = visibleScreens.size.coerceAtLeast(1)
                        val tabWidth = totalWidth / tabCount

                        val targetIndex = visibleScreens.indexOf(currentScreen).coerceAtLeast(0)
                        val reducedMotion = rememberReducedMotion()
                        val animatedTarget by animateFloatAsState(
                            targetValue = targetIndex.toFloat(),
                            animationSpec = if (reducedMotion) tween(0) else ShroviaSprings.LiquidSlide,
                            label = "dockPillPosition"
                        )

                        val pillShape = RoundedCornerShape(ShroviaTheme.shapes.pill)
                        val effectivePosition = pagerPosition ?: animatedTarget
                        val indicatorOffsetX by animateDpAsState(
                            targetValue = tabWidth * effectivePosition,
                            animationSpec = if (reducedMotion) tween(0) else ShroviaSprings.LiquidSlideDp,
                            label = "dockIndicatorOffset"
                        )

                        // Fluid Sliding Pill Indicator (glides continuously across dock track)
                        Box(
                            modifier = Modifier
                                .offset(x = indicatorOffsetX)
                                .width(tabWidth)
                                .fillMaxHeight()
                                .padding(horizontal = 4.dp, vertical = 5.dp)
                                .shadow(
                                    elevation = 4.dp,
                                    shape = pillShape,
                                    ambientColor = ShroviaTheme.colors.accentPrimary.copy(alpha = 0.35f),
                                    spotColor = ShroviaTheme.colors.accentPrimary.copy(alpha = 0.50f)
                                )
                                .clip(pillShape)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            ShroviaTheme.colors.accentPrimary.copy(alpha = if (isLight) 0.22f else 0.32f),
                                            ShroviaTheme.colors.accentPrimary.copy(alpha = if (isLight) 0.12f else 0.18f)
                                        )
                                    )
                                )
                                .border(
                                    width = 1.25.dp,
                                    brush = Brush.verticalGradient(
                                        listOf(
                                            ShroviaTheme.colors.accentPrimary.copy(alpha = if (isLight) 0.70f else 0.80f),
                                            ShroviaTheme.colors.accentPrimary.copy(alpha = if (isLight) 0.30f else 0.35f)
                                        )
                                    ),
                                    shape = pillShape
                                )
                        )

                        // Interactive Tab Slots Row
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            visibleScreens.forEach { screen ->
                                val isSelected = screen == currentScreen
                                AppleGlassTab(
                                    screen = screen,
                                    isSelected = isSelected,
                                    onClick = { onDestinationSelected(screen) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppleGlassTab(
    screen: Screen,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isLight = ShroviaTheme.colors.isLightTheme
    val reducedMotion = rememberReducedMotion()
    val haptics = rememberShroviaHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    // Smooth icon and text color transition
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) {
            ShroviaTheme.colors.accentPrimary
        } else {
            ShroviaTheme.colors.textPrimary.copy(alpha = if (isLight) 0.70f else 0.75f)
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "tabContentColor"
    )

    // Subtle 0.95f micro-squish on press + spring scale bounce on active selection
    val iconScale by animateFloatAsState(
        targetValue = when {
            isPressed && !reducedMotion -> 0.95f
            isSelected -> 1.10f
            else -> 1.0f
        },
        animationSpec = when {
            reducedMotion -> tween(0)
            isPressed -> ShroviaSprings.PressDown
            else -> ShroviaSprings.SpongeRebound
        },
        label = "tabIconScale"
    )

    val pillShape = RoundedCornerShape(ShroviaTheme.shapes.pill)
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(pillShape)
            .clickable(
                interactionSource = interactionSource,
                indication = rememberRipple(bounded = true, radius = 24.dp),
                onClick = {
                    haptics.lightTick()
                    onClick()
                }
            )
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = if (isSelected) screen.selectedIcon else screen.icon,
                contentDescription = screen.label,
                modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer(scaleX = iconScale, scaleY = iconScale),
                tint = contentColor
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = screen.label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
