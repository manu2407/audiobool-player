package com.book.player.ui.theme

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.book.player.ui.components.BookPlayerBackground
import com.book.player.ui.components.GlassCard

@Composable
fun ThemePreviewContent(name: String) {
    BookPlayerBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(BookPlayerTheme.spacing.large),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.headlineMedium,
                color = BookPlayerTheme.colors.textPrimary
            )
            
            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))
            
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .padding(BookPlayerTheme.spacing.medium)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "Glass Card Content",
                        color = BookPlayerTheme.colors.textSecondary
                    )
                }
            }
            
            Spacer(modifier = Modifier.height(BookPlayerTheme.spacing.large))
            
            Row(horizontalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.small)) {
                Button(
                    onClick = {},
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BookPlayerTheme.colors.accentPrimary
                    )
                ) {
                    Text("Primary")
                }
                
                Button(
                    onClick = {},
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BookPlayerTheme.colors.accentHero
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
    BookPlayerTheme(preset = ThemePreset.Obsidian) {
        ThemePreviewContent("Obsidian Dark")
    }
}

@Preview(name = "Oxford Leather")
@Composable
fun OxfordLeatherPreview() {
    BookPlayerTheme(preset = ThemePreset.OxfordLeather) {
        ThemePreviewContent("Oxford Leather")
    }
}

@Preview(name = "Nordic Slate")
@Composable
fun NordicSlatePreview() {
    BookPlayerTheme(preset = ThemePreset.NordicSlate) {
        ThemePreviewContent("Nordic Slate")
    }
}

@Preview(name = "Sunset Ember")
@Composable
fun SunsetEmberPreview() {
    BookPlayerTheme(preset = ThemePreset.SunsetEmber) {
        ThemePreviewContent("Sunset Ember")
    }
}

@Preview(name = "Tokyo Cassette")
@Composable
fun TokyoCassettePreview() {
    BookPlayerTheme(preset = ThemePreset.TokyoCassette) {
        ThemePreviewContent("Tokyo Cassette")
    }
}

@Preview(name = "OLED Black")
@Composable
fun OledBlackPreview() {
    BookPlayerTheme(preset = ThemePreset.OledBlack) {
        ThemePreviewContent("OLED Pure Black")
    }
}

