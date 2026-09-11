package com.book.player.ui.library.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.book.player.ui.theme.BookPlayerTheme
import kotlin.math.roundToInt

/**
 * Minimal pull-to-refresh wrapper with zero new dependencies.
 *
 * The pinned compose BOM (2023.10.01, material3 ~1.1) has no PullToRefreshBox,
 * so this tracks overscroll at the top of nested-scrolling content with a
 * [NestedScrollConnection]: unconsumed downward drag accumulates an indicator
 * offset, upward drag shrinks it, and releasing past the threshold fires
 * [onRefresh]. The spinner also mirrors [isRefreshing] (scan in progress), so
 * the gesture and the existing scan-progress banner never disagree.
 *
 * The connection never consumes scroll itself — inner lists keep their
 * fling/scroll behavior untouched.
 */
@Composable
fun LibraryPullToRefresh(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    var overscrollPx by remember { mutableStateOf(0f) }
    val thresholdPx = 180f
    val maxPx = 320f

    val connection = remember(onRefresh) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source == NestedScrollSource.Drag && available.y > 0f) {
                    overscrollPx = (overscrollPx + available.y).coerceIn(0f, maxPx)
                }
                return Offset.Zero
            }

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.Drag && available.y < 0f && overscrollPx > 0f) {
                    val shrink = minOf(-available.y, overscrollPx)
                    overscrollPx -= shrink
                    return Offset(0f, -shrink)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (overscrollPx > thresholdPx) {
                    onRefresh()
                }
                overscrollPx = 0f
                return Velocity.Zero
            }
        }
    }

    Box(modifier = modifier.nestedScroll(connection)) {
        content()
        if (overscrollPx > 1f || isRefreshing) {
            CircularProgressIndicator(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset { IntOffset(0, (overscrollPx * 0.5f).roundToInt()) }
                    .size(32.dp),
                color = BookPlayerTheme.colors.accentPrimary,
                trackColor = BookPlayerTheme.colors.bgCard,
                strokeWidth = 3.dp
            )
        }
    }
}
