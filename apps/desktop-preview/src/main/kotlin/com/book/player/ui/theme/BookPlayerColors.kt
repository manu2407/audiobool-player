package com.book.player.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class BookPlayerColorScheme(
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
    val accentTertiary: Color = accentPrimary,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val borderColor: Color = Color.White.copy(alpha = 0.06f),
    val shadowColor: Color = Color.Black.copy(alpha = 0.4f),
    val isLightTheme: Boolean = false,
    val statusSuccess: Color = BookPlayerColors.Success,
    val statusWarning: Color = BookPlayerColors.Warning,
    val statusError: Color = BookPlayerColors.Error
)

val MoonlitKingdomColorScheme = BookPlayerColorScheme(
    bgBase = BookPlayerColors.MoonlitBase,
    bgSurface = BookPlayerColors.MoonlitSurface,
    bgCard = BookPlayerColors.MoonlitCard,
    bgCardHover = BookPlayerColors.MoonlitCardHover,
    bgElevated = BookPlayerColors.MoonlitElevated,
    bgGlass = BookPlayerColors.MoonlitGlass,
    accentPrimary = BookPlayerColors.MoonlitAccentPrimary,
    accentPrimaryLight = BookPlayerColors.MoonlitAccentPrimaryLight,
    accentSecondary = BookPlayerColors.MoonlitAccentSecondary,
    accentHero = BookPlayerColors.MoonlitAccentHero,
    accentTertiary = BookPlayerColors.MoonlitAccentTertiary,
    textPrimary = BookPlayerColors.MoonlitTextPrimary,
    textSecondary = BookPlayerColors.MoonlitTextSecondary,
    textMuted = BookPlayerColors.MoonlitTextMuted
)

val ParchmentSagaColorScheme = BookPlayerColorScheme(
    bgBase = BookPlayerColors.ParchmentBase,
    bgSurface = BookPlayerColors.ParchmentSurface,
    bgCard = BookPlayerColors.ParchmentCard,
    bgCardHover = BookPlayerColors.ParchmentCardHover,
    bgElevated = BookPlayerColors.ParchmentElevated,
    bgGlass = BookPlayerColors.ParchmentGlass,
    accentPrimary = BookPlayerColors.ParchmentAccentPrimary,
    accentPrimaryLight = BookPlayerColors.ParchmentAccentPrimaryLight,
    accentSecondary = BookPlayerColors.ParchmentAccentSecondary,
    accentHero = BookPlayerColors.ParchmentAccentHero,
    accentTertiary = BookPlayerColors.ParchmentAccentTertiary,
    textPrimary = BookPlayerColors.ParchmentTextPrimary,
    textSecondary = BookPlayerColors.ParchmentTextSecondary,
    textMuted = BookPlayerColors.ParchmentTextMuted,
    borderColor = Color(0xFF2B2438).copy(alpha = 0.12f),
    shadowColor = Color.Black.copy(alpha = 0.12f),
    isLightTheme = true
)

val AuroraRealmsColorScheme = BookPlayerColorScheme(
    bgBase = BookPlayerColors.AuroraBase,
    bgSurface = BookPlayerColors.AuroraSurface,
    bgCard = BookPlayerColors.AuroraCard,
    bgCardHover = BookPlayerColors.AuroraCardHover,
    bgElevated = BookPlayerColors.AuroraElevated,
    bgGlass = BookPlayerColors.AuroraGlass,
    accentPrimary = BookPlayerColors.AuroraAccentPrimary,
    accentPrimaryLight = BookPlayerColors.AuroraAccentPrimaryLight,
    accentSecondary = BookPlayerColors.AuroraAccentSecondary,
    accentHero = BookPlayerColors.AuroraAccentHero,
    accentTertiary = BookPlayerColors.AuroraAccentTertiary,
    textPrimary = BookPlayerColors.AuroraTextPrimary,
    textSecondary = BookPlayerColors.AuroraTextSecondary,
    textMuted = BookPlayerColors.AuroraTextMuted
)

val ObsidianColorScheme = BookPlayerColorScheme(
    bgBase = BookPlayerColors.ObsidianBase,
    bgSurface = BookPlayerColors.ObsidianSurface,
    bgCard = BookPlayerColors.ObsidianCard,
    bgCardHover = BookPlayerColors.ObsidianCardHover,
    bgElevated = BookPlayerColors.ObsidianElevated,
    bgGlass = BookPlayerColors.ObsidianGlass,
    accentPrimary = BookPlayerColors.ObsidianAccentPrimary,
    accentPrimaryLight = BookPlayerColors.ObsidianAccentPrimaryLight,
    accentSecondary = BookPlayerColors.ObsidianAccentSecondary,
    accentHero = BookPlayerColors.ObsidianAccentHero,
    textPrimary = BookPlayerColors.TextPrimary,
    textSecondary = BookPlayerColors.TextSecondary,
    textMuted = BookPlayerColors.TextMuted
)

val MidnightCyberColorScheme = BookPlayerColorScheme(
    bgBase = BookPlayerColors.MidnightBase,
    bgSurface = BookPlayerColors.MidnightSurface,
    bgCard = BookPlayerColors.MidnightCard,
    bgCardHover = BookPlayerColors.MidnightCardHover,
    bgElevated = BookPlayerColors.MidnightElevated,
    bgGlass = BookPlayerColors.MidnightGlass,
    accentPrimary = BookPlayerColors.MidnightAccentPrimary,
    accentPrimaryLight = BookPlayerColors.MidnightAccentPrimaryLight,
    accentSecondary = BookPlayerColors.MidnightAccentSecondary,
    accentHero = BookPlayerColors.MidnightAccentHero,
    textPrimary = BookPlayerColors.TextPrimary,
    textSecondary = BookPlayerColors.TextSecondary,
    textMuted = BookPlayerColors.TextMuted
)

val NordicSlateColorScheme = BookPlayerColorScheme(
    bgBase = BookPlayerColors.NordicBase,
    bgSurface = BookPlayerColors.NordicSurface,
    bgCard = BookPlayerColors.NordicCard,
    bgCardHover = BookPlayerColors.NordicCardHover,
    bgElevated = BookPlayerColors.NordicElevated,
    bgGlass = BookPlayerColors.NordicGlass,
    accentPrimary = BookPlayerColors.NordicAccentPrimary,
    accentPrimaryLight = BookPlayerColors.NordicAccentPrimaryLight,
    accentSecondary = BookPlayerColors.NordicAccentSecondary,
    accentHero = BookPlayerColors.NordicAccentHero,
    textPrimary = BookPlayerColors.TextPrimary,
    textSecondary = BookPlayerColors.TextSecondary,
    textMuted = BookPlayerColors.TextMuted
)

val SunsetEmberColorScheme = BookPlayerColorScheme(
    bgBase = BookPlayerColors.SunsetBase,
    bgSurface = BookPlayerColors.SunsetSurface,
    bgCard = BookPlayerColors.SunsetCard,
    bgCardHover = BookPlayerColors.SunsetCardHover,
    bgElevated = BookPlayerColors.SunsetElevated,
    bgGlass = BookPlayerColors.SunsetGlass,
    accentPrimary = BookPlayerColors.SunsetAccentPrimary,
    accentPrimaryLight = BookPlayerColors.SunsetAccentPrimaryLight,
    accentSecondary = BookPlayerColors.SunsetAccentSecondary,
    accentHero = BookPlayerColors.SunsetAccentHero,
    textPrimary = BookPlayerColors.TextPrimary,
    textSecondary = BookPlayerColors.TextSecondary,
    textMuted = BookPlayerColors.TextMuted
)

val OledBlackColorScheme = BookPlayerColorScheme(
    bgBase = BookPlayerColors.OledBase,
    bgSurface = BookPlayerColors.OledSurface,
    bgCard = BookPlayerColors.OledCard,
    bgCardHover = BookPlayerColors.OledCardHover,
    bgElevated = BookPlayerColors.OledElevated,
    bgGlass = BookPlayerColors.OledGlass,
    accentPrimary = BookPlayerColors.OledAccentPrimary,
    accentPrimaryLight = BookPlayerColors.OledAccentPrimaryLight,
    accentSecondary = BookPlayerColors.OledAccentSecondary,
    accentHero = BookPlayerColors.OledAccentHero,
    textPrimary = BookPlayerColors.TextPrimary,
    textSecondary = BookPlayerColors.TextSecondary,
    textMuted = BookPlayerColors.TextMuted
)

val LocalBookPlayerColors = staticCompositionLocalOf { MoonlitKingdomColorScheme }
