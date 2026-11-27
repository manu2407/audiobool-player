package com.shrovia.player.ui.player.fluid

import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import com.shrovia.player.ui.components.VoicePoweredOrb
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

/**
 * Ambient backdrop driven by a single frame loop that honors the engine's
 * FPS policy (spec #22/#23): ~30 Hz while playing, ~8 Hz during the brief
 * post-pause grace window, then completely frozen — zero recomposition,
 * redraw or wakeups until playback resumes.
 */
@Composable
fun AmbientFluidBackdrop(
    engine: AmbientEngine,
    palette: FluidPalette,
    coverCenterX: Float,
    coverCenterY: Float,
    coverRadiusW: Float,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        val scale = try {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        } catch (_: Exception) { 1f }
        engine.motionScale = if (scale == 0f) 0.35f else 1f
    }

    var driftX by remember { mutableFloatStateOf(-18f) }
    var driftY by remember { mutableFloatStateOf(-12f) }
    var breath by remember { mutableFloatStateOf(0.92f) }
    var rot by remember { mutableFloatStateOf(0f) }

    // Sole animation source. Replaces four infinite transitions that used to run
    // at display refresh rate even while paused.
    LaunchedEffect(engine) {
        var animT = 0f
        var lastNs = 0L
        while (true) {
            val fps = engine.targetFps()
            if (fps <= 0) {
                delay(250)
                lastNs = 0L
                continue
            }
            val now = withFrameNanos { it }
            val dt = if (lastNs == 0L) 0f else ((now - lastNs) / 1_000_000_000f).coerceIn(0f, 0.2f)
            lastNs = now
            engine.tick(dt)
            animT += dt

            driftX = -18f + 36f * tri01(animT / 8.4f)
            driftY = -12f + 26f * tri01(animT / 7.6f)
            breath = 0.92f + 0.18f * tri01(animT / 6.8f)
            rot = (animT / 22f * 360f) % 360f

            delay(1000 / fps.toLong().coerceAtLeast(1))
        }
    }

    val energy = engine.energyF()
    val bass = engine.bassF()

    val bg = Color(palette.bgR, palette.bgG, palette.bgB, 1f)
    val ac1 = Color(palette.ac1R, palette.ac1G, palette.ac1B, 1f)   // primary accent
    val ac2 = Color(palette.ac2R, palette.ac2G, palette.ac2B, 1f)   // secondary accent
    val mid = Color(palette.midR, palette.midG, palette.midB, 1f)
    val isLight = (0.2126f * palette.bgR + 0.7152f * palette.bgG + 0.0722f * palette.bgB) > 0.45f
    val density = LocalDensity.current.density

    Box(modifier = modifier.fillMaxSize().background(bg)) {
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(640.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            ac1.copy(alpha = if (isLight) 0.16f + energy * 0.05f else 0.52f + energy * 0.10f),
                            mid.copy(alpha = if (isLight) 0.10f else 0.30f),
                            Color.Transparent
                        )
                    )
                )
        )
        // Voice-Powered Orb directly behind the book cover artwork
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val orbSize = (maxHeight * 0.46f * breath).coerceIn(300.dp, 440.dp)
            val orbCenterX = maxWidth * coverCenterX
            val orbCenterY = maxHeight * coverCenterY

            Box(
                modifier = Modifier
                    .size(orbSize)
                    .offset(
                        x = orbCenterX - orbSize / 2 + (driftX * 0.35f).dp,
                        y = orbCenterY - orbSize / 2 + (driftY * 0.35f).dp
                    )
            ) {
                VoicePoweredOrb(
                    modifier = Modifier.fillMaxSize(),
                    primaryColor = ac1,
                    secondaryColor = ac2,
                    coreColor = mid.copy(alpha = 0.85f),
                    hue = 0f,
                    enableVoiceControl = true,
                    audioLevel = energy,
                    voiceSensitivity = 1.6f,
                    maxRotationSpeed = 1.4f,
                    maxHoverIntensity = 0.85f
                )
            }
        }
    }
}

/** 0→1→0 triangle wave over one normalized cycle, eased for organic drift. */
private fun tri01(x: Float): Float {
    val t = x % 1f
    val v = if (t < 0.5f) t * 2f else 2f - t * 2f
    return v * v * (3f - 2f * v)
}
