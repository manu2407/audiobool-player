package com.book.player.ui.player.fluid

import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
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
    val ac1 = Color(palette.ac1R, palette.ac1G, palette.ac1B, 1f)   // primary cyan
    val ac2 = Color(palette.ac2R, palette.ac2G, palette.ac2B, 1f)   // secondary gold
    val mid = Color(palette.midR, palette.midG, palette.midB, 1f)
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
                            ac1.copy(alpha = 0.52f + energy * 0.10f),
                            mid.copy(alpha = 0.30f),
                            Color.Transparent
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(x = (driftX * 0.6f).dp, y = (82f + driftY).dp)
                .size((580f * breath).dp, (480f * breath).dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(ac1.copy(alpha = 0.64f + bass * 0.12f), Color.Transparent),
                        radius = 580f
                    )
                )
        )
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .offset(x = (-driftX * 0.7f).dp, y = (-20f - driftY * 0.5f).dp)
                .size((460f * breath).dp, (380f * breath).dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(mid.copy(alpha = 0.56f), Color.Transparent),
                        radius = 460f
                    )
                )
        )
        // Rotational line structure — alternating primary (cyan) & secondary (gold)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = coverCenterX * size.width
            val cy = coverCenterY * size.height
            val baseR = coverRadiusW * size.width * 0.62f
            val count = 28
            val step = 360f / count
            for (i in 0 until count) {
                val baseAngle = i * step + rot
                val wobble = sin(Math.toRadians((baseAngle + breath * 40f).toDouble())).toFloat() * 6f * (0.7f + bass * 0.6f)
                val angle = Math.toRadians((baseAngle + wobble).toDouble())
                val len = 110f * breath + 28f * sin(Math.toRadians((i * 18f + engine.time * 38f).toDouble())).toFloat() + bass * 24f
                val r0 = baseR + 8f
                val r1 = r0 + len
                val x0 = cx + cos(angle).toFloat() * r0
                val y0 = cy + sin(angle).toFloat() * r0
                val x1 = cx + cos(angle).toFloat() * r1
                val y1 = cy + sin(angle).toFloat() * r1
                val alpha = 0.38f + 0.14f * sin(Math.toRadians((i * 25f).toDouble())).toFloat().let { (it + 1f) * 0.5f } + energy * 0.12f
                val col = if (i % 2 == 0) ac1.copy(alpha = alpha.coerceIn(0f, 0.62f)) else ac2.copy(alpha = alpha.coerceIn(0f, 0.54f))
                drawLine(
                    color = col,
                    start = Offset(x0, y0),
                    end = Offset(x1, y1),
                    strokeWidth = (2.2f + if (i % 4 == 0) 1.0f else 0f) * density,
                    cap = StrokeCap.Round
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
