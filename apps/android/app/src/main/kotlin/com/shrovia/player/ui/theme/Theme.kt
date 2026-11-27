package com.shrovia.player.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.shrovia.player.R

enum class ThemePreset {
    MoonlitKingdom,
    ParchmentSaga,
    BotanicalSage,
    Obsidian,
    OxfordLeather,
    NordicSlate,
    SunsetEmber,
    TokyoCassette,
    OledBlack
}

// Plus Jakarta Sans — the Luminous Immersion UI font
val AppFontFamily = FontFamily(
    Font(R.font.plus_jakarta_regular, FontWeight.Normal),
    Font(R.font.plus_jakarta_medium, FontWeight.Medium),
    Font(R.font.plus_jakarta_semibold, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_bold, FontWeight.Bold)
)

// Playfair Display — serif for book titles / screen headers
val SerifFontFamily = FontFamily(
    Font(R.font.playfair_regular, FontWeight.Normal),
    Font(R.font.playfair_bold, FontWeight.Bold)
)

object ShroviaTypography {
    val serifTitle = TextStyle(
        fontFamily = SerifFontFamily,
        fontSize = 28.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 36.sp
    )
    val serifHeader = TextStyle(
        fontFamily = SerifFontFamily,
        fontSize = 34.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 42.sp
    )
    val serifSection = TextStyle(
        fontFamily = SerifFontFamily,
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 24.sp
    )
}

val AppTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = AppFontFamily,
        fontSize = 32.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 40.sp,
        letterSpacing = (-0.02).em
    ),
    headlineMedium = TextStyle(
        fontFamily = AppFontFamily,
        fontSize = 24.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 32.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = AppFontFamily,
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 28.sp
    ),
    titleLarge = TextStyle(
        fontFamily = AppFontFamily,
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 28.sp
    ),
    titleMedium = TextStyle(
        fontFamily = AppFontFamily,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 24.sp
    ),
    titleSmall = TextStyle(
        fontFamily = AppFontFamily,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = AppFontFamily,
        fontSize = 16.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 24.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = AppFontFamily,
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = AppFontFamily,
        fontSize = 12.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontFamily = AppFontFamily,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = AppFontFamily,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 16.sp,
        letterSpacing = 0.05.em
    ),
    labelSmall = TextStyle(
        fontFamily = AppFontFamily,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 14.sp,
        letterSpacing = 0.04.em
    )
)

@Composable
fun ShroviaTheme(
    preset: ThemePreset = ThemePreset.MoonlitKingdom,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val shroviaColors = getThemeColors(preset)

    val colorScheme = if (shroviaColors.isLightTheme) {
        lightColorScheme(
            primary = shroviaColors.accentPrimary,
            secondary = shroviaColors.accentSecondary,
            tertiary = shroviaColors.accentTertiary,
            background = shroviaColors.bgBase,
            surface = shroviaColors.bgSurface,
            onPrimary = shroviaColors.onAccentPrimary,
            onSecondary = shroviaColors.onAccentSecondary,
            onTertiary = shroviaColors.onAccentSecondary,
            onBackground = shroviaColors.textPrimary,
            onSurface = shroviaColors.textPrimary,
            surfaceVariant = shroviaColors.bgCard,
            onSurfaceVariant = shroviaColors.textSecondary,
            outline = shroviaColors.borderColor
        )
    } else {
        darkColorScheme(
            primary = shroviaColors.accentPrimary,
            secondary = shroviaColors.accentSecondary,
            tertiary = shroviaColors.accentTertiary,
            background = shroviaColors.bgBase,
            surface = shroviaColors.bgSurface,
            onPrimary = shroviaColors.onAccentPrimary,
            onSecondary = shroviaColors.onAccentSecondary,
            onTertiary = shroviaColors.onAccentPrimary,
            onBackground = shroviaColors.textPrimary,
            onSurface = shroviaColors.textPrimary,
            surfaceVariant = shroviaColors.bgCard,
            onSurfaceVariant = shroviaColors.textSecondary,
            outline = shroviaColors.borderColor
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = shroviaColors.bgBase.toArgb()
            window.navigationBarColor = shroviaColors.bgBase.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = shroviaColors.isLightTheme
            WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = shroviaColors.isLightTheme
        }
    }

    CompositionLocalProvider(
        LocalShroviaColors provides shroviaColors
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            content = content
        )
    }
}

object ShroviaTheme {
    val colors: ShroviaColorScheme
        @Composable
        get() = LocalShroviaColors.current

    val spacing = ShroviaSpacing
    val shapes = ShroviaShapes
    val glass = ShroviaGlass
    val typography = ShroviaTypography
}