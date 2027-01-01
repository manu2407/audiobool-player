package com.shrovia.player.ui.player.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shrovia.player.model.Chapter
import com.shrovia.player.ui.theme.ShroviaSprings
import com.shrovia.player.ui.theme.ShroviaTheme
import com.shrovia.player.ui.theme.rememberReducedMotion
import com.shrovia.player.ui.theme.rememberShroviaHaptics

/**
 * Slim 4dp seekbar with a smooth gliding fill. Scrubbing updates locally and
 * commits a single seek on release instead of spamming the player; taps still
 * seek instantly.
 *
 * While dragging, a small glass bubble follows the thumb showing the target
 * position (formatted via [previewFormatter] from [durationMs]) against the
 * total duration. A cancelled drag glides back to the real position instead
 * of snapping.
 */
@Composable
fun SlimSeekBar(
    progress: Float,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    chapters: List<Chapter> = emptyList(),
    playedColor: Color = ShroviaTheme.colors.accentSecondary,
    playedHighlight: Color = ShroviaTheme.colors.accentPrimaryLight,
    unplayedColor: Color = ShroviaTheme.colors.textMuted,
    previewEnabled: Boolean = true,
    showChapterMarks: Boolean = false,
    durationMs: Long = 0L,
    previewFormatter: ((Long) -> String)? = null
) {
    var dragFraction by remember { mutableFloatStateOf(Float.NaN) }
    var returningFrom by remember { mutableFloatStateOf(Float.NaN) }
    var lastChapterIndex by remember { mutableStateOf(-1) }
    val interactionSource = remember { MutableInteractionSource() }
    val interactionDragged by interactionSource.collectIsDraggedAsState()
    val isDragging = interactionDragged || !dragFraction.isNaN()
    val reducedMotion = rememberReducedMotion()
    val haptics = rememberShroviaHaptics()
    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.35f else 1.0f,
        animationSpec = if (reducedMotion) tween(0) else ShroviaSprings.SpongeRebound,
        label = "seekThumbScale"
    )
    val trackThicknessDp by animateFloatAsState(
        targetValue = if (isDragging) 7f else 4f,
        animationSpec = if (reducedMotion) tween(0) else ShroviaSprings.SpongeRebound,
        label = "seekTrackThickness"
    )
    val textMeasurer = rememberTextMeasurer()
    val bubbleColor = ShroviaTheme.colors.bgGlass
    val bubbleBorderColor = ShroviaTheme.colors.borderColor
    val isLight = ShroviaTheme.colors.isLightTheme
    val chapterTickColor = if (isLight) ShroviaTheme.colors.textSecondary.copy(alpha = 0.40f) else Color.White.copy(alpha = 0.28f)
    val knobColor = if (isLight) ShroviaTheme.colors.accentPrimary else Color.White
    val previewTextColor = ShroviaTheme.colors.textPrimary

    // Linear easing over one tick period so the fill glides between updates.
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 500, easing = LinearEasing),
        label = "seekProgress"
    )

    // A cancelled drag animates back to the committed position rather than snapping.
    val returnAnimatable = remember { Animatable(0f) }
    LaunchedEffect(returningFrom) {
        val from = returningFrom
        if (!from.isNaN()) {
            returnAnimatable.snapTo(from)
            returnAnimatable.animateTo(progress.coerceIn(0f, 1f), tween(durationMillis = 200))
            returningFrom = Float.NaN
        }
    }

    val shown = when {
        !dragFraction.isNaN() -> dragFraction
        !returningFrom.isNaN() -> returnAnimatable.value
        else -> animatedProgress
    }

    val stateText = if (previewFormatter != null && durationMs > 0) {
        "${previewFormatter((shown.coerceIn(0f, 1f) * durationMs).toLong())} of ${previewFormatter(durationMs)}"
    } else {
        "${(shown.coerceIn(0f, 1f) * 100).toInt()} percent"
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(26.dp)
            .semantics {
                contentDescription = "Seek bar"
                stateDescription = stateText
                progressBarRangeInfo = ProgressBarRangeInfo(shown.coerceIn(0f, 1f), 0f..1f)
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    onSeek((offset.x / size.width).coerceIn(0f, 1f))
                }
            }
            .pointerInput(chapters, durationMs, showChapterMarks) {
                detectDragGestures(
                    onDragStart = { offset ->
                        returningFrom = Float.NaN
                        val startFraction = (offset.x / size.width).coerceIn(0f, 1f)
                        dragFraction = startFraction
                        if (showChapterMarks && chapters.isNotEmpty() && durationMs > 0) {
                            val curMs = (startFraction * durationMs).toLong()
                            lastChapterIndex = chapters.indexOfLast { it.start_ms <= curMs }
                        }
                        haptics.lightTick()
                    },
                    onDrag = { change, _ ->
                        val newFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                        dragFraction = newFraction
                        if (showChapterMarks && chapters.isNotEmpty() && durationMs > 0) {
                            val curTargetMs = (newFraction * durationMs).toLong()
                            val curChapIdx = chapters.indexOfLast { it.start_ms <= curTargetMs }
                            if (curChapIdx != -1 && curChapIdx != lastChapterIndex && lastChapterIndex != -1) {
                                haptics.lightTick()
                            }
                            lastChapterIndex = curChapIdx
                        }
                    },
                    onDragEnd = {
                        if (!dragFraction.isNaN()) onSeek(dragFraction)
                        dragFraction = Float.NaN
                        lastChapterIndex = -1
                    },
                    onDragCancel = {
                        returningFrom = dragFraction
                        dragFraction = Float.NaN
                        lastChapterIndex = -1
                    }
                )
            }
    ) {
        val width = size.width
        val centerY = size.height / 2f
        val stroke = trackThicknessDp.dp.toPx()
        val radius = CornerRadius(stroke / 2f, stroke / 2f)

        // Track
        drawLine(
            color = unplayedColor.copy(alpha = 0.22f),
            start = Offset(0f, centerY),
            end = Offset(width, centerY),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )

        // Chapter boundary notches (subtle inner ticks, only drawn when showChapterMarks is enabled)
        if (showChapterMarks && chapters.isNotEmpty() && durationMs > 0) {
            val notchStroke = 1.dp.toPx()
            for (chapter in chapters) {
                if (chapter.start_ms <= 0L || chapter.start_ms >= durationMs) continue
                val tickX = (chapter.start_ms.toFloat() / durationMs) * width
                drawLine(
                    color = chapterTickColor,
                    start = Offset(tickX, centerY - stroke * 0.7f),
                    end = Offset(tickX, centerY + stroke * 0.7f),
                    strokeWidth = notchStroke,
                    cap = StrokeCap.Round
                )
            }
        }

        // Played fill
        val fillEnd = shown.coerceIn(0f, 1f) * width
        if (fillEnd > stroke / 2f) {
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(playedColor, playedHighlight),
                    startX = 0f,
                    endX = fillEnd
                ),
                topLeft = Offset(0f, centerY - stroke / 2f),
                size = Size(fillEnd, stroke),
                cornerRadius = radius
            )
        }

        // Knob
        drawCircle(
            color = knobColor.copy(alpha = 0.20f),
            radius = stroke * 2.1f * thumbScale,
            center = Offset(fillEnd, centerY)
        )
        drawCircle(
            color = knobColor,
            radius = stroke * 1.25f * thumbScale,
            center = Offset(fillEnd, centerY)
        )

        // Drag preview bubble; intentionally overflows the slim track row upward.
        if (previewEnabled && durationMs > 0 && !dragFraction.isNaN()) {
            val formatter = previewFormatter
            if (formatter != null) {
                val targetMs = (dragFraction.coerceIn(0f, 1f) * durationMs).toLong()
                val targetLabel = formatter(targetMs)
                val totalLabel = formatter(durationMs)
                val curChap = chapters.find { it.start_ms <= targetMs && it.end_ms > targetMs }
                    ?: chapters.lastOrNull { it.start_ms <= targetMs }

                val label = buildAnnotatedString {
                    if (curChap != null) {
                        withStyle(SpanStyle(color = previewTextColor, fontWeight = FontWeight.Bold)) {
                            append("Ch ${curChap.chapter_index + 1}: ${curChap.title}\n")
                        }
                    }
                    withStyle(SpanStyle(color = playedColor, fontWeight = FontWeight.SemiBold)) { append(targetLabel) }
                    withStyle(SpanStyle(color = unplayedColor)) { append(" / $totalLabel") }
                }
                val measured = textMeasurer.measure(
                    text = label,
                    style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Medium),
                    maxLines = 2
                )
                val padHorizontal = 7.dp.toPx()
                val padVertical = 5.dp.toPx()
                val gap = 8.dp.toPx()
                val bubbleWidth = measured.size.width + padHorizontal * 2f
                val bubbleHeight = measured.size.height + padVertical * 2f
                val corner = CornerRadius(bubbleHeight / 4f, bubbleHeight / 4f)
                val left = (fillEnd - bubbleWidth / 2f)
                    .coerceIn(0f, (width - bubbleWidth).coerceAtLeast(0f))
                val top = centerY - stroke / 2f - gap - bubbleHeight
                drawRoundRect(
                    color = bubbleColor,
                    topLeft = Offset(left, top),
                    size = Size(bubbleWidth, bubbleHeight),
                    cornerRadius = corner
                )
                drawRoundRect(
                    color = bubbleBorderColor,
                    topLeft = Offset(left, top),
                    size = Size(bubbleWidth, bubbleHeight),
                    cornerRadius = corner,
                    style = Stroke(width = 1.dp.toPx())
                )
                drawText(
                    textLayoutResult = measured,
                    topLeft = Offset(left + padHorizontal, top + padVertical)
                )
            }
        }
    }
}
