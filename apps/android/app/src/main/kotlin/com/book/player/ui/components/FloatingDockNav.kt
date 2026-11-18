package com.book.player.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.book.player.ui.theme.BookPlayerTheme
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeChild

data class DockDestination(
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector
)

@Composable
fun FloatingDockNav(
    selectedIndex: Int,
    onDestinationSelected: (Int) -> Unit,
    destinations: List<DockDestination>,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null
) {
    val isLight = BookPlayerTheme.colors.isLightTheme
    val glassShape = RoundedCornerShape(BookPlayerTheme.shapes.pill)
    val specularBorder = androidx.compose.foundation.BorderStroke(
        width = 1.25.dp,
        brush = Brush.verticalGradient(
            colors = listOf(
                if (isLight) Color.White.copy(alpha = 0.95f) else Color.White.copy(alpha = 0.42f),
                if (isLight) Color.White.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.14f),
                if (isLight) Color(0xFFD4C8B8).copy(alpha = 0.30f) else Color.White.copy(alpha = 0.05f)
            )
        )
    )
    val frosted = hazeState?.let {
        Modifier.hazeChild(
            state = it,
            shape = glassShape,
            tint = if (isLight) Color.White.copy(alpha = 0.25f) else BookPlayerTheme.colors.bgSurface.copy(alpha = 0.35f)
        )
    } ?: Modifier
    Surface(
        modifier = modifier
            .shadow(
                elevation = 20.dp,
                shape = glassShape,
                ambientColor = Color.Black.copy(alpha = if (isLight) 0.10f else 0.42f),
                spotColor = Color.Black.copy(alpha = if (isLight) 0.16f else 0.55f)
            )
            .clip(glassShape)
            .then(frosted),
        color = if (isLight) {
            Color(0xFFFBF8F3).copy(alpha = 0.89f)
        } else {
            BookPlayerTheme.colors.bgSurface.copy(alpha = 0.86f)
        },
        border = specularBorder
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(horizontal = BookPlayerTheme.spacing.small),
            contentAlignment = Alignment.CenterStart
        ) {
            val totalWidth = maxWidth
            val tabCount = destinations.size.coerceAtLeast(1)
            val tabWidth = totalWidth / tabCount

            val targetIndex = selectedIndex.coerceIn(0, (destinations.size - 1).coerceAtLeast(0))
            val animatedPosition by animateFloatAsState(
                targetValue = targetIndex.toFloat(),
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "floatingDockPill"
            )

            val pillShape = RoundedCornerShape(BookPlayerTheme.shapes.pill)
            val pillOffset = tabWidth * animatedPosition

            // Sliding Active Pill
            Box(
                modifier = Modifier
                    .offset(x = pillOffset)
                    .width(tabWidth)
                    .fillMaxHeight()
                    .padding(horizontal = 4.dp, vertical = 6.dp)
                    .shadow(
                        elevation = 4.dp,
                        shape = pillShape,
                        ambientColor = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.35f),
                        spotColor = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.50f)
                    )
                    .clip(pillShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                BookPlayerTheme.colors.accentPrimary.copy(alpha = if (isLight) 0.22f else 0.32f),
                                BookPlayerTheme.colors.accentPrimary.copy(alpha = if (isLight) 0.12f else 0.18f)
                            )
                        )
                    )
                    .border(
                        width = 1.25.dp,
                        brush = Brush.verticalGradient(
                            listOf(
                                BookPlayerTheme.colors.accentPrimary.copy(alpha = if (isLight) 0.70f else 0.80f),
                                BookPlayerTheme.colors.accentPrimary.copy(alpha = if (isLight) 0.30f else 0.35f)
                            )
                        ),
                        shape = pillShape
                    )
            )

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                destinations.forEachIndexed { index, destination ->
                    val isSelected = index == selectedIndex
                    DockTab(
                        destination = destination,
                        isSelected = isSelected,
                        onClick = { onDestinationSelected(index) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun DockTab(
    destination: DockDestination,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isLight = BookPlayerTheme.colors.isLightTheme
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.textPrimary.copy(alpha = if (isLight) 0.70f else 0.75f),
        label = "content"
    )

    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(BookPlayerTheme.shapes.pill))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = if (isSelected) destination.selectedIcon else destination.icon,
                contentDescription = destination.label,
                modifier = Modifier.size(20.dp),
                tint = contentColor
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = destination.label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}