package com.book.player.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.book.player.ui.theme.BookPlayerTheme

/**
 * Physical card container using the solid material styling chosen for the glass:
 * - Porcelain / obsidian solid base tone
 * - Specular gradient top-rim border
 * - Soft physical drop shadow
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(BookPlayerTheme.shapes.card),
    color: Color? = null,
    border: BorderStroke? = null,
    shadowElevation: Dp = 2.dp,
    content: @Composable () -> Unit
) {
    val isLight = BookPlayerTheme.colors.isLightTheme
    val cardColor = color ?: if (isLight) Color(0xFFFBF8F3) else BookPlayerTheme.colors.bgSurface
    val cardBorder = border ?: BorderStroke(
        width = 1.dp,
        brush = Brush.verticalGradient(
            listOf(
                if (isLight) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.20f),
                if (isLight) Color.Black.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.35f)
            )
        )
    )

    val shadowAmbient = if (isLight) Color.Black.copy(alpha = 0.04f) else Color.Black.copy(alpha = 0.35f)
    val shadowSpot = if (isLight) Color.Black.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.55f)

    val interactionSource = remember { MutableInteractionSource() }
    val clickModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick
        )
    } else {
        Modifier
    }

    Surface(
        modifier = modifier
            .shadow(
                elevation = shadowElevation,
                shape = shape,
                ambientColor = shadowAmbient,
                spotColor = shadowSpot
            )
            .then(clickModifier),
        color = cardColor,
        shape = shape,
        border = cardBorder,
        content = { content() }
    )
}