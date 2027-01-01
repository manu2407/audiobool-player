package com.shrovia.player.ui.theme

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Shared spring physics and reduced-motion utilities so every press across
 * the player and dock feels like the same physical glass material.
 */
object ShroviaSprings {
    /** Silky, cushioned sink on finger-down. */
    val PressDown: SpringSpec<Float> = spring(
        dampingRatio = 0.90f,
        stiffness = 500f
    )

    /** Smooth, weighty spring-back on finger-up. */
    val SpongeRebound: SpringSpec<Float> = spring(
        dampingRatio = 0.72f,
        stiffness = 280f
    )

    /** Creamy, liquid glide for the bottom tab capsule (float progress). */
    val LiquidSlide: SpringSpec<Float> = spring(
        dampingRatio = 0.84f,
        stiffness = 320f
    )

    /** Creamy, liquid glide for the bottom tab capsule (Dp offset). */
    val LiquidSlideDp: SpringSpec<Dp> = spring(
        dampingRatio = 0.84f,
        stiffness = 320f
    )
}

@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        } catch (_: Exception) {
            false
        }
    }
}

/**
 * Hardware-aware haptics helper wrapping View.performHapticFeedback and
 * API 30+ VibrationEffect.Composition primitives.
 */
class ShroviaHaptics(
    private val view: View,
    private val vibrator: Vibrator?,
    private val scope: CoroutineScope? = null,
    var enabled: Boolean = true
) {
    private val supportsLowTick: Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && vibrator != null) {
        try {
            vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
        } catch (_: Exception) {
            false
        }
    } else {
        false
    }

    private val supportsThud: Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && vibrator != null) {
        try {
            vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_THUD)
        } catch (_: Exception) {
            false
        }
    } else {
        false
    }

    fun lightTick() {
        if (!enabled) return
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    fun softPush() {
        if (!enabled) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsLowTick && vibrator != null) {
            try {
                val effect = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.45f)
                    .compose()
                vibrator.vibrate(effect)
                return
            } catch (_: Exception) {
                // Fall through to View haptic feedback
            }
        }
        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
    }

    fun firmConfirm() {
        if (!enabled) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && supportsThud && vibrator != null) {
            try {
                val effect = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.7f)
                    .compose()
                vibrator.vibrate(effect)
                return
            } catch (_: Exception) {
                // Fall through
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
    }

    fun lockedReject() {
        if (!enabled) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            view.performHapticFeedback(HapticFeedbackConstants.REJECT)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            scope?.launch {
                delay(55)
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
        }
    }
}

@Composable
fun rememberShroviaHaptics(
    scope: CoroutineScope? = null,
    enabled: Boolean = true
): ShroviaHaptics {
    val view = LocalView.current
    val context = LocalContext.current
    val vibrator = remember(context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }
    return remember(view, vibrator, scope, enabled) {
        ShroviaHaptics(view = view, vibrator = vibrator, scope = scope, enabled = enabled)
    }
}

/**
 * Reusable 120fps-friendly frosted glass pill modifier:
 * translucent dark-tinted fill (shifting to a soft teal tint when active)
 * plus a 1.dp vertical specular gradient border.
 */
fun Modifier.frostedGlassPill(
    shape: Shape = RoundedCornerShape(50),
    active: Boolean = false
): Modifier = composed {
    val teal = ShroviaTheme.colors.accentSecondary
    val fillBrush = if (active) {
        Brush.verticalGradient(
            listOf(
                teal.copy(alpha = 0.28f),
                ShroviaTheme.colors.bgSurface.copy(alpha = 0.62f)
            )
        )
    } else {
        Brush.verticalGradient(
            listOf(
                ShroviaTheme.colors.bgSurface.copy(alpha = 0.55f),
                ShroviaTheme.colors.bgBase.copy(alpha = 0.55f)
            )
        )
    }
    val borderBrush = if (active) {
        Brush.verticalGradient(
            listOf(
                teal.copy(alpha = 0.72f),
                Color.White.copy(alpha = 0.14f),
                teal.copy(alpha = 0.34f)
            )
        )
    } else {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.28f),
                Color.White.copy(alpha = 0.04f),
                Color.White.copy(alpha = 0.14f)
            )
        )
    }
    this
        .clip(shape)
        .background(brush = fillBrush, shape = shape)
        .border(width = 1.dp, brush = borderBrush, shape = shape)
}
