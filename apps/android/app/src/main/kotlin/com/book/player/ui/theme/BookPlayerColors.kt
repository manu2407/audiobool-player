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
    val onAccentSecondary: Color = Color.White,
    val accentHero: Color,
    val accentTertiary: Color = accentPrimary,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val borderColor: Color = Color.White.copy(alpha = 0.08f),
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
    onAccentSecondary = BookPlayerColors.MoonlitOnAccentSecondary,
    accentHero = BookPlayerColors.MoonlitAccentHero,
    accentTertiary = BookPlayerColors.MoonlitAccentTertiary,
    textPrimary = BookPlayerColors.MoonlitTextPrimary,
    textSecondary = BookPlayerColors.MoonlitTextSecondary,
    textMuted = BookPlayerColors.MoonlitTextMuted,
    borderColor = BookPlayerColors.MoonlitBorder,
    shadowColor = BookPlayerColors.MoonlitShadow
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
    onAccentSecondary = BookPlayerColors.ParchmentOnAccentSecondary,
    accentHero = BookPlayerColors.ParchmentAccentHero,
    accentTertiary = BookPlayerColors.ParchmentAccentTertiary,
    textPrimary = BookPlayerColors.ParchmentTextPrimary,
    textSecondary = BookPlayerColors.ParchmentTextSecondary,
    textMuted = BookPlayerColors.ParchmentTextMuted,
    borderColor = BookPlayerColors.ParchmentBorder,
    shadowColor = BookPlayerColors.ParchmentShadow,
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
    onAccentSecondary = BookPlayerColors.AuroraOnAccentSecondary,
    accentHero = BookPlayerColors.AuroraAccentHero,
    accentTertiary = BookPlayerColors.AuroraAccentTertiary,
    textPrimary = BookPlayerColors.AuroraTextPrimary,
    textSecondary = BookPlayerColors.AuroraTextSecondary,
    textMuted = BookPlayerColors.AuroraTextMuted,
    borderColor = BookPlayerColors.AuroraBorder,
    shadowColor = BookPlayerColors.AuroraShadow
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
    onAccentSecondary = BookPlayerColors.ObsidianOnAccentSecondary,
    accentHero = BookPlayerColors.ObsidianAccentHero,
    accentTertiary = BookPlayerColors.ObsidianAccentTertiary,
    textPrimary = BookPlayerColors.ObsidianTextPrimary,
    textSecondary = BookPlayerColors.ObsidianTextSecondary,
    textMuted = BookPlayerColors.ObsidianTextMuted,
    borderColor = BookPlayerColors.ObsidianBorder,
    shadowColor = BookPlayerColors.ObsidianShadow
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
    onAccentSecondary = BookPlayerColors.MidnightOnAccentSecondary,
    accentHero = BookPlayerColors.MidnightAccentHero,
    accentTertiary = BookPlayerColors.MidnightAccentTertiary,
    textPrimary = BookPlayerColors.MidnightTextPrimary,
    textSecondary = BookPlayerColors.MidnightTextSecondary,
    textMuted = BookPlayerColors.MidnightTextMuted,
    borderColor = BookPlayerColors.MidnightBorder,
    shadowColor = BookPlayerColors.MidnightShadow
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
    onAccentSecondary = BookPlayerColors.NordicOnAccentSecondary,
    accentHero = BookPlayerColors.NordicAccentHero,
    accentTertiary = BookPlayerColors.NordicAccentTertiary,
    textPrimary = BookPlayerColors.NordicTextPrimary,
    textSecondary = BookPlayerColors.NordicTextSecondary,
    textMuted = BookPlayerColors.NordicTextMuted,
    borderColor = BookPlayerColors.NordicBorder,
    shadowColor = BookPlayerColors.NordicShadow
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
    onAccentSecondary = BookPlayerColors.SunsetOnAccentSecondary,
    accentHero = BookPlayerColors.SunsetAccentHero,
    accentTertiary = BookPlayerColors.SunsetAccentTertiary,
    textPrimary = BookPlayerColors.SunsetTextPrimary,
    textSecondary = BookPlayerColors.SunsetTextSecondary,
    textMuted = BookPlayerColors.SunsetTextMuted,
    borderColor = BookPlayerColors.SunsetBorder,
    shadowColor = BookPlayerColors.SunsetShadow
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
    onAccentSecondary = BookPlayerColors.OledOnAccentSecondary,
    accentHero = BookPlayerColors.OledAccentHero,
    accentTertiary = BookPlayerColors.OledAccentTertiary,
    textPrimary = BookPlayerColors.OledTextPrimary,
    textSecondary = BookPlayerColors.OledTextSecondary,
    textMuted = BookPlayerColors.OledTextMuted,
    borderColor = BookPlayerColors.OledBorder,
    shadowColor = BookPlayerColors.OledShadow
)

