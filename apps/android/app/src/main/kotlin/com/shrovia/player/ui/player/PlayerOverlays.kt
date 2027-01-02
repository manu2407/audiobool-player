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
import com.shrovia.player.ui.player.components.SleepTimerSheetHost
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
internal fun LiquidGlassPillButton(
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
internal fun PillIconButton(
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
internal fun PanelAction(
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
