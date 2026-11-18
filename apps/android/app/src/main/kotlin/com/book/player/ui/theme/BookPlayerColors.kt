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
    val onAccentPrimary: Color = Color.White,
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
    onAccentPrimary = BookPlayerColors.MoonlitOnAccentPrimary,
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
    onAccentPrimary = BookPlayerColors.ParchmentOnAccentPrimary,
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

val BotanicalSageColorScheme = BookPlayerColorScheme(
    bgBase = BookPlayerColors.BotanicalBase,
    bgSurface = BookPlayerColors.BotanicalSurface,
    bgCard = BookPlayerColors.BotanicalCard,
    bgCardHover = BookPlayerColors.BotanicalCardHover,
    bgElevated = BookPlayerColors.BotanicalElevated,
    bgGlass = BookPlayerColors.BotanicalGlass,
    accentPrimary = BookPlayerColors.BotanicalAccentPrimary,
    accentPrimaryLight = BookPlayerColors.BotanicalAccentPrimaryLight,
    onAccentPrimary = BookPlayerColors.BotanicalOnAccentPrimary,
    accentSecondary = BookPlayerColors.BotanicalAccentSecondary,
    onAccentSecondary = BookPlayerColors.BotanicalOnAccentSecondary,
    accentHero = BookPlayerColors.BotanicalAccentHero,
    accentTertiary = BookPlayerColors.BotanicalAccentTertiary,
    textPrimary = BookPlayerColors.BotanicalTextPrimary,
    textSecondary = BookPlayerColors.BotanicalTextSecondary,
    textMuted = BookPlayerColors.BotanicalTextMuted,
    borderColor = BookPlayerColors.BotanicalBorder,
    shadowColor = BookPlayerColors.BotanicalShadow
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
    onAccentPrimary = BookPlayerColors.ObsidianOnAccentPrimary,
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

val OxfordLeatherColorScheme = BookPlayerColorScheme(
    bgBase = BookPlayerColors.OxfordBase,
    bgSurface = BookPlayerColors.OxfordSurface,
    bgCard = BookPlayerColors.OxfordCard,
    bgCardHover = BookPlayerColors.OxfordCardHover,
    bgElevated = BookPlayerColors.OxfordElevated,
    bgGlass = BookPlayerColors.OxfordGlass,
    accentPrimary = BookPlayerColors.OxfordAccentPrimary,
    accentPrimaryLight = BookPlayerColors.OxfordAccentPrimaryLight,
    onAccentPrimary = BookPlayerColors.OxfordOnAccentPrimary,
    accentSecondary = BookPlayerColors.OxfordAccentSecondary,
    onAccentSecondary = BookPlayerColors.OxfordOnAccentSecondary,
    accentHero = BookPlayerColors.OxfordAccentHero,
    accentTertiary = BookPlayerColors.OxfordAccentTertiary,
    textPrimary = BookPlayerColors.OxfordTextPrimary,
    textSecondary = BookPlayerColors.OxfordTextSecondary,
    textMuted = BookPlayerColors.OxfordTextMuted,
    borderColor = BookPlayerColors.OxfordBorder,
    shadowColor = BookPlayerColors.OxfordShadow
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
    onAccentPrimary = BookPlayerColors.NordicOnAccentPrimary,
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
    onAccentPrimary = BookPlayerColors.SunsetOnAccentPrimary,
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

val TokyoCassetteColorScheme = BookPlayerColorScheme(
    bgBase = BookPlayerColors.TokyoBase,
    bgSurface = BookPlayerColors.TokyoSurface,
    bgCard = BookPlayerColors.TokyoCard,
    bgCardHover = BookPlayerColors.TokyoCardHover,
    bgElevated = BookPlayerColors.TokyoElevated,
    bgGlass = BookPlayerColors.TokyoGlass,
    accentPrimary = BookPlayerColors.TokyoAccentPrimary,
    accentPrimaryLight = BookPlayerColors.TokyoAccentPrimaryLight,
    onAccentPrimary = BookPlayerColors.TokyoOnAccentPrimary,
    accentSecondary = BookPlayerColors.TokyoAccentSecondary,
    onAccentSecondary = BookPlayerColors.TokyoOnAccentSecondary,
    accentHero = BookPlayerColors.TokyoAccentHero,
    accentTertiary = BookPlayerColors.TokyoAccentTertiary,
    textPrimary = BookPlayerColors.TokyoTextPrimary,
    textSecondary = BookPlayerColors.TokyoTextSecondary,
    textMuted = BookPlayerColors.TokyoTextMuted,
    borderColor = BookPlayerColors.TokyoBorder,
    shadowColor = BookPlayerColors.TokyoShadow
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
    onAccentPrimary = BookPlayerColors.OledOnAccentPrimary,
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
    ThemePreset.BotanicalSage -> BotanicalSageColorScheme
    ThemePreset.Obsidian -> ObsidianColorScheme
    ThemePreset.OxfordLeather -> OxfordLeatherColorScheme
    ThemePreset.NordicSlate -> NordicSlateColorScheme
    ThemePreset.SunsetEmber -> SunsetEmberColorScheme
    ThemePreset.TokyoCassette -> TokyoCassetteColorScheme
    ThemePreset.OledBlack -> OledBlackColorScheme
}

val ThemePreset.displayName: String
    get() = when (this) {
        ThemePreset.MoonlitKingdom -> "Moonlit Kingdom"
        ThemePreset.ParchmentSaga -> "Parchment Saga"
        ThemePreset.BotanicalSage -> "Botanical Sage"
        ThemePreset.Obsidian -> "Obsidian"
        ThemePreset.OxfordLeather -> "Oxford Leather"
        ThemePreset.NordicSlate -> "Nordic Slate"
        ThemePreset.SunsetEmber -> "Sunset Ember"
        ThemePreset.TokyoCassette -> "Tokyo Cassette"
        ThemePreset.OledBlack -> "OLED Black"
    }

val ThemePreset.harmonyType: String
    get() = when (this) {
        ThemePreset.MoonlitKingdom -> "Split-Complementary"
        ThemePreset.ParchmentSaga -> "Complementary Triad"
        ThemePreset.BotanicalSage -> "Natural Forest Triad"
        ThemePreset.Obsidian -> "Achromatic Monolith"
        ThemePreset.OxfordLeather -> "Warm Saddle Harmony"
        ThemePreset.NordicSlate -> "Cool Analogous"
        ThemePreset.SunsetEmber -> "Warm Analogous"
        ThemePreset.TokyoCassette -> "Acid Cassis Triad"
        ThemePreset.OledBlack -> "Pitch Void Contrast"
    }

val ThemePreset.description: String
    get() = when (this) {
        ThemePreset.MoonlitKingdom -> "Deep astral basalt with lapis azure & imperial gold"
        ThemePreset.ParchmentSaga -> "Warm linen vellum with archival prussian ink & gilded leaf"
        ThemePreset.BotanicalSage -> "Highland pine canopy with crushed silvery sage & wild honeycomb"
        ThemePreset.Obsidian -> "Basalt studio charcoal with argent steel & analog ember"
        ThemePreset.OxfordLeather -> "Dark roasted mahogany study with burnished amber & wax seal crimson"
        ThemePreset.NordicSlate -> "Fjord spruce with glacial quartz aqua & deep cobalt"
        ThemePreset.SunsetEmber -> "Smoked terracotta hearth with campfire saffron flame"
        ThemePreset.TokyoCassette -> "Nocturnal velvet cassis with electric wasabi pop & radiant orchid"
        ThemePreset.OledBlack -> "Pure pitch void with reference signal blue & record ember"
    }

val ThemePreset.badge: String
    get() = when (this) {
        ThemePreset.MoonlitKingdom -> "SPLIT COMPLEMENT"
        ThemePreset.ParchmentSaga -> "WARM HARMONY"
        ThemePreset.BotanicalSage -> "FOREST SANCTUARY"
        ThemePreset.Obsidian -> "MONOLITH"
        ThemePreset.OxfordLeather -> "ANTIQUE STUDY"
        ThemePreset.NordicSlate -> "COOL ANALOGOUS"
        ThemePreset.SunsetEmber -> "WARM ANALOGOUS"
        ThemePreset.TokyoCassette -> "CASSETTE FUNK"
        ThemePreset.OledBlack -> "TRUE CONTRAST"
    }

val ThemePreset.isLight: Boolean
    get() = this == ThemePreset.ParchmentSaga

val ThemePreset.isFunky: Boolean
    get() = this == ThemePreset.TokyoCassette