val LocalBookPlayerColors = staticCompositionLocalOf { MoonlitKingdomColorScheme }

fun getThemeColors(preset: ThemePreset): BookPlayerColorScheme = when (preset) {
    ThemePreset.MoonlitKingdom -> MoonlitKingdomColorScheme
    ThemePreset.ParchmentSaga -> ParchmentSagaColorScheme
    ThemePreset.AuroraRealms -> AuroraRealmsColorScheme
    ThemePreset.Obsidian -> ObsidianColorScheme
    ThemePreset.MidnightCyber -> MidnightCyberColorScheme
    ThemePreset.NordicSlate -> NordicSlateColorScheme
    ThemePreset.SunsetEmber -> SunsetEmberColorScheme
    ThemePreset.OledBlack -> OledBlackColorScheme
}

val ThemePreset.displayName: String
    get() = when (this) {
        ThemePreset.MoonlitKingdom -> "Moonlit Kingdom"
        ThemePreset.ParchmentSaga -> "Parchment Saga"
        ThemePreset.AuroraRealms -> "Aurora Realms"
        ThemePreset.Obsidian -> "Obsidian"
        ThemePreset.MidnightCyber -> "Midnight Cyber"
        ThemePreset.NordicSlate -> "Nordic Slate"
        ThemePreset.SunsetEmber -> "Sunset Ember"
        ThemePreset.OledBlack -> "OLED Black"
    }

val ThemePreset.harmonyType: String
    get() = when (this) {
        ThemePreset.MoonlitKingdom -> "Split-Complementary"
        ThemePreset.ParchmentSaga -> "Complementary Triad"
        ThemePreset.AuroraRealms -> "Triadic Spectrogram"
        ThemePreset.Obsidian -> "Achromatic Monolith"
        ThemePreset.MidnightCyber -> "High-Contrast Neo"
        ThemePreset.NordicSlate -> "Cool Analogous"
        ThemePreset.SunsetEmber -> "Warm Analogous"
        ThemePreset.OledBlack -> "Pitch Void Contrast"
    }

val ThemePreset.description: String
    get() = when (this) {
        ThemePreset.MoonlitKingdom -> "Navy indigo with gilded gold complement"
        ThemePreset.ParchmentSaga -> "Warm vellum with scribe's cobalt ink"
        ThemePreset.AuroraRealms -> "Cosmic violet, borealis cyan & orchid"
        ThemePreset.Obsidian -> "Basalt charcoal with coral ember spark"
        ThemePreset.MidnightCyber -> "Cyber void with neon cyan & volt lime"
        ThemePreset.NordicSlate -> "Arctic slate, glacial sky & seafoam mint"
        ThemePreset.SunsetEmber -> "Smoked mahogany with flame & saffron glow"
        ThemePreset.OledBlack -> "Pure pitch black with laser indigo & coral"
    }

val ThemePreset.badge: String
    get() = when (this) {
        ThemePreset.MoonlitKingdom -> "SPLIT COMPLEMENT"
        ThemePreset.ParchmentSaga -> "WARM HARMONY"
        ThemePreset.AuroraRealms -> "TRIADIC"
        ThemePreset.Obsidian -> "MONOLITH"
        ThemePreset.MidnightCyber -> "NEO-COMPLEMENT"
        ThemePreset.NordicSlate -> "COOL ANALOGOUS"
        ThemePreset.SunsetEmber -> "WARM ANALOGOUS"
        ThemePreset.OledBlack -> "TRUE CONTRAST"
    }

val ThemePreset.isLight: Boolean
    get() = this == ThemePreset.ParchmentSaga
