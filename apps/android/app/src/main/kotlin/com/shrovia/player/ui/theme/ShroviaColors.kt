package com.shrovia.player.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class ShroviaColorScheme(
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
    val statusSuccess: Color = ShroviaColors.Success,
    val statusWarning: Color = ShroviaColors.Warning,
    val statusError: Color = ShroviaColors.Error
)

val MoonlitKingdomColorScheme = ShroviaColorScheme(
    bgBase = ShroviaColors.MoonlitBase,
    bgSurface = ShroviaColors.MoonlitSurface,
    bgCard = ShroviaColors.MoonlitCard,
    bgCardHover = ShroviaColors.MoonlitCardHover,
    bgElevated = ShroviaColors.MoonlitElevated,
    bgGlass = ShroviaColors.MoonlitGlass,
    accentPrimary = ShroviaColors.MoonlitAccentPrimary,
    accentPrimaryLight = ShroviaColors.MoonlitAccentPrimaryLight,
    onAccentPrimary = ShroviaColors.MoonlitOnAccentPrimary,
    accentSecondary = ShroviaColors.MoonlitAccentSecondary,
    onAccentSecondary = ShroviaColors.MoonlitOnAccentSecondary,
    accentHero = ShroviaColors.MoonlitAccentHero,
    accentTertiary = ShroviaColors.MoonlitAccentTertiary,
    textPrimary = ShroviaColors.MoonlitTextPrimary,
    textSecondary = ShroviaColors.MoonlitTextSecondary,
    textMuted = ShroviaColors.MoonlitTextMuted,
    borderColor = ShroviaColors.MoonlitBorder,
    shadowColor = ShroviaColors.MoonlitShadow
)

val ParchmentSagaColorScheme = ShroviaColorScheme(
    bgBase = ShroviaColors.ParchmentBase,
    bgSurface = ShroviaColors.ParchmentSurface,
    bgCard = ShroviaColors.ParchmentCard,
    bgCardHover = ShroviaColors.ParchmentCardHover,
    bgElevated = ShroviaColors.ParchmentElevated,
    bgGlass = ShroviaColors.ParchmentGlass,
    accentPrimary = ShroviaColors.ParchmentAccentPrimary,
    accentPrimaryLight = ShroviaColors.ParchmentAccentPrimaryLight,
    onAccentPrimary = ShroviaColors.ParchmentOnAccentPrimary,
    accentSecondary = ShroviaColors.ParchmentAccentSecondary,
    onAccentSecondary = ShroviaColors.ParchmentOnAccentSecondary,
    accentHero = ShroviaColors.ParchmentAccentHero,
    accentTertiary = ShroviaColors.ParchmentAccentTertiary,
    textPrimary = ShroviaColors.ParchmentTextPrimary,
    textSecondary = ShroviaColors.ParchmentTextSecondary,
    textMuted = ShroviaColors.ParchmentTextMuted,
    borderColor = ShroviaColors.ParchmentBorder,
    shadowColor = ShroviaColors.ParchmentShadow,
    isLightTheme = true
)

val BotanicalSageColorScheme = ShroviaColorScheme(
    bgBase = ShroviaColors.BotanicalBase,
    bgSurface = ShroviaColors.BotanicalSurface,
    bgCard = ShroviaColors.BotanicalCard,
    bgCardHover = ShroviaColors.BotanicalCardHover,
    bgElevated = ShroviaColors.BotanicalElevated,
    bgGlass = ShroviaColors.BotanicalGlass,
    accentPrimary = ShroviaColors.BotanicalAccentPrimary,
    accentPrimaryLight = ShroviaColors.BotanicalAccentPrimaryLight,
    onAccentPrimary = ShroviaColors.BotanicalOnAccentPrimary,
    accentSecondary = ShroviaColors.BotanicalAccentSecondary,
    onAccentSecondary = ShroviaColors.BotanicalOnAccentSecondary,
    accentHero = ShroviaColors.BotanicalAccentHero,
    accentTertiary = ShroviaColors.BotanicalAccentTertiary,
    textPrimary = ShroviaColors.BotanicalTextPrimary,
    textSecondary = ShroviaColors.BotanicalTextSecondary,
    textMuted = ShroviaColors.BotanicalTextMuted,
    borderColor = ShroviaColors.BotanicalBorder,
    shadowColor = ShroviaColors.BotanicalShadow
)

