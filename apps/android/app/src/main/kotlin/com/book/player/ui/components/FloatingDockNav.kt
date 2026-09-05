package com.book.player.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.book.player.ui.theme.BookPlayerTheme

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
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .shadow(20.dp, RoundedCornerShape(BookPlayerTheme.shapes.pill), ambientColor = BookPlayerTheme.colors.shadowColor)
            .clip(RoundedCornerShape(BookPlayerTheme.shapes.pill)),
        color = BookPlayerTheme.colors.bgGlass,
        border = BorderStroke(1.dp, BookPlayerTheme.colors.borderColor)
    ) {
        Row(
            modifier = Modifier
                .height(66.dp)
                .padding(horizontal = BookPlayerTheme.spacing.xsmall),
            verticalAlignment = Alignment.CenterVertically
        ) {
            destinations.forEachIndexed { index, destination ->
                val isSelected = index == selectedIndex
                DockTab(
                    destination = destination,
                    isSelected = isSelected,
                    onClick = { onDestinationSelected(index) }
                )
            }
        }
    }
}

@Composable
private fun DockTab(
    destination: DockDestination,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val pillColor by animateColorAsState(
        targetValue = if (isSelected) BookPlayerTheme.colors.accentSecondary.copy(alpha = 0.22f) else Color.Transparent,
        label = "pill"
    )
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) BookPlayerTheme.colors.accentPrimary else BookPlayerTheme.colors.textSecondary,
        label = "content"
    )

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(BookPlayerTheme.shapes.pill))
            .clickable(onClick = onClick)
            .background(pillColor)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = if (isSelected) destination.selectedIcon else destination.icon,
            contentDescription = destination.label,
            modifier = Modifier.size(20.dp),
            tint = contentColor
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = destination.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            color = contentColor,
            maxLines = 1
        )
    }
}