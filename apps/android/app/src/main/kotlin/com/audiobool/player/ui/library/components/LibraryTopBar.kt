package com.audiobool.player.ui.library.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.audiobool.player.ui.library.LibraryCategory
import com.audiobool.player.ui.library.LibraryViewMode
import com.audiobool.player.ui.library.SortOption
import com.audiobool.player.ui.theme.AudioboolTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryTopBar(
    searchQuery: String,
    onSearchQueryChanged: (String) -> Unit,
    currentSort: SortOption,
    onSortOptionChanged: (SortOption) -> Unit,
    currentViewMode: LibraryViewMode,
    onViewModeChanged: (LibraryViewMode) -> Unit,
    onFolderClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(AudioboolTheme.colors.bgBase)
            .padding(top = AudioboolTheme.spacing.medium)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AudioboolTheme.spacing.large),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextField(
                value = searchQuery,
                onValueChange = onSearchQueryChanged,
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp),
                placeholder = { Text("Search your books...", color = AudioboolTheme.colors.textMuted) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = AudioboolTheme.colors.textMuted) },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = AudioboolTheme.colors.bgSurface,
                    unfocusedContainerColor = AudioboolTheme.colors.bgSurface,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = AudioboolTheme.colors.accentPrimary,
                    focusedTextColor = AudioboolTheme.colors.textPrimary,
                    unfocusedTextColor = AudioboolTheme.colors.textPrimary
                ),
                shape = RoundedCornerShape(AudioboolTheme.shapes.medium),
                singleLine = true
            )
            
            Spacer(modifier = Modifier.width(AudioboolTheme.spacing.small))
            
            IconButton(
                onClick = onFolderClick,
                modifier = Modifier
                    .size(52.dp)
                    .background(AudioboolTheme.colors.bgSurface, RoundedCornerShape(AudioboolTheme.shapes.medium))
            ) {
                Icon(Icons.Default.Folder, contentDescription = "Select Folder", tint = AudioboolTheme.colors.textPrimary)
            }
        }
        
        Spacer(modifier = Modifier.height(AudioboolTheme.spacing.medium))
        
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AudioboolTheme.spacing.large),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Sort and View Mode Selectors
            Row {
                SortMenu(currentSort, onSortOptionChanged)
                Spacer(modifier = Modifier.width(AudioboolTheme.spacing.small))
                ViewModeToggle(currentViewMode, onViewModeChanged)
            }
        }
    }
}

@Composable
private fun SortMenu(
    currentSort: SortOption,
    onSortOptionChanged: (SortOption) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    
    Box {
        Surface(
            modifier = Modifier
                .clip(RoundedCornerShape(AudioboolTheme.shapes.small))
                .clickable { expanded = true },
            color = AudioboolTheme.colors.bgSurface
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Sort, contentDescription = null, modifier = Modifier.size(16.dp), tint = AudioboolTheme.colors.accentPrimary)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when(currentSort) {
                        SortOption.RecentlyAdded -> "Recently Added"
                        SortOption.Title -> "Title"
                        SortOption.Author -> "Author"
                        SortOption.Duration -> "Duration"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = AudioboolTheme.colors.textPrimary
                )
            }
        }
        
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(AudioboolTheme.colors.bgElevated)
        ) {
            SortOption.values().forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.name.replace("([a-z])([A-Z])".toRegex(), "$1 $2")) },
                    onClick = {
                        onSortOptionChanged(option)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun ViewModeToggle(
    currentMode: LibraryViewMode,
    onViewModeChanged: (LibraryViewMode) -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(AudioboolTheme.shapes.small))
            .background(AudioboolTheme.colors.bgSurface)
            .padding(4.dp)
    ) {
        ViewModeIcon(LibraryViewMode.Grid, Icons.Default.GridView, currentMode == LibraryViewMode.Grid) { onViewModeChanged(LibraryViewMode.Grid) }
        ViewModeIcon(LibraryViewMode.List, Icons.Default.List, currentMode == LibraryViewMode.List) { onViewModeChanged(LibraryViewMode.List) }
        ViewModeIcon(LibraryViewMode.Compact, Icons.Default.ViewStream, currentMode == LibraryViewMode.Compact) { onViewModeChanged(LibraryViewMode.Compact) }
    }
}

@Composable
private fun ViewModeIcon(
    mode: LibraryViewMode,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: bool,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(32.dp)
            .background(
                if (selected) AudioboolTheme.colors.accentPrimary.copy(alpha = 0.2f) else Color.Transparent,
                RoundedCornerShape(4.dp)
            )
    ) {
        Icon(
            imageVector = icon,
            contentDescription = mode.name,
            modifier = Modifier.size(18.dp),
            tint = if (selected) AudioboolTheme.colors.accentPrimary else AudioboolTheme.colors.textMuted
        )
    }
}

@Composable
fun CategoryFilters(
    currentCategory: LibraryCategory,
    onCategoryChanged: (LibraryCategory) -> Unit
) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = AudioboolTheme.spacing.medium),
        contentPadding = PaddingValues(horizontal = AudioboolTheme.spacing.large),
        horizontalArrangement = Arrangement.spacedBy(AudioboolTheme.spacing.small)
    ) {
        items(LibraryCategory.values()) { category ->
            val selected = category == currentCategory
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(AudioboolTheme.shapes.pill))
                    .clickable { onCategoryChanged(category) },
                color = if (selected) AudioboolTheme.colors.accentPrimary else AudioboolTheme.colors.bgSurface,
                border = if (selected) null else BorderStroke(1.dp, AudioboolTheme.colors.bgElevated)
            ) {
                Text(
                    text = category.name.replace("([a-z])([A-Z])".toRegex(), "$1 $2"),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) Color.White else AudioboolTheme.colors.textSecondary
                )
            }
        }
    }
}
