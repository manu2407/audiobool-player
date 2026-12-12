package com.shrovia.player.ui.player.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shrovia.player.playback.NetworkSpeedometer
import com.shrovia.player.playback.StreamHealthLevel
import com.shrovia.player.playback.StreamUiSummary
import com.shrovia.player.playback.StreamingDiagnostics
import com.shrovia.player.ui.theme.ShroviaTheme

/**
 * Compact, tap-expandable streaming strip positioned above the player chapter card.
 * Driven directly by 30-minute segment download state (or Live Stream RAM cushion).
 */
@Composable
fun StreamStatusStrip(modifier: Modifier = Modifier) {
    val speedSnap by NetworkSpeedometer.snapshot.collectAsStateWithLifecycle()
    val diagSnap by StreamingDiagnostics.snapshot.collectAsStateWithLifecycle()
    if (speedSnap.isLocalSource) return

    var expanded by rememberSaveable { mutableStateOf(false) }
    val model = StreamUiSummary.buildPlayerBar(speedSnap, diagSnap)

    val dotColor by animateColorAsState(
        targetValue = when (model.healthLevel) {
            StreamHealthLevel.GOOD -> ShroviaTheme.colors.statusSuccess
            StreamHealthLevel.ACTIVE -> ShroviaTheme.colors.accentPrimary
            StreamHealthLevel.WARNING -> ShroviaTheme.colors.statusWarning
            StreamHealthLevel.IDLE -> ShroviaTheme.colors.textMuted
        },
        animationSpec = tween(220),
        label = "streamHealthDot"
    )
    val cachedAnim by animateFloatAsState(
        targetValue = model.cachedInSegmentFraction,
        animationSpec = tween(250),
        label = "segmentCachedFrac"
    )
    val playheadAnim by animateFloatAsState(
        targetValue = model.playheadInSegmentFraction,
        animationSpec = tween(250),
        label = "segmentPlayheadFrac"
    )

    val isLight = ShroviaTheme.colors.isLightTheme
    val bgColor = if (isLight) Color(0xFFFBF8F3).copy(alpha = 0.88f) else ShroviaTheme.colors.bgCard.copy(alpha = 0.85f)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded },
        shape = RoundedCornerShape(16.dp),
        color = bgColor,
        border = BorderStroke(1.dp, ShroviaTheme.colors.borderColor.copy(alpha = 0.8f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    Text(
                        text = model.headline,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = ShroviaTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = model.networkTag,
                        style = MaterialTheme.typography.labelSmall,
                        color = ShroviaTheme.colors.textSecondary,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Icon(
                        imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (expanded) "Collapse stream info" else "Expand stream info",
                        tint = ShroviaTheme.colors.textMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Visual 30-min segment buffer bar (playhead + cached range + 50% next-segment trigger)
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(50))
                    .background(ShroviaTheme.colors.borderColor.copy(alpha = 0.35f))
            ) {
                val trackW = maxWidth
                if (cachedAnim > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(cachedAnim.coerceIn(0f, 1f))
                            .clip(RoundedCornerShape(50))
                            .background(dotColor.copy(alpha = 0.42f))
                    )
                }
                if (playheadAnim > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(playheadAnim.coerceIn(0f, 1f))
                            .clip(RoundedCornerShape(50))
                            .background(ShroviaTheme.colors.accentPrimary)
                    )
                }
                if (model.showHalfwayMarker) {
                    Box(
                        modifier = Modifier
                            .offset(x = (trackW * 0.5f) - 1.dp)
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(ShroviaTheme.colors.textPrimary.copy(alpha = 0.45f))
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(tween(200)),
                exit = shrinkVertically(tween(180))
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Divider(
                        color = ShroviaTheme.colors.borderColor.copy(alpha = 0.4f),
                        thickness = 1.dp
                    )
                    StripDetailRow(model.currentTitle, model.currentDetail)
                    StripDetailRow(model.bufferTitle, model.bufferDetail)
                    StripDetailRow(model.nextTitle, model.nextDetail)
                }
            }
        }
    }
}

@Composable
private fun StripDetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = ShroviaTheme.colors.textMuted,
            maxLines = 1
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = ShroviaTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
