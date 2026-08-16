package com.book.player.ui.audio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.book.player.playback.AudioEngine
import com.book.player.playback.AudioEngine.EqPreset
import com.book.player.ui.components.AudioboolBackground
import com.book.player.ui.components.GlassCard
import com.book.player.ui.theme.BookPlayerTheme

@Composable
fun EqualizerScreen(onBackClick: () -> Unit) {
    val state by AudioEngine.state.collectAsState()

    AudioboolBackground {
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
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.Default.ArrowBack,
                            contentDescription = "Back",
                            tint = BookPlayerTheme.colors.textPrimary
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Equalizer",
                        style = MaterialTheme.typography.titleLarge,
                        color = BookPlayerTheme.colors.textPrimary
                    )
                }
            }

            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = BookPlayerTheme.spacing.large),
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
                        .padding(horizontal = BookPlayerTheme.spacing.large),
                    verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.small)
                ) {
                    Text(
                        text = "Presets",
                        style = MaterialTheme.typography.titleSmall,
                        color = BookPlayerTheme.colors.textMuted,
                        fontWeight = FontWeight.Bold
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(EqPreset.entries.filter { it != EqPreset.Custom }) { preset ->
                            val selected = preset == state.eqPreset
                            Surface(
                                onClick = { AudioEngine.setEqPreset(preset) },
                                shape = RoundedCornerShape(BookPlayerTheme.shapes.pill),
                                color = if (selected) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.bgCard
                            ) {
                                Text(
                                    text = preset.displayName,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selected) Color.White else BookPlayerTheme.colors.textPrimary
                                )
                            }
                        }
                    }
                }
            }

            item {
                GlassCard(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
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
                                val freq = if (i < state.eqFrequencies.size) state.eqFrequencies[i] else 0
                                val freqLabel = if (freq >= 1000) "${freq / 1000} kHz" else "$freq Hz"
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
                                        Text(
                                            text = "$level mB",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = BookPlayerTheme.colors.accentPrimary
                                        )
                                    }
                                    Slider(
                                        value = level.toFloat(),
                                        onValueChange = { AudioEngine.setEqBand(i, it.toInt()) },
                                        valueRange = state.eqBandRange.first.toFloat()..state.eqBandRange.last.toFloat(),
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