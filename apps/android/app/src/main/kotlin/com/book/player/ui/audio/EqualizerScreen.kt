package com.book.player.ui.audio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.book.player.playback.AudioEngine
import com.book.player.playback.AudioEngine.EqPreset
import com.book.player.playback.PlayerController
import com.book.player.ui.components.BookPlayerBackground
import com.book.player.ui.components.GlassCard
import com.book.player.ui.components.SegmentItem
import com.book.player.ui.components.TactileBadge
import com.book.player.ui.components.TactileSegmentedPillRow
import com.book.player.ui.components.TactileSwitch
import com.book.player.ui.theme.BookPlayerTheme

@Composable
fun EqualizerScreen(
    onBackClick: () -> Unit,
    isPro: Boolean = true,
    onProClick: () -> Unit = {}
) {
    val state by AudioEngine.state.collectAsState()
    val viewModelStoreOwner = androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner.current
    val controller: PlayerController? = remember(viewModelStoreOwner) {
        try {
            androidx.lifecycle.ViewModelProvider(viewModelStoreOwner!!)[PlayerController::class.java]
        } catch (_: Exception) { null }
    }
    val currentBook by controller?.currentBook?.collectAsState() ?: remember { androidx.compose.runtime.mutableStateOf(null) }
    val perBookEnabled by controller?.perBookEqEnabled?.collectAsState() ?: remember { androidx.compose.runtime.mutableStateOf(false) }

    // Keep controller's Pro gate in sync so per-book saves are Pro-gated (else global only).
    LaunchedEffect(isPro) {
        controller?.setPerBookPro(isPro)
    }

    BookPlayerBackground {
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.medium)
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = BookPlayerTheme.spacing.large, vertical = BookPlayerTheme.spacing.large),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val isLight = BookPlayerTheme.colors.isLightTheme
                    val backBg = if (isLight) Color(0xFFFBF8F3) else BookPlayerTheme.colors.bgSurface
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
                                tint = BookPlayerTheme.colors.textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Equalizer",
                        style = BookPlayerTheme.typography.serifHeader.copy(fontSize = 28.sp, lineHeight = 34.sp),
                        color = BookPlayerTheme.colors.textPrimary
                    )
                }
            }

            if (!isPro) {
                item {
                    EqualizerProBanner(onProClick = onProClick)
                }
            }

            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = BookPlayerTheme.spacing.large)
                        .alpha(if (isPro) 1f else 0.5f),
                    verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.small)
                ) {
                    Text(
                        text = "Current Preset",
                        style = MaterialTheme.typography.titleSmall,
                        color = BookPlayerTheme.colors.textMuted,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = state.eqPreset.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = BookPlayerTheme.colors.accentPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = BookPlayerTheme.spacing.large)
                        .alpha(if (isPro) 1f else 0.5f),
                    verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.small)
                ) {
                    Text(
                        text = "Presets",
                        style = MaterialTheme.typography.titleSmall,
                        color = BookPlayerTheme.colors.textMuted,
                        fontWeight = FontWeight.Bold
                    )
                    val presetItems = remember {
                        EqPreset.entries.filter { it != EqPreset.Custom }.map {
                            SegmentItem(it, it.displayName)
                        }
                    }
                    TactileSegmentedPillRow(
                        items = presetItems,
                        selectedItem = state.eqPreset,
                        onItemSelected = { preset ->
                            if (isPro) AudioEngine.setEqPreset(preset) else onProClick()
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            item {
                // Per-book toggle — Pro-gated. Default off. When on, saves eq_preset_<bookId> / eq_bands_<bookId> via repository.setSetting.
                GlassCard(
                    modifier = Modifier
                        .padding(horizontal = BookPlayerTheme.spacing.large)
                        .alpha(if (isPro) 1f else 0.6f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(BookPlayerTheme.spacing.large),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Remember for this book",
                                style = MaterialTheme.typography.titleSmall,
                                color = BookPlayerTheme.colors.textPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (currentBook != null) currentBook!!.title else "No book loaded",
                                style = MaterialTheme.typography.bodySmall,
                                color = BookPlayerTheme.colors.textMuted,
                                maxLines = 1
                            )
                            if (!isPro) {
                                Text(
                                    text = "Pro required — global only",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = BookPlayerTheme.colors.accentSecondary
                                )
                            }
                        }
                        TactileSwitch(
                            checked = perBookEnabled && isPro,
                            onCheckedChange = { enabled ->
                                if (!isPro) {
                                    onProClick()
                                } else if (currentBook == null) {
                                    // No book loaded — ignore
                                } else {
                                    controller?.setPerBookEqEnabled(enabled, isPro)
                                }
                            },
                            enabled = isPro && currentBook != null
                        )
                    }
                }
            }

            item {
                GlassCard(
                    modifier = Modifier
                        .padding(horizontal = BookPlayerTheme.spacing.large)
                        .alpha(if (isPro) 1f else 0.5f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(BookPlayerTheme.spacing.large),
                        verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.medium)
                    ) {
                        Text(
                            text = "Band Levels",
                            style = MaterialTheme.typography.titleSmall,
                            color = BookPlayerTheme.colors.textMuted,
                            fontWeight = FontWeight.Bold
                        )
                        if (state.eqBandCount == 0 || state.eqBandRange.first == state.eqBandRange.last) {
                            Text(
                                text = "Equalizer unavailable",
                                style = MaterialTheme.typography.bodyMedium,
                                color = BookPlayerTheme.colors.textMuted
                            )
                        } else {
                            for (i in 0 until state.eqBandCount) {
                                val freqHz = if (i < state.eqFrequencies.size) state.eqFrequencies[i] / 1000 else 0
                                val freqLabel = if (freqHz >= 1000) "${freqHz / 1000} kHz" else "$freqHz Hz"
                                val level = state.eqBands.getOrElse(i) { 0 }
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = freqLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = BookPlayerTheme.colors.textMuted
                                        )
                                        val dbVal = level / 100.0
                                        val dbLabel = if (dbVal > 0) String.format(java.util.Locale.US, "+%.1f dB", dbVal)
                                            else if (dbVal < 0) String.format(java.util.Locale.US, "%.1f dB", dbVal)
                                            else "0.0 dB"
                                        Text(
                                            text = dbLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = BookPlayerTheme.colors.accentPrimary
                                        )
                                    }
                                    Slider(
                                        value = level.toFloat(),
                                        onValueChange = { if (isPro) AudioEngine.setEqBand(i, it.toInt()) },
                                        valueRange = state.eqBandRange.first.toFloat()..state.eqBandRange.last.toFloat(),
                                        enabled = isPro,
                                        colors = SliderDefaults.colors(
                                            thumbColor = BookPlayerTheme.colors.accentPrimary,
                                            activeTrackColor = BookPlayerTheme.colors.accentPrimary,
                                            inactiveTrackColor = BookPlayerTheme.colors.bgCard
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))
            }
        }
    }
}

@Composable
private fun EqualizerProBanner(onProClick: () -> Unit) {
    GlassCard(
        modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(BookPlayerTheme.spacing.large),
            verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.medium)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.small)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .padding(2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = BookPlayerTheme.colors.accentSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Text(
                    text = "Equalizer is Pro — unlock with Pro",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = BookPlayerTheme.colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(BookPlayerTheme.shapes.pill),
                    color = BookPlayerTheme.colors.accentSecondary,
                    border = BorderStroke(1.dp, BookPlayerTheme.colors.accentSecondary)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = BookPlayerTheme.colors.onAccentSecondary,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "PRO",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = BookPlayerTheme.colors.onAccentSecondary
                        )
                    }
                }
            }
            Button(
                onClick = onProClick,
                shape = RoundedCornerShape(BookPlayerTheme.shapes.button),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BookPlayerTheme.colors.accentSecondary,
                    contentColor = BookPlayerTheme.colors.onAccentSecondary
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Unlock Pro",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
