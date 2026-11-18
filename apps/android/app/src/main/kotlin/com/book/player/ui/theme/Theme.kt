package com.book.player.ui.theme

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
import com.book.player.R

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

object BookPlayerTypography {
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
fun BookPlayerTheme(
    preset: ThemePreset = ThemePreset.MoonlitKingdom,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val bookPlayerColors = getThemeColors(preset)

    val colorScheme = if (bookPlayerColors.isLightTheme) {
        lightColorScheme(
            primary = bookPlayerColors.accentPrimary,
            secondary = bookPlayerColors.accentSecondary,
            tertiary = bookPlayerColors.accentTertiary,
            background = bookPlayerColors.bgBase,
            surface = bookPlayerColors.bgSurface,
            onPrimary = bookPlayerColors.onAccentPrimary,
            onSecondary = bookPlayerColors.onAccentSecondary,
            onTertiary = bookPlayerColors.onAccentSecondary,
            onBackground = bookPlayerColors.textPrimary,
            onSurface = bookPlayerColors.textPrimary,
            surfaceVariant = bookPlayerColors.bgCard,
            onSurfaceVariant = bookPlayerColors.textSecondary,
            outline = bookPlayerColors.borderColor
        )
    } else {
        darkColorScheme(
            primary = bookPlayerColors.accentPrimary,
            secondary = bookPlayerColors.accentSecondary,
            tertiary = bookPlayerColors.accentTertiary,
            background = bookPlayerColors.bgBase,
            surface = bookPlayerColors.bgSurface,
            onPrimary = bookPlayerColors.onAccentPrimary,
            onSecondary = bookPlayerColors.onAccentSecondary,
            onTertiary = bookPlayerColors.onAccentPrimary,
            onBackground = bookPlayerColors.textPrimary,
            onSurface = bookPlayerColors.textPrimary,
            surfaceVariant = bookPlayerColors.bgCard,
            onSurfaceVariant = bookPlayerColors.textSecondary,
            outline = bookPlayerColors.borderColor
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = bookPlayerColors.bgBase.toArgb()
            window.navigationBarColor = bookPlayerColors.bgBase.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = bookPlayerColors.isLightTheme
            WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = bookPlayerColors.isLightTheme
        }
    }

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
    val glass = BookPlayerGlass
    val typography = BookPlayerTypography
}