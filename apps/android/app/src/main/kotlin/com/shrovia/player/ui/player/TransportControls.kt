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

/** Seek bar + elapsed/remaining labels; the only per-tick UI on this screen. */
@Composable
internal fun SeekSection(controller: PlayerController, enabled: Boolean = true) {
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
