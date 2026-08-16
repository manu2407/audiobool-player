package com.audiobool.player.ui.player.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.audiobool.player.ui.theme.AudioboolTheme

@Composable
fun WaveformProgressBar(
    peaks: List<Float>,
    progress: Float,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    playedColor: Color = AudioboolTheme.colors.accentPrimary,
    unplayedColor: Color = AudioboolTheme.colors.bgElevated
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    onSeek(offset.x / size.width)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    onSeek((change.position.x / size.width).coerceIn(0f, 1f))
                }
            }
    ) {
        if (peaks.isEmpty()) {
            // Draw a simple line if no peaks
            drawRect(
                color = unplayedColor,
                topLeft = Offset(0f, size.height / 2 - 2.dp.toPx()),
                size = Size(size.width, 4.dp.toPx())
            )
            drawRect(
                color = playedColor,
                topLeft = Offset(0f, size.height / 2 - 2.dp.toPx()),
                size = Size(size.width * progress, 4.dp.toPx())
            )
            return@Canvas
        }

        val width = size.width
        val height = size.height
        val barWidth = width / peaks.size
        val centerY = height / 2

        for (i in peaks.indices) {
            val peak = peaks[i]
            val barHeight = peak * height
            val x = i * barWidth
            val color = if (x / width <= progress) playedColor else unplayedColor

            drawRect(
                color = color,
                topLeft = Offset(x, centerY - barHeight / 2),
                size = Size(barWidth * 0.8f, barHeight)
            )
        }
    }
}
