package com.shrovia.player.ui.theme

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.shrovia.player.ui.components.ShroviaBackground
import com.shrovia.player.ui.components.GlassCard

@Composable
fun ThemePreviewContent(name: String) {
    ShroviaBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(ShroviaTheme.spacing.large),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.headlineMedium,
                color = ShroviaTheme.colors.textPrimary
            )
            
            Spacer(modifier = Modifier.height(ShroviaTheme.spacing.large))
            
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .padding(ShroviaTheme.spacing.medium)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "Glass Card Content",
                        color = ShroviaTheme.colors.textSecondary
                    )
                }
            }
            
            Spacer(modifier = Modifier.height(ShroviaTheme.spacing.large))
            
            Row(horizontalArrangement = Arrangement.spacedBy(ShroviaTheme.spacing.small)) {
                Button(
                    onClick = {},
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ShroviaTheme.colors.accentPrimary
                    )
                ) {
                    Text("Primary")
                }
                
                Button(
                    onClick = {},
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ShroviaTheme.colors.accentHero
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
    ShroviaTheme(preset = ThemePreset.Obsidian) {
        ThemePreviewContent("Obsidian Dark")
    }
}

@Preview(name = "Oxford Leather")
@Composable
fun OxfordLeatherPreview() {
    ShroviaTheme(preset = ThemePreset.OxfordLeather) {
        ThemePreviewContent("Oxford Leather")
    }
}

@Preview(name = "Nordic Slate")
@Composable
fun NordicSlatePreview() {
    ShroviaTheme(preset = ThemePreset.NordicSlate) {
        ThemePreviewContent("Nordic Slate")
    }
}

@Preview(name = "Sunset Ember")
@Composable
fun SunsetEmberPreview() {
    ShroviaTheme(preset = ThemePreset.SunsetEmber) {
        ThemePreviewContent("Sunset Ember")
    }
}

@Preview(name = "Tokyo Cassette")
@Composable
fun TokyoCassettePreview() {
    ShroviaTheme(preset = ThemePreset.TokyoCassette) {
        ThemePreviewContent("Tokyo Cassette")
    }
}

@Preview(name = "OLED Black")
@Composable
fun OledBlackPreview() {
    ShroviaTheme(preset = ThemePreset.OledBlack) {
        ThemePreviewContent("OLED Pure Black")
    }
}

