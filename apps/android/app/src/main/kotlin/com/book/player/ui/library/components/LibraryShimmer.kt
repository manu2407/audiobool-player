package com.book.player.ui.library.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.book.player.ui.library.LibraryViewMode
import com.book.player.ui.theme.BookPlayerTheme

/**
 * Loading placeholder shown INSTEAD of grid/list content while the first
 * listing is in flight or a scan runs against an empty library. Pulsing boxes
 * via infiniteTransition — no new dependencies. Never rendered over existing
 * content (the caller gates on `isLoading && books.isEmpty()`).
 */
@Composable
fun LibraryShimmer(
    viewMode: LibraryViewMode,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "library_shimmer")
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shimmer_alpha"
    )

    if (viewMode == LibraryViewMode.Grid) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 160.dp),
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.medium),
            verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.xlarge),
            userScrollEnabled = false
        ) {
            items(6) {
                ShimmerGridCard(alpha = pulse)
            }
        }
    } else {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(BookPlayerTheme.spacing.medium),
            userScrollEnabled = false
        ) {
            items(6) {
                ShimmerListRow(alpha = pulse)
            }
        }
    }
}

@Composable
private fun ShimmerGridCard(alpha: Float) {
    Column(modifier = Modifier.alpha(alpha)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(BookPlayerTheme.shapes.small))
                .background(BookPlayerTheme.colors.bgCard)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth(0.8f)
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(BookPlayerTheme.colors.bgCard)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth(0.55f)
                .height(10.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(BookPlayerTheme.colors.bgCard)
        )
    }
}

@Composable
private fun ShimmerListRow(alpha: Float) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(alpha)
            .clip(RoundedCornerShape(BookPlayerTheme.shapes.medium))
            .background(BookPlayerTheme.colors.bgCard)
            .padding(BookPlayerTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(BookPlayerTheme.shapes.small))
                .background(BookPlayerTheme.colors.bgElevated)
        )
        Spacer(modifier = Modifier.width(BookPlayerTheme.spacing.medium))
        Column(modifier = Modifier.weight(1f)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.7f)
                    .height(14.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(BookPlayerTheme.colors.bgElevated)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.45f)
                    .height(10.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(BookPlayerTheme.colors.bgElevated)
            )
        }
    }
}
