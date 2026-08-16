package com.audiobool.player.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class AudioboolColorScheme(
    val bgBase: Color,
    val bgSurface: Color,
    val bgCard: Color,
    val bgCardHover: Color,
    val bgElevated: Color,
    val bgGlass: Color,
    val accentPrimary: Color,
    val accentPrimaryLight: Color,
    val accentSecondary: Color,
    val accentHero: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val statusSuccess: Color = AudioboolColors.Success,
    val statusWarning: Color = AudioboolColors.Warning,
    val statusError: Color = AudioboolColors.Error
)

val ObsidianColorScheme = AudioboolColorScheme(
    bgBase = AudioboolColors.ObsidianBase,
    bgSurface = AudioboolColors.ObsidianSurface,
    bgCard = AudioboolColors.ObsidianCard,
    bgCardHover = AudioboolColors.ObsidianCardHover,
    bgElevated = AudioboolColors.ObsidianElevated,
    bgGlass = AudioboolColors.ObsidianGlass,
    accentPrimary = AudioboolColors.ObsidianAccentPrimary,
    accentPrimaryLight = AudioboolColors.ObsidianAccentPrimaryLight,
    accentSecondary = AudioboolColors.ObsidianAccentSecondary,
    accentHero = AudioboolColors.ObsidianAccentHero,
    textPrimary = AudioboolColors.TextPrimary,
    textSecondary = AudioboolColors.TextSecondary,
    textMuted = AudioboolColors.TextMuted
)

val MidnightCyberColorScheme = AudioboolColorScheme(
    bgBase = AudioboolColors.MidnightBase,
    bgSurface = AudioboolColors.MidnightSurface,
    bgCard = AudioboolColors.MidnightCard,
    bgCardHover = AudioboolColors.MidnightCardHover,
    bgElevated = AudioboolColors.MidnightElevated,
    bgGlass = AudioboolColors.MidnightGlass,
    accentPrimary = AudioboolColors.MidnightAccentPrimary,
    accentPrimaryLight = AudioboolColors.MidnightAccentPrimaryLight,
    accentSecondary = AudioboolColors.MidnightAccentSecondary,
    accentHero = AudioboolColors.MidnightAccentHero,
    textPrimary = AudioboolColors.TextPrimary,
    textSecondary = AudioboolColors.TextSecondary,
    textMuted = AudioboolColors.TextMuted
)

val NordicSlateColorScheme = AudioboolColorScheme(
    bgBase = AudioboolColors.NordicBase,
    bgSurface = AudioboolColors.NordicSurface,
    bgCard = AudioboolColors.NordicCard,
    bgCardHover = AudioboolColors.NordicCardHover,
    bgElevated = AudioboolColors.NordicElevated,
    bgGlass = AudioboolColors.NordicGlass,
    accentPrimary = AudioboolColors.NordicAccentPrimary,
    accentPrimaryLight = AudioboolColors.NordicAccentPrimaryLight,
    accentSecondary = AudioboolColors.NordicAccentSecondary,
    accentHero = AudioboolColors.NordicAccentHero,
    textPrimary = AudioboolColors.TextPrimary,
    textSecondary = AudioboolColors.TextSecondary,
    textMuted = AudioboolColors.TextMuted
)

val SunsetEmberColorScheme = AudioboolColorScheme(
    bgBase = AudioboolColors.SunsetBase,
    bgSurface = AudioboolColors.SunsetSurface,
    bgCard = AudioboolColors.SunsetCard,
    bgCardHover = AudioboolColors.SunsetCardHover,
    bgElevated = AudioboolColors.SunsetElevated,
    bgGlass = AudioboolColors.SunsetGlass,
    accentPrimary = AudioboolColors.SunsetAccentPrimary,
    accentPrimaryLight = AudioboolColors.SunsetAccentPrimaryLight,
    accentSecondary = AudioboolColors.SunsetAccentSecondary,
    accentHero = AudioboolColors.SunsetAccentHero,
    textPrimary = AudioboolColors.TextPrimary,
    textSecondary = AudioboolColors.TextSecondary,
    textMuted = AudioboolColors.TextMuted
)

val OledBlackColorScheme = AudioboolColorScheme(
    bgBase = AudioboolColors.OledBase,
    bgSurface = AudioboolColors.OledSurface,
    bgCard = AudioboolColors.OledCard,
    bgCardHover = AudioboolColors.OledCardHover,
    bgElevated = AudioboolColors.OledElevated,
    bgGlass = AudioboolColors.OledGlass,
    accentPrimary = AudioboolColors.OledAccentPrimary,
    accentPrimaryLight = AudioboolColors.OledAccentPrimaryLight,
    accentSecondary = AudioboolColors.OledAccentSecondary,
    accentHero = AudioboolColors.OledAccentHero,
    textPrimary = AudioboolColors.TextPrimary,
    textSecondary = AudioboolColors.TextSecondary,
    textMuted = AudioboolColors.TextMuted
)

val LocalAudioboolColors = staticCompositionLocalOf { ObsidianColorScheme }
