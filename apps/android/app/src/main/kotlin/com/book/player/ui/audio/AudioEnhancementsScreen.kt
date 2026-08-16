package com.book.player.ui.audio

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import com.book.player.ui.components.AudioboolBackground
import com.book.player.ui.components.GlassCard
import com.book.player.ui.theme.BookPlayerTheme

@Composable
fun AudioEnhancementsScreen(onBackClick: () -> Unit) {
    val state by AudioEngine.state.collectAsState()
    val scrollState = rememberScrollState()

    AudioboolBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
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
                    text = "Audio Enhancements",
                    style = MaterialTheme.typography.titleLarge,
                    color = BookPlayerTheme.colors.textPrimary
                )
            }

            Column(
                modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.medium)
            ) {
                SectionTitle("Loudness Enhancer")
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(BookPlayerTheme.spacing.large)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Loudness",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = BookPlayerTheme.colors.textPrimary
                            )
                            Switch(
                                checked = state.loudnessEnabled,
                                onCheckedChange = { AudioEngine.setLoudnessEnabled(it) },
                                colors = SwitchDefaults.colors(
                                    checkedTrackColor = BookPlayerTheme.colors.accentSecondary,
                                    checkedThumbColor = Color.White
                                )
                            )
                        }
                        Text(
                            text = "Enhances quiet passages",
                            style = MaterialTheme.typography.bodySmall,
                            color = BookPlayerTheme.colors.textMuted
                        )
                        if (state.loudnessEnabled) {
                            Slider(
                                value = state.loudnessGain.toFloat(),
                                onValueChange = { AudioEngine.setLoudnessGain(it.toInt()) },
                                valueRange = 0f..500f,
                                colors = SliderDefaults.colors(
                                    thumbColor = BookPlayerTheme.colors.accentPrimary,
                                    activeTrackColor = BookPlayerTheme.colors.accentPrimary,
                                    inactiveTrackColor = BookPlayerTheme.colors.bgCard
                                )
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "0 mB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = BookPlayerTheme.colors.textMuted
                                )
                                Text(
                                    text = "500 mB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = BookPlayerTheme.colors.textMuted
                                )
                            }
                            Text(
                                text = "Gain: ${state.loudnessGain} mB",
                                style = MaterialTheme.typography.labelSmall,
                                color = BookPlayerTheme.colors.accentPrimary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.xlarge))

                SectionTitle("Bass Boost")
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(BookPlayerTheme.spacing.large)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Bass Boost",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = BookPlayerTheme.colors.textPrimary
                            )
                            Switch(
                                checked = state.bassBoostEnabled,
                                onCheckedChange = { AudioEngine.setBassBoostEnabled(it) },
                                colors = SwitchDefaults.colors(
                                    checkedTrackColor = BookPlayerTheme.colors.accentSecondary,
                                    checkedThumbColor = Color.White
                                )
                            )
                        }
                        Text(
                            text = "Adds depth to low frequencies",
                            style = MaterialTheme.typography.bodySmall,
                            color = BookPlayerTheme.colors.textMuted
                        )
                        if (state.bassBoostEnabled) {
                            Slider(
                                value = state.bassBoostStrength.toFloat(),
                                onValueChange = { AudioEngine.setBassBoostStrength(it.toInt()) },
                                valueRange = 0f..1000f,
                                colors = SliderDefaults.colors(
                                    thumbColor = BookPlayerTheme.colors.accentPrimary,
                                    activeTrackColor = BookPlayerTheme.colors.accentPrimary,
                                    inactiveTrackColor = BookPlayerTheme.colors.bgCard
                                )
                            )
                            Text(
                                text = "Strength: ${state.bassBoostStrength}",
                                style = MaterialTheme.typography.labelSmall,
                                color = BookPlayerTheme.colors.accentPrimary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = BookPlayerTheme.colors.textMuted,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = BookPlayerTheme.spacing.small, bottom = BookPlayerTheme.spacing.small)
    )
}
