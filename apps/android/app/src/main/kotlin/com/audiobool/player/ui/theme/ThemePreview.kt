package com.audiobool.player.ui.theme

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.audiobool.player.ui.components.AudioboolBackground
import com.audiobool.player.ui.components.GlassCard

@Composable
fun ThemePreviewContent(name: String) {
    AudioboolBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(AudioboolTheme.spacing.large),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.headlineMedium,
                color = AudioboolTheme.colors.textPrimary
            )
            
            Spacer(modifier = Modifier.height(AudioboolTheme.spacing.large))
            
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .padding(AudioboolTheme.spacing.medium)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "Glass Card Content",
                        color = AudioboolTheme.colors.textSecondary
                    )
                }
            }
            
            Spacer(modifier = Modifier.height(AudioboolTheme.spacing.large))
            
            Row(horizontalArrangement = Arrangement.spacedBy(AudioboolTheme.spacing.small)) {
                Button(
                    onClick = {},
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AudioboolTheme.colors.accentPrimary
                    )
                ) {
                    Text("Primary")
                }
                
                Button(
                    onClick = {},
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AudioboolTheme.colors.accentHero
                    )
                ) {
                    Text("Hero")
                }
            }
        }
    }
}

@Preview(name = "Obsidian")
@Composable
fun ObsidianPreview() {
    AudioboolPlayerTheme(preset = ThemePreset.Obsidian) {
        ThemePreviewContent("Obsidian Dark")
    }
}

@Preview(name = "Midnight Cyber")
@Composable
fun MidnightCyberPreview() {
    AudioboolPlayerTheme(preset = ThemePreset.MidnightCyber) {
        ThemePreviewContent("Midnight Cyber")
    }
}

@Preview(name = "Nordic Slate")
@Composable
fun NordicSlatePreview() {
    AudioboolPlayerTheme(preset = ThemePreset.NordicSlate) {
        ThemePreviewContent("Nordic Slate")
    }
}

@Preview(name = "Sunset Ember")
@Composable
fun SunsetEmberPreview() {
    AudioboolPlayerTheme(preset = ThemePreset.SunsetEmber) {
        ThemePreviewContent("Sunset Ember")
    }
}

@Preview(name = "OLED Black")
@Composable
fun OledBlackPreview() {
    AudioboolPlayerTheme(preset = ThemePreset.OledBlack) {
        ThemePreviewContent("OLED Pure Black")
    }
}