val ObsidianColorScheme = ShroviaColorScheme(
    bgBase = ShroviaColors.ObsidianBase,
    bgSurface = ShroviaColors.ObsidianSurface,
    bgCard = ShroviaColors.ObsidianCard,
    bgCardHover = ShroviaColors.ObsidianCardHover,
    bgElevated = ShroviaColors.ObsidianElevated,
    bgGlass = ShroviaColors.ObsidianGlass,
    accentPrimary = ShroviaColors.ObsidianAccentPrimary,
    accentPrimaryLight = ShroviaColors.ObsidianAccentPrimaryLight,
    onAccentPrimary = ShroviaColors.ObsidianOnAccentPrimary,
    accentSecondary = ShroviaColors.ObsidianAccentSecondary,
    onAccentSecondary = ShroviaColors.ObsidianOnAccentSecondary,
    accentHero = ShroviaColors.ObsidianAccentHero,
    accentTertiary = ShroviaColors.ObsidianAccentTertiary,
    textPrimary = ShroviaColors.ObsidianTextPrimary,
    textSecondary = ShroviaColors.ObsidianTextSecondary,
    textMuted = ShroviaColors.ObsidianTextMuted,
    borderColor = ShroviaColors.ObsidianBorder,
    shadowColor = ShroviaColors.ObsidianShadow
)

val OxfordLeatherColorScheme = ShroviaColorScheme(
    bgBase = ShroviaColors.OxfordBase,
    bgSurface = ShroviaColors.OxfordSurface,
    bgCard = ShroviaColors.OxfordCard,
    bgCardHover = ShroviaColors.OxfordCardHover,
    bgElevated = ShroviaColors.OxfordElevated,
    bgGlass = ShroviaColors.OxfordGlass,
    accentPrimary = ShroviaColors.OxfordAccentPrimary,
    accentPrimaryLight = ShroviaColors.OxfordAccentPrimaryLight,
    onAccentPrimary = ShroviaColors.OxfordOnAccentPrimary,
    accentSecondary = ShroviaColors.OxfordAccentSecondary,
    onAccentSecondary = ShroviaColors.OxfordOnAccentSecondary,
    accentHero = ShroviaColors.OxfordAccentHero,
    accentTertiary = ShroviaColors.OxfordAccentTertiary,
    textPrimary = ShroviaColors.OxfordTextPrimary,
    textSecondary = ShroviaColors.OxfordTextSecondary,
    textMuted = ShroviaColors.OxfordTextMuted,
    borderColor = ShroviaColors.OxfordBorder,
    shadowColor = ShroviaColors.OxfordShadow
)

val NordicSlateColorScheme = ShroviaColorScheme(
    bgBase = ShroviaColors.NordicBase,
    bgSurface = ShroviaColors.NordicSurface,
    bgCard = ShroviaColors.NordicCard,
    bgCardHover = ShroviaColors.NordicCardHover,
    bgElevated = ShroviaColors.NordicElevated,
    bgGlass = ShroviaColors.NordicGlass,
    accentPrimary = ShroviaColors.NordicAccentPrimary,
    accentPrimaryLight = ShroviaColors.NordicAccentPrimaryLight,
    onAccentPrimary = ShroviaColors.NordicOnAccentPrimary,
    accentSecondary = ShroviaColors.NordicAccentSecondary,
    onAccentSecondary = ShroviaColors.NordicOnAccentSecondary,
    accentHero = ShroviaColors.NordicAccentHero,
    accentTertiary = ShroviaColors.NordicAccentTertiary,
    textPrimary = ShroviaColors.NordicTextPrimary,
    textSecondary = ShroviaColors.NordicTextSecondary,
    textMuted = ShroviaColors.NordicTextMuted,
    borderColor = ShroviaColors.NordicBorder,
    shadowColor = ShroviaColors.NordicShadow
)

