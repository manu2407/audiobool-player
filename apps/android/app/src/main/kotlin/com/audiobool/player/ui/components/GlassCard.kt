package com.audiobool.player.ui.components

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.audiobool.player.ui.theme.AudioboolTheme

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val glassColor = AudioboolTheme.colors.bgGlass
    val borderColor = Color.White.copy(alpha = 0.08f)
    
    Surface(
        modifier = modifier,
        color = glassColor,
        shape = RoundedCornerShape(AudioboolTheme.shapes.card),
        border = BorderStroke(1.dp, borderColor)
    ) {
        // Blur is only supported on Android 12+ (API 31+)
        val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Modifier.blur(20.dp)
        } else {
            Modifier
        }
        
        // Note: Actual Blur in Compose on older versions is tricky.
        // Usually, we just use the semi-transparent color as a fallback.
        content()
    }
}
