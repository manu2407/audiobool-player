package com.shrovia.player.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shrovia.player.ShroviaApp
import com.shrovia.player.playback.MediaButtonAction
import com.shrovia.player.playback.MediaButtonSettings
import com.shrovia.player.playback.MediaButtonSlot
import com.shrovia.player.ui.components.ShroviaBackground
import com.shrovia.player.ui.components.GlassCard
import com.shrovia.player.ui.components.SegmentItem
import com.shrovia.player.ui.components.TactileBadge
import com.shrovia.player.ui.components.TactileSegmentedPillRow
import com.shrovia.player.ui.theme.ShroviaTheme
import kotlinx.coroutines.launch

/**
 * Headphone Controls remapping screen:
 * Displays interactive [TactileSegmentedPillRow] for each click pattern (Single, Double, Triple).
 * Each selection updates the live cache immediately and persists through the repository.
 */
@Composable
fun MediaButtonRemapScreen(onBackClick: () -> Unit) {
    val repository = (LocalContext.current.applicationContext as ShroviaApp).repository
    val scope = rememberCoroutineScope()

    var single by remember { mutableStateOf(MediaButtonSettings.single) }
    var double by remember { mutableStateOf(MediaButtonSettings.double) }
    var triple by remember { mutableStateOf(MediaButtonSettings.triple) }

    ShroviaBackground {
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(ShroviaTheme.spacing.medium)
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ShroviaTheme.spacing.large, vertical = ShroviaTheme.spacing.large),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val isLight = ShroviaTheme.colors.isLightTheme
                    val backBg = if (isLight) Color(0xFFFBF8F3) else ShroviaTheme.colors.bgSurface
                    val specularBorder = BorderStroke(
                        width = 1.25.dp,
                        brush = Brush.verticalGradient(
                            listOf(
                                if (isLight) Color.White.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.22f),
                                if (isLight) Color.Black.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.40f)
                            )
                        )
                    )
                    Surface(
                        shape = CircleShape,
                        color = backBg,
                        border = specularBorder,
                        modifier = Modifier.shadow(
                            elevation = 3.dp,
                            shape = CircleShape,
                            ambientColor = if (isLight) Color.Black.copy(alpha = 0.04f) else Color.Black.copy(alpha = 0.35f),
                            spotColor = if (isLight) Color.Black.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.55f)
                        )
                    ) {
                        IconButton(onClick = onBackClick, modifier = Modifier.size(40.dp)) {
                            Icon(
                                imageVector = Icons.Default.ArrowBack,
                                contentDescription = "Back",
                                tint = ShroviaTheme.colors.textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Headphone Controls",
                        style = ShroviaTheme.typography.serifHeader.copy(fontSize = 28.sp, lineHeight = 34.sp),
                        color = ShroviaTheme.colors.textPrimary
                    )
                }
            }

            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ShroviaTheme.spacing.large),
                    verticalArrangement = Arrangement.spacedBy(ShroviaTheme.spacing.small)
                ) {
                    Text(
                        text = "Click Mappings",
                        style = MaterialTheme.typography.titleSmall,
                        color = ShroviaTheme.colors.textMuted,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Slide to choose what each headphone click pattern triggers.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ShroviaTheme.colors.textMuted
                    )
                }
            }

            item {
                GlassCard(modifier = Modifier.padding(horizontal = ShroviaTheme.spacing.large)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(ShroviaTheme.spacing.large),
                        verticalArrangement = Arrangement.spacedBy(ShroviaTheme.spacing.xlarge)
                    ) {
                        TactileRemapSlot(
                            slot = MediaButtonSlot.SINGLE,
                            current = single,
                            onActionSelected = { next ->
                                single = next
                                scope.launch { MediaButtonSettings.set(repository, MediaButtonSlot.SINGLE, next) }
                            }
                        )
                        TactileRemapSlot(
                            slot = MediaButtonSlot.DOUBLE,
                            current = double,
                            onActionSelected = { next ->
                                double = next
                                scope.launch { MediaButtonSettings.set(repository, MediaButtonSlot.DOUBLE, next) }
                            }
                        )
                        TactileRemapSlot(
                            slot = MediaButtonSlot.TRIPLE,
                            current = triple,
                            onActionSelected = { next ->
                                triple = next
                                scope.launch { MediaButtonSettings.set(repository, MediaButtonSlot.TRIPLE, next) }
                            }
                        )
                    }
                }
            }

            item {
                Text(
                    text = "Chapter jumps fall back to time skips until a book's chapters are loaded. " +
                        "A single click may wait briefly (~0.3s) so multi-click patterns can be detected.",
                    modifier = Modifier.padding(horizontal = ShroviaTheme.spacing.large),
                    style = MaterialTheme.typography.bodySmall,
                    color = ShroviaTheme.colors.textMuted
                )
            }

            item {
                Spacer(modifier = Modifier.height(ShroviaTheme.spacing.large))
            }
        }
    }
}

@Composable
private fun TactileRemapSlot(
    slot: MediaButtonSlot,
    current: MediaButtonAction,
    onActionSelected: (MediaButtonAction) -> Unit
) {
    val actionItems = remember {
        MediaButtonAction.entries.map {
            SegmentItem(it, it.displayName)
        }
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = slot.label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = ShroviaTheme.colors.textPrimary
            )
            TactileBadge(
                text = current.displayName,
                isAccent = true
            )
        }
        TactileSegmentedPillRow(
            items = actionItems,
            selectedItem = current,
            onItemSelected = onActionSelected,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