val SunsetEmberColorScheme = ShroviaColorScheme(
    bgBase = ShroviaColors.SunsetBase,
    bgSurface = ShroviaColors.SunsetSurface,
    bgCard = ShroviaColors.SunsetCard,
    bgCardHover = ShroviaColors.SunsetCardHover,
    bgElevated = ShroviaColors.SunsetElevated,
    bgGlass = ShroviaColors.SunsetGlass,
    accentPrimary = ShroviaColors.SunsetAccentPrimary,
    accentPrimaryLight = ShroviaColors.SunsetAccentPrimaryLight,
    onAccentPrimary = ShroviaColors.SunsetOnAccentPrimary,
    accentSecondary = ShroviaColors.SunsetAccentSecondary,
    onAccentSecondary = ShroviaColors.SunsetOnAccentSecondary,
    accentHero = ShroviaColors.SunsetAccentHero,
    accentTertiary = ShroviaColors.SunsetAccentTertiary,
    textPrimary = ShroviaColors.SunsetTextPrimary,
    textSecondary = ShroviaColors.SunsetTextSecondary,
    textMuted = ShroviaColors.SunsetTextMuted,
    borderColor = ShroviaColors.SunsetBorder,
    shadowColor = ShroviaColors.SunsetShadow
)

val TokyoCassetteColorScheme = ShroviaColorScheme(
    bgBase = ShroviaColors.TokyoBase,
    bgSurface = ShroviaColors.TokyoSurface,
    bgCard = ShroviaColors.TokyoCard,
    bgCardHover = ShroviaColors.TokyoCardHover,
    bgElevated = ShroviaColors.TokyoElevated,
    bgGlass = ShroviaColors.TokyoGlass,
    accentPrimary = ShroviaColors.TokyoAccentPrimary,
    accentPrimaryLight = ShroviaColors.TokyoAccentPrimaryLight,
    onAccentPrimary = ShroviaColors.TokyoOnAccentPrimary,
    accentSecondary = ShroviaColors.TokyoAccentSecondary,
    onAccentSecondary = ShroviaColors.TokyoOnAccentSecondary,
    accentHero = ShroviaColors.TokyoAccentHero,
    accentTertiary = ShroviaColors.TokyoAccentTertiary,
    textPrimary = ShroviaColors.TokyoTextPrimary,
    textSecondary = ShroviaColors.TokyoTextSecondary,
    textMuted = ShroviaColors.TokyoTextMuted,
    borderColor = ShroviaColors.TokyoBorder,
    shadowColor = ShroviaColors.TokyoShadow
)

val OledBlackColorScheme = ShroviaColorScheme(
    bgBase = ShroviaColors.OledBase,
    bgSurface = ShroviaColors.OledSurface,
    bgCard = ShroviaColors.OledCard,
    bgCardHover = ShroviaColors.OledCardHover,
    bgElevated = ShroviaColors.OledElevated,
    bgGlass = ShroviaColors.OledGlass,
    accentPrimary = ShroviaColors.OledAccentPrimary,
    accentPrimaryLight = ShroviaColors.OledAccentPrimaryLight,
    onAccentPrimary = ShroviaColors.OledOnAccentPrimary,
    accentSecondary = ShroviaColors.OledAccentSecondary,
    onAccentSecondary = ShroviaColors.OledOnAccentSecondary,
    accentHero = ShroviaColors.OledAccentHero,
    accentTertiary = ShroviaColors.OledAccentTertiary,
    textPrimary = ShroviaColors.OledTextPrimary,
    textSecondary = ShroviaColors.OledTextSecondary,
    textMuted = ShroviaColors.OledTextMuted,
    borderColor = ShroviaColors.OledBorder,
    shadowColor = ShroviaColors.OledShadow
)

val LocalShroviaColors = staticCompositionLocalOf { MoonlitKingdomColorScheme }

fun getThemeColors(preset: ThemePreset): ShroviaColorScheme = when (preset) {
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

