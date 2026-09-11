package com.book.player.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.font.FontFamily

/**
 * Desktop-only stand-in for the Android Theme.kt. Keeps ThemePreset,
 * the color schemes, and the BookPlayerTheme accessor identical to the
 * production file, minus Android Activity/WindowCompat/font-resource code.
 */
enum class ThemePreset {
    MoonlitKingdom,
    ParchmentSaga,
    AuroraRealms,
    Obsidian,
    MidnightCyber,
    NordicSlate,
    SunsetEmber,
    OledBlack
}

val AppFontFamily = FontFamily.Default

val AppTypography = Typography()

@Composable
fun BookPlayerTheme(
    preset: ThemePreset = ThemePreset.MoonlitKingdom,
    content: @Composable () -> Unit
) {
    val bookPlayerColors = when (preset) {
        ThemePreset.MoonlitKingdom -> MoonlitKingdomColorScheme
        ThemePreset.ParchmentSaga -> ParchmentSagaColorScheme
        ThemePreset.AuroraRealms -> AuroraRealmsColorScheme
        ThemePreset.Obsidian -> ObsidianColorScheme
        ThemePreset.MidnightCyber -> MidnightCyberColorScheme
        ThemePreset.NordicSlate -> NordicSlateColorScheme
        ThemePreset.SunsetEmber -> SunsetEmberColorScheme
        ThemePreset.OledBlack -> OledBlackColorScheme
    }

    val colorScheme = darkColorScheme(
        primary = bookPlayerColors.accentPrimary,
        secondary = bookPlayerColors.accentSecondary,
        tertiary = bookPlayerColors.accentTertiary,
        background = bookPlayerColors.bgBase,
        surface = bookPlayerColors.bgSurface,
        onPrimary = bookPlayerColors.textPrimary,
        onSecondary = bookPlayerColors.textPrimary,
        onTertiary = bookPlayerColors.textPrimary,
        onBackground = bookPlayerColors.textPrimary,
        onSurface = bookPlayerColors.textPrimary,
        surfaceVariant = bookPlayerColors.bgCard,
        onSurfaceVariant = bookPlayerColors.textSecondary,
        outline = bookPlayerColors.textMuted
    )

    CompositionLocalProvider(
        LocalBookPlayerColors provides bookPlayerColors
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            content = content
        )
    }
}

object BookPlayerTheme {
    val colors: BookPlayerColorScheme
        @Composable
        get() = LocalBookPlayerColors.current

    val spacing = BookPlayerSpacing
    val shapes = BookPlayerShapes
    val typography = AppTypography
}