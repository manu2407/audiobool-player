package com.book.player.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ripple.rememberRipple
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.book.player.ui.theme.BookPlayerTheme

/**
 * Data holder for items displayed in a tactile segmented control row.
 */
data class SegmentItem<T>(
    val value: T,
    val label: String,
    val icon: ImageVector? = null
)

/**
 * Tactile Segmented Pill Row:
 * Uses the exact bespoke background material styling chosen for the Apple GlassBar:
 * - Solid porcelain / obsidian base tone (no blur overhead or visual translucency clutter)
 * - 1.25dp specular prism top-rim highlight border
 * - Inset physical channeled track
 * - Smooth spring-animated sliding active pill that glides and morphs dynamically across options
 */
@Composable
fun <T> TactileSegmentedPillRow(
    items: List<SegmentItem<T>>,
    selectedItem: T,
    onItemSelected: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val isLight = BookPlayerTheme.colors.isLightTheme
    val density = LocalDensity.current
    val scrollState = rememberScrollState()

    // Map storing calculated (offsetXDp, widthDp) for each item index
    val itemCoordinates = remember { mutableStateMapOf<Int, Pair<Dp, Dp>>() }

    val selectedIndex = items.indexOfFirst { it.value == selectedItem }.coerceAtLeast(0)
    val currentCoords = itemCoordinates[selectedIndex] ?: Pair(0.dp, 0.dp)

    // Fluid spring physics for the sliding pill
    val animatedOffset by animateDpAsState(
        targetValue = currentCoords.first,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "pillOffset"
    )
    val animatedWidth by animateDpAsState(
        targetValue = currentCoords.second,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "pillWidth"
    )

    val containerShape = RoundedCornerShape(BookPlayerTheme.shapes.pill)

    // Solid material styling matching the Apple GlassBar backing
    val containerBg = if (isLight) Color(0xFFFBF8F3) else BookPlayerTheme.colors.bgSurface
    val shadowAmbient = if (isLight) Color.Black.copy(alpha = 0.04f) else Color.Black.copy(alpha = 0.35f)
    val shadowSpot = if (isLight) Color.Black.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.55f)

    val specularBorder = BorderStroke(
        width = 1.25.dp,
        brush = Brush.verticalGradient(
            listOf(
                if (isLight) Color.White.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.22f),
                if (isLight) Color.Black.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.40f)
            )
        )
    )

    val noParentScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                return Offset.Zero
            }
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                // Consume all remaining horizontal deltas so the parent HorizontalPager never swipes between screens
                return Offset(x = available.x, y = 0f)
            }
        }
    }

    Surface(
        modifier = modifier
            .shadow(
                elevation = 3.dp,
                shape = containerShape,
                ambientColor = shadowAmbient,
                spotColor = shadowSpot
            )
            .nestedScroll(noParentScrollConnection),
        shape = containerShape,
        color = containerBg,
        border = specularBorder
    ) {
        // Inset channeled track with touch isolation
        Box(
            modifier = Modifier
                .background(
                    if (isLight) Color.Black.copy(alpha = 0.035f)
                    else Color.Black.copy(alpha = 0.28f)
                )
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, dragAmount ->
                        change.consume()
                        scrollState.dispatchRawDelta(-dragAmount)
                    }
                }
                .horizontalScroll(scrollState)
                .padding(3.dp)
        ) {
            val pillShape = RoundedCornerShape(BookPlayerTheme.shapes.pill)

            // 1. Sliding Glowing Active Pill
            if (animatedWidth > 0.dp) {
                Box(
                    modifier = Modifier
                        .offset(x = animatedOffset)
                        .width(animatedWidth)
                        .height(34.dp)
                        .shadow(
                            elevation = 3.dp,
                            shape = pillShape,
                            ambientColor = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.30f),
                            spotColor = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.45f)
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
                            width = 1.dp,
                            brush = Brush.verticalGradient(
                                listOf(
                                    BookPlayerTheme.colors.accentPrimary.copy(alpha = if (isLight) 0.65f else 0.75f),
                                    BookPlayerTheme.colors.accentPrimary.copy(alpha = if (isLight) 0.25f else 0.30f)
                                )
                            ),
                            shape = pillShape
                        )
                )
            }

            // 2. Clickable Options Row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items.forEachIndexed { index, item ->
                    val isSelected = item.value == selectedItem

                    val contentColor by animateColorAsState(
                        targetValue = if (isSelected) {
                            BookPlayerTheme.colors.accentPrimary
                        } else {
                            BookPlayerTheme.colors.textPrimary.copy(alpha = if (isLight) 0.70f else 0.75f)
                        },
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "segmentTextColor"
                    )

                    val iconScale by animateFloatAsState(
                        targetValue = if (isSelected) 1.10f else 1.0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        ),
                        label = "segmentIconScale"
                    )

                    Box(
                        modifier = Modifier
                            .height(34.dp)
                            .onGloballyPositioned { coordinates ->
                                val xDp = with(density) { coordinates.positionInParent().x.toDp() }
                                val widthDp = with(density) { coordinates.size.width.toDp() }
                                itemCoordinates[index] = Pair(xDp, widthDp)
                            }
                            .clip(pillShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = rememberRipple(bounded = true, radius = 24.dp),
                                onClick = { onItemSelected(item.value) }
                            )
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            if (item.icon != null) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(15.dp)
                                        .graphicsLayer(scaleX = iconScale, scaleY = iconScale),
                                    tint = contentColor
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.5.sp),
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                color = contentColor,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Tactile View Mode Toggle (Grid vs List):
 * A tactile 2-option segmented widget with an illuminated spring sliding pill.
 * Uses the exact solid material styling of the Apple GlassBar.
 */
@Composable
fun <M> TactileSegmentedToggle(
    firstOption: M,
    firstIcon: ImageVector,
    firstContentDescription: String,
    secondOption: M,
    secondIcon: ImageVector,
    secondContentDescription: String,
    selectedOption: M,
    onOptionSelected: (M) -> Unit,
    modifier: Modifier = Modifier
) {
    val isLight = BookPlayerTheme.colors.isLightTheme
    val isFirstSelected = selectedOption == firstOption
    val containerShape = RoundedCornerShape(12.dp)
    val pillShape = RoundedCornerShape(10.dp)

    val containerBg = if (isLight) Color(0xFFFBF8F3) else BookPlayerTheme.colors.bgSurface
    val shadowAmbient = if (isLight) Color.Black.copy(alpha = 0.04f) else Color.Black.copy(alpha = 0.35f)
    val shadowSpot = if (isLight) Color.Black.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.55f)

    val specularBorder = BorderStroke(
        width = 1.dp,
        brush = Brush.verticalGradient(
            listOf(
                if (isLight) Color.White.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.22f),
                if (isLight) Color.Black.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.40f)
            )
        )
    )

    Surface(
        modifier = modifier.shadow(
            elevation = 2.dp,
            shape = containerShape,
            ambientColor = shadowAmbient,
            spotColor = shadowSpot
        ),
        shape = containerShape,
        color = containerBg,
        border = specularBorder
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .background(
                    if (isLight) Color.Black.copy(alpha = 0.035f)
                    else Color.Black.copy(alpha = 0.28f)
                )
                .padding(3.dp)
                .height(32.dp)
                .width(68.dp)
        ) {
            val totalWidth = maxWidth
            val slotWidth = totalWidth / 2

            val targetOffset = if (isFirstSelected) 0.dp else slotWidth
            val animatedOffset by animateDpAsState(
                targetValue = targetOffset,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "togglePillOffset"
            )

            // Sliding Active Pill
            Box(
                modifier = Modifier
                    .offset(x = animatedOffset)
                    .width(slotWidth)
                    .fillMaxHeight()
                    .shadow(
                        elevation = 2.dp,
                        shape = pillShape,
                        ambientColor = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.30f),
                        spotColor = BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.45f)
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
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            listOf(
                                BookPlayerTheme.colors.accentPrimary.copy(alpha = if (isLight) 0.65f else 0.75f),
                                BookPlayerTheme.colors.accentPrimary.copy(alpha = if (isLight) 0.25f else 0.30f)
                            )
                        ),
                        shape = pillShape
                    )
            )

            // Two Clickable Slots
            Row(modifier = Modifier.fillMaxSize()) {
                // First Option
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(pillShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = rememberRipple(bounded = true, radius = 16.dp),
                            onClick = { onOptionSelected(firstOption) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    val iconScale by animateFloatAsState(
                        targetValue = if (isFirstSelected) 1.12f else 1.0f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                        label = "firstIconScale"
                    )
                    val iconColor by animateColorAsState(
                        targetValue = if (isFirstSelected) BookPlayerTheme.colors.accentPrimary
                        else BookPlayerTheme.colors.textPrimary.copy(alpha = if (isLight) 0.65f else 0.70f),
                        label = "firstIconColor"
                    )
                    Icon(
                        imageVector = firstIcon,
                        contentDescription = firstContentDescription,
                        modifier = Modifier
                            .size(17.dp)
                            .graphicsLayer(scaleX = iconScale, scaleY = iconScale),
                        tint = iconColor
                    )
                }

                // Second Option
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(pillShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = rememberRipple(bounded = true, radius = 16.dp),
                            onClick = { onOptionSelected(secondOption) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    val iconScale by animateFloatAsState(
                        targetValue = if (!isFirstSelected) 1.12f else 1.0f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                        label = "secondIconScale"
                    )
                    val iconColor by animateColorAsState(
                        targetValue = if (!isFirstSelected) BookPlayerTheme.colors.accentPrimary
                        else BookPlayerTheme.colors.textPrimary.copy(alpha = if (isLight) 0.65f else 0.70f),
                        label = "secondIconColor"
                    )
                    Icon(
                        imageVector = secondIcon,
                        contentDescription = secondContentDescription,
                        modifier = Modifier
                            .size(17.dp)
                            .graphicsLayer(scaleX = iconScale, scaleY = iconScale),
                        tint = iconColor
                    )
                }
            }
        }
    }
}

/**
 * Tactile Switch:
 * Replaces standard Material switches with a bespoke tactile sliding switch.
 * - Adopts the exact solid glass material background styling:
 *   - Solid porcelain (0xFFFBF8F3) / obsidian (bgSurface) base tone
 *   - 1.25dp specular prism highlight border
 *   - Inset recessed track channel
 *   - Smooth spring-animated sliding knob with tactile drop shadow and specular rim
 */
@Composable
fun TactileSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val isLight = BookPlayerTheme.colors.isLightTheme
    val trackWidth = 50.dp
    val trackHeight = 28.dp
    val knobSize = 22.dp
    val padding = 3.dp
    val maxOffset = trackWidth - knobSize - (padding * 2)

    val animatedKnobOffset by animateDpAsState(
        targetValue = if (checked) maxOffset else 0.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "switchKnobOffset"
    )

    val knobScale by animateFloatAsState(
        targetValue = if (checked) 1.05f else 1.0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "switchKnobScale"
    )

    val trackBgColor by animateColorAsState(
        targetValue = when {
            !enabled -> BookPlayerTheme.colors.bgSurface.copy(alpha = 0.5f)
            checked -> BookPlayerTheme.colors.accentPrimary
            isLight -> Color(0xFFECE7DE)
            else -> Color(0xFF1E2333)
        },
        label = "switchTrackBg"
    )

    val trackBorderBrush = if (checked) {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.45f),
                Color.White.copy(alpha = 0.10f)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                if (isLight) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.22f),
                if (isLight) Color(0xFFD6CEBF).copy(alpha = 0.55f) else Color.White.copy(alpha = 0.05f)
            )
        )
    }

    Box(
        modifier = modifier
            .size(width = trackWidth, height = trackHeight)
            .shadow(
                elevation = if (checked) 4.dp else 1.5.dp,
                shape = RoundedCornerShape(14.dp),
                ambientColor = if (checked) BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.2f),
                spotColor = if (checked) BookPlayerTheme.colors.accentPrimary.copy(alpha = 0.45f) else Color.Black.copy(alpha = 0.25f)
            )
            .clip(RoundedCornerShape(14.dp))
            .background(trackBgColor)
            .border(
                BorderStroke(1.25.dp, trackBorderBrush),
                RoundedCornerShape(14.dp)
            )
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onCheckedChange(!checked) }
            )
            .padding(padding),
        contentAlignment = Alignment.CenterStart
    ) {
        // Sliding knob
        Box(
            modifier = Modifier
                .offset(x = animatedKnobOffset)
                .size(knobSize)
                .graphicsLayer(scaleX = knobScale, scaleY = knobScale)
                .shadow(
                    elevation = 3.dp,
                    shape = RoundedCornerShape(11.dp),
                    ambientColor = Color.Black.copy(alpha = 0.25f),
                    spotColor = Color.Black.copy(alpha = 0.35f)
                )
                .clip(RoundedCornerShape(11.dp))
                .background(
                    if (checked) {
                        Color.White
                    } else {
                        if (isLight) Color(0xFFFCFAF7) else Color(0xFFD6DBE8)
                    }
                )
                .border(
                    BorderStroke(
                        0.75.dp,
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.9f),
                                Color.White.copy(alpha = 0.3f)
                            )
                        )
                    ),
                    RoundedCornerShape(11.dp)
                )
        )
    }
}

/**
 * Tactile Badge:
 * Shared glass-material pill badge for active values, Pro indicators, and status tags.
 */
@Composable
fun TactileBadge(
    text: String,
    modifier: Modifier = Modifier,
    isAccent: Boolean = true,
    isSuccess: Boolean = false
) {
    val isLight = BookPlayerTheme.colors.isLightTheme
    val tintColor = when {
        isSuccess -> BookPlayerTheme.colors.statusSuccess
        isAccent -> BookPlayerTheme.colors.accentPrimary
        else -> BookPlayerTheme.colors.textPrimary
    }

    val baseBg = when {
        isSuccess -> BookPlayerTheme.colors.statusSuccess.copy(alpha = if (isLight) 0.14f else 0.20f)
        isAccent -> BookPlayerTheme.colors.accentPrimary.copy(alpha = if (isLight) 0.12f else 0.18f)
        isLight -> Color(0xFFFBF8F3)
        else -> BookPlayerTheme.colors.bgSurface
    }

    val borderBrush = Brush.verticalGradient(
        colors = listOf(
            tintColor.copy(alpha = 0.55f),
            tintColor.copy(alpha = 0.18f)
        )
    )

    Surface(
        modifier = modifier
            .shadow(
                elevation = 2.dp,
                shape = RoundedCornerShape(50),
                ambientColor = tintColor.copy(alpha = 0.18f),
                spotColor = tintColor.copy(alpha = 0.25f)
            ),
        shape = RoundedCornerShape(50),
        color = baseBg,
        border = BorderStroke(1.25.dp, borderBrush)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                letterSpacing = 0.4.sp
            ),
            color = tintColor,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}
