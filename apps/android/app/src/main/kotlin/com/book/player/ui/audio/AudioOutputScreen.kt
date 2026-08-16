package com.book.player.ui.audio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.book.player.playback.AudioEngine
import com.book.player.ui.components.AudioboolBackground
import com.book.player.ui.components.GlassCard
import com.book.player.ui.theme.BookPlayerTheme

@Composable
fun AudioOutputScreen(onBackClick: () -> Unit) {
    val state by AudioEngine.state.collectAsState()
    val scrollState = rememberScrollState()

    AudioboolBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = BookPlayerTheme.spacing.medium)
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
                    text = "Audio Output",
                    style = MaterialTheme.typography.titleLarge,
                    color = BookPlayerTheme.colors.textPrimary
                )
            }

            if (state.outputDevices.isEmpty()) {
                Text(
                    text = "No output devices found",
                    style = MaterialTheme.typography.bodyMedium,
                    color = BookPlayerTheme.colors.textMuted,
                    modifier = Modifier.padding(BookPlayerTheme.spacing.large)
                )
            } else {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = BookPlayerTheme.spacing.large)) {
                        state.outputDevices.forEachIndexed { index, device ->
                            if (index > 0) {
                                Divider(color = BookPlayerTheme.colors.borderColor)
                            }
                            DeviceRow(
                                device = device,
                                isActive = device.type == state.activeOutput,
                                isPreferred = device.type == state.preferredOutput
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
private fun DeviceRow(
    device: AudioEngine.OutputDevice,
    isActive: Boolean,
    isPreferred: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { AudioEngine.setPreferredOutput(device.type) }
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = deviceIcon(device.type),
            contentDescription = null,
            tint = BookPlayerTheme.colors.accentPrimary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.medium))
        Text(
            text = device.label,
            style = MaterialTheme.typography.bodyMedium,
            color = BookPlayerTheme.colors.textPrimary,
            modifier = Modifier.weight(1f),
            maxLines = 1
        )
        if (isActive) {
            Badge(text = "Active", color = BookPlayerTheme.colors.accentPrimary)
            Spacer(modifier = Modifier.width(6.dp))
        }
        if (isPreferred) {
            Badge(text = "Preferred", color = BookPlayerTheme.colors.statusSuccess)
        }
    }
}

@Composable
private fun Badge(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(BookPlayerTheme.shapes.pill),
        color = color
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

private fun deviceIcon(type: String): ImageVector {
    return when (type) {
        "bluetooth" -> Icons.Default.Bluetooth
        "wired" -> Icons.Default.Headphones
        "speaker" -> Icons.Default.Speaker
        "hdmi" -> Icons.Default.Tv
        else -> Icons.Default.Devices
    }
}
