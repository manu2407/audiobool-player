package com.shrovia.player.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.shrovia.player.ui.theme.ShroviaTheme

@Composable
fun ShroviaBackground(
    modifier: Modifier = Modifier,
    heroGlow: Color? = null,
    content: @Composable () -> Unit
) {
    Surface(
        color = ShroviaTheme.colors.bgBase,
        modifier = modifier.fillMaxSize(),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (heroGlow != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                radius = 1400f,
                                colors = listOf(
                                    heroGlow.copy(alpha = 0.14f),
                                    Color.Transparent
                                )
                            )
                        )
                )
            }
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                content()
            }
        }
    }
}