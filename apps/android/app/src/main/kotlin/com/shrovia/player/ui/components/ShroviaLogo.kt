package com.shrovia.player.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shrovia.player.R

/**
 * Shared internal Shrovia brand emblem rendered from the squircle artwork
 * (`shrovia_brand_logo.png`) without an opaque outer frame.
 */
@Composable
fun ShroviaLogo(
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    cornerRadius: Dp = (size.value * 0.24f).dp,
    contentDescription: String? = "Shrovia logo"
) {
    Image(
        painter = painterResource(id = R.drawable.shrovia_brand_logo),
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
    )
}
