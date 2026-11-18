package com.book.player.ui.audio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.book.player.playback.AudioEngine
import com.book.player.ui.components.BookPlayerBackground
import com.book.player.ui.components.GlassCard
import com.book.player.ui.components.TactileSwitch
import com.book.player.ui.theme.BookPlayerTheme

@Composable
fun AudioEnhancementsScreen(
    onBackClick: () -> Unit,
    isPro: Boolean = true,
    onProClick: () -> Unit = {}
) {
    val state by AudioEngine.state.collectAsState()
    val scrollState = rememberScrollState()

    BookPlayerBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
        ) {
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
                    text = "Audio Enhancements",
                    style = BookPlayerTheme.typography.serifHeader.copy(fontSize = 28.sp, lineHeight = 34.sp),
                    color = BookPlayerTheme.colors.textPrimary
                )
            }

            Column(
                modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.medium)
            ) {
                if (!isPro) {
                    EnhancementsProBanner(onProClick = onProClick)
                    Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.medium))
                }

                SectionTitle("Loudness Enhancer")
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (isPro) 1f else 0.5f)
                ) {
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
                            TactileSwitch(
                                checked = state.loudnessEnabled,
                                onCheckedChange = {
                                    if (isPro) AudioEngine.setLoudnessEnabled(it) else onProClick()
                                },
                                enabled = isPro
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
                                onValueChange = { if (isPro) AudioEngine.setLoudnessGain(it.toInt()) },
                                valueRange = 0f..500f,
                                enabled = isPro,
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
                                    text = "+0.0 dB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = BookPlayerTheme.colors.textMuted
                                )
                                Text(
                                    text = "+5.0 dB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = BookPlayerTheme.colors.textMuted
                                )
                            }
                            val gainDb = state.loudnessGain / 100.0
                            val gainLabel = if (gainDb > 0) String.format(java.util.Locale.US, "+%.1f dB", gainDb) else "0.0 dB"
                            Text(
                                text = "Gain: $gainLabel",
                                style = MaterialTheme.typography.labelSmall,
                                color = BookPlayerTheme.colors.accentPrimary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.xlarge))

                SectionTitle("Bass Boost")
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (isPro) 1f else 0.5f)
                ) {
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
                            TactileSwitch(
                                checked = state.bassBoostEnabled,
                                onCheckedChange = {
                                    if (isPro) AudioEngine.setBassBoostEnabled(it) else onProClick()
                                },
                                enabled = isPro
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
                                onValueChange = { if (isPro) AudioEngine.setBassBoostStrength(it.toInt()) },
                                valueRange = 0f..1000f,
                                enabled = isPro,
                                colors = SliderDefaults.colors(
                                    thumbColor = BookPlayerTheme.colors.accentPrimary,
                                    activeTrackColor = BookPlayerTheme.colors.accentPrimary,
                                    inactiveTrackColor = BookPlayerTheme.colors.bgCard
                                )
                            )
                            Text(
                                text = "Strength: ${(state.bassBoostStrength / 10)}%",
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
private fun EnhancementsProBanner(onProClick: () -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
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
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = BookPlayerTheme.colors.accentSecondary,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = "Audio Enhancements is Pro",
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
