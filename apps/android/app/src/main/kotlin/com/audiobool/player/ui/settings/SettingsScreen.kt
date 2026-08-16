package com.audiobool.player.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.audiobool.player.ui.components.AudioboolBackground
import com.audiobool.player.ui.theme.AudioboolTheme
import com.audiobool.player.ui.theme.ThemePreset

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel
) {
    val uiState by viewModel.uiState.collectAsState()
    val scrollState = rememberScrollState()

    AudioboolBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(AudioboolTheme.spacing.large)
                .verticalScroll(scrollState)
        ) {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = AudioboolTheme.colors.textPrimary
            )

            Spacer(modifier = Modifier.height(AudioboolTheme.spacing.large))

            SectionHeader("Theming")
            ThemeCarousel(
                selected = uiState.themePreset,
                onSelected = viewModel::onThemeChanged
            )

            Spacer(modifier = Modifier.height(AudioboolTheme.spacing.large))

            SectionHeader("Playback")
            SettingsItem("Smart Rewind", "${uiState.smartRewindMs / 1000}s", onClick = { /* Show picker */ })
            SettingsItem("Default Speed", "${uiState.defaultSpeed}x", onClick = { /* Show picker */ })
            SettingsItem("Audio Preset", uiState.audioPreset, onClick = { /* Show picker */ })

            Spacer(modifier = Modifier.height(AudioboolTheme.spacing.large))

            SectionHeader("About")
            SettingsItem("Version", "0.1.0 (build 1)", icon = Icons.Default.Info)
            SettingsItem("Licenses", "", icon = Icons.Default.ChevronRight)
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = AudioboolTheme.colors.accentPrimary,
        modifier = Modifier.padding(vertical = AudioboolTheme.spacing.small)
    )
}

@Composable
private fun ThemeCarousel(
    selected: ThemePreset,
    onSelected: (ThemePreset) -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(AudioboolTheme.spacing.medium),
        contentPadding = PaddingValues(vertical = AudioboolTheme.spacing.small)
    ) {
        items(ThemePreset.values()) { preset ->
            ThemeCard(
                preset = preset,
                isSelected = preset == selected,
                onClick = { onSelected(preset) }
            )
        }
    }
}

@Composable
private fun ThemeCard(
    preset: ThemePreset,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val name = preset.name.replace("([a-z])([A-Z])".toRegex(), "$1 $2")
    
    Surface(
        modifier = Modifier
            .width(120.dp)
            .clickable(onClick = onClick),
        color = if (isSelected) AudioboolTheme.colors.accentPrimary.copy(alpha = 0.1f) else AudioboolTheme.colors.bgSurface,
        shape = RoundedCornerShape(AudioboolTheme.shapes.medium),
        border = if (isSelected) androidx.compose.foundation.BorderStroke(2.dp, AudioboolTheme.colors.accentPrimary) else null
    ) {
        Column(
            modifier = Modifier.padding(AudioboolTheme.spacing.medium),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(getPresetColor(preset), RoundedCornerShape(8.dp))
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = name,
                style = MaterialTheme.typography.labelSmall,
                color = if (isSelected) AudioboolTheme.colors.textPrimary else AudioboolTheme.colors.textSecondary,
                maxLines = 1
            )
        }
    }
}

private fun getPresetColor(preset: ThemePreset): Color {
    return when(preset) {
        ThemePreset.Obsidian -> Color(0xFF0F1115)
        ThemePreset.MidnightCyber -> Color(0xFF08090E)
        ThemePreset.NordicSlate -> Color(0xFF0F172A)
        ThemePreset.SunsetEmber -> Color(0xFF180E10)
        ThemePreset.OledBlack -> Color(0xFF000000)
    }
}

@Composable
private fun SettingsItem(
    title: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: (() -> Unit)? = null
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        color = Color.Transparent
    ) {
        Row(
            modifier = Modifier.padding(vertical = AudioboolTheme.spacing.medium),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.bodyLarge, color = AudioboolTheme.colors.textPrimary)
                if (value.isNotEmpty()) {
                    Text(text = value, style = MaterialTheme.typography.bodySmall, color = AudioboolTheme.colors.textMuted)
                }
            }
            if (icon != null) {
                Icon(imageVector = icon, contentDescription = null, tint = AudioboolTheme.colors.textMuted)
            }
        }
    }
}
