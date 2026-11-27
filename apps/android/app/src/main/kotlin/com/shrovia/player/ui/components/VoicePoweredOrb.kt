package com.shrovia.player.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Kotlin Jetpack Compose port of the VoicePoweredOrb component.
 *
 * Uses hardware-accelerated Android Graphics Shading Language (AGSL) RuntimeShader
 * on Android 13+ (API 33+) with a high-performance procedural Canvas fallback
 * for older API levels or systems without AGSL support.
 *
 * Dynamically colors itself using the book cover's dominant and secondary palette
 * ([primaryColor], [secondaryColor], [coreColor]), and responds to narration energy,
 * voice level, rotation, and hover distortion.
 */
@Composable
fun VoicePoweredOrb(
    modifier: Modifier = Modifier,
    primaryColor: Color = Color(0xFF9C43FE),
    secondaryColor: Color = Color(0xFF4CC2E9),
    coreColor: Color = Color(0xFF101499),
    hue: Float = 0f,
    enableVoiceControl: Boolean = true,
    voiceSensitivity: Float = 1.5f,
    maxRotationSpeed: Float = 1.2f,
    maxHoverIntensity: Float = 0.8f,
    audioLevel: Float = 0f,
    onVoiceDetected: ((Boolean) -> Unit)? = null
) {
    var animTime by remember { mutableFloatStateOf(0f) }
    var currentRot by remember { mutableFloatStateOf(0f) }
    var smoothedVoiceLevel by remember { mutableFloatStateOf(0f) }

    val baseRotationSpeed = 0.3f

    LaunchedEffect(enableVoiceControl, audioLevel, voiceSensitivity, maxRotationSpeed, maxHoverIntensity) {
        var lastMillis = 0L
        while (true) {
            withInfiniteAnimationFrameMillis { frameMillis ->
                if (lastMillis == 0L) lastMillis = frameMillis
                val dt = ((frameMillis - lastMillis) / 1000f).coerceIn(0.001f, 0.05f)
                lastMillis = frameMillis

                animTime += dt

                val targetLevel = if (enableVoiceControl) {
                    (audioLevel * voiceSensitivity * 3.0f).coerceIn(0f, 1f)
                } else {
                    0f
                }
                // Smooth with exponential moving average
                smoothedVoiceLevel += (targetLevel - smoothedVoiceLevel) * (dt * 12f).coerceAtMost(1f)

                val detected = smoothedVoiceLevel > 0.08f
                onVoiceDetected?.invoke(detected)

                val voiceRotationSpeed = baseRotationSpeed + (smoothedVoiceLevel * maxRotationSpeed * 2.0f)
                if (smoothedVoiceLevel > 0.04f || !enableVoiceControl) {
                    currentRot += dt * voiceRotationSpeed
                }
            }
        }
    }

    val hover = if (enableVoiceControl) (smoothedVoiceLevel * 2.0f).coerceIn(0f, 1f) else 0f
    val hoverIntensity = if (enableVoiceControl) (smoothedVoiceLevel * maxHoverIntensity * 0.8f).coerceIn(0f, maxHoverIntensity) else 0f

    val canUseAgsl = remember { Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU }

    if (canUseAgsl) {
        AgslOrbRenderer(
            modifier = modifier,
            primaryColor = primaryColor,
            secondaryColor = secondaryColor,
            coreColor = coreColor,
            time = animTime,
            rot = currentRot,
            hue = hue,
            hover = hover,
            hoverIntensity = hoverIntensity
        )
    } else {
        CanvasOrbFallback(
            modifier = modifier,
            primaryColor = primaryColor,
            secondaryColor = secondaryColor,
            coreColor = coreColor,
            time = animTime,
            rot = currentRot,
            hue = hue,
            hover = hover,
            hoverIntensity = hoverIntensity
        )
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun AgslOrbRenderer(
    modifier: Modifier,
    primaryColor: Color,
    secondaryColor: Color,
    coreColor: Color,
    time: Float,
    rot: Float,
    hue: Float,
    hover: Float,
    hoverIntensity: Float
) {
    val shader = remember {
        try {
            RuntimeShader(AGSL_ORB_SHADER)
        } catch (_: Throwable) {
            null
        }
    }

    if (shader == null) {
        CanvasOrbFallback(modifier, primaryColor, secondaryColor, coreColor, time, rot, hue, hover, hoverIntensity)
        return
    }

    val shaderBrush = remember(shader) { ShaderBrush(shader) }

    Canvas(modifier = modifier.fillMaxSize()) {
        try {
            shader.setFloatUniform("iTime", time)
            shader.setFloatUniform("iResolution", size.width, size.height, if (size.height > 0) size.width / size.height else 1f)
            shader.setFloatUniform("color1", primaryColor.red, primaryColor.green, primaryColor.blue)
            shader.setFloatUniform("color2", secondaryColor.red, secondaryColor.green, secondaryColor.blue)
            shader.setFloatUniform("color3", coreColor.red, coreColor.green, coreColor.blue)
            shader.setFloatUniform("hue", hue)
            shader.setFloatUniform("hover", hover)
            shader.setFloatUniform("rot", rot)
            shader.setFloatUniform("hoverIntensity", hoverIntensity)
            drawRect(shaderBrush)
        } catch (_: Throwable) {
            drawFallbackOrb(this, primaryColor, secondaryColor, coreColor, time, rot, hue, hover, hoverIntensity)
        }
    }
}

@Composable
private fun CanvasOrbFallback(
    modifier: Modifier,
    primaryColor: Color,
    secondaryColor: Color,
    coreColor: Color,
    time: Float,
    rot: Float,
    hue: Float,
    hover: Float,
    hoverIntensity: Float
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        drawFallbackOrb(this, primaryColor, secondaryColor, coreColor, time, rot, hue, hover, hoverIntensity)
    }
}

private fun drawFallbackOrb(
    scope: DrawScope,
    primaryColor: Color,
    secondaryColor: Color,
    coreColor: Color,
    time: Float,
    rot: Float,
    hue: Float,
    hover: Float,
    hoverIntensity: Float
) {
    with(scope) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = minOf(size.width, size.height) * 0.45f
        if (radius <= 0f) return

        val pulse = 1f + 0.08f * sin(time * 2.5f) + hover * hoverIntensity * 0.15f
        val currentRadius = radius * pulse

        // Outer glow tinted with the book's secondary and primary colors
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(secondaryColor.copy(alpha = 0.50f), primaryColor.copy(alpha = 0.30f), Color.Transparent),
                center = center,
                radius = currentRadius * 1.35f
            ),
            radius = currentRadius * 1.35f,
            center = center
        )

        // Middle energy core tinted with the book's dominant color
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(primaryColor.copy(alpha = 0.85f), coreColor.copy(alpha = 0.70f), Color.Transparent),
                center = center,
                radius = currentRadius
            ),
            radius = currentRadius,
            center = center
        )

        // Orbiting light filament
        val orbitDist = currentRadius * 0.72f
        val orbitAngle = -time * 1.2f + rot
        val lightPos = center + Offset(cos(orbitAngle) * orbitDist, sin(orbitAngle) * orbitDist)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.9f), secondaryColor, Color.Transparent),
                center = lightPos,
                radius = currentRadius * 0.45f
            ),
            radius = currentRadius * 0.45f,
            center = lightPos
        )
    }
}

/**
 * Hardware-accelerated AGSL implementation of the VoicePoweredOrb fragment shader,
 * dynamically accepting the book cover's extracted color palette uniforms.
 */
private const val AGSL_ORB_SHADER = """
uniform float iTime;
uniform float3 iResolution;
uniform float3 color1;
uniform float3 color2;
uniform float3 color3;
uniform float hue;
uniform float hover;
uniform float rot;
uniform float hoverIntensity;

float3 rgb2yiq(float3 c) {
    float y = dot(c, float3(0.299, 0.587, 0.114));
    float i = dot(c, float3(0.596, -0.274, -0.322));
    float q = dot(c, float3(0.211, -0.523, 0.312));
    return float3(y, i, q);
}

float3 yiq2rgb(float3 c) {
    float r = c.x + 0.956 * c.y + 0.621 * c.z;
    float g = c.x - 0.272 * c.y - 0.647 * c.z;
    float b = c.x - 1.106 * c.y + 1.703 * c.z;
    return float3(r, g, b);
}

float3 adjustHue(float3 color, float hueDeg) {
    float hueRad = hueDeg * 3.14159265 / 180.0;
    float3 yiq = rgb2yiq(color);
    float cosA = cos(hueRad);
    float sinA = sin(hueRad);
    float i = yiq.y * cosA - yiq.z * sinA;
    float q = yiq.y * sinA + yiq.z * cosA;
    yiq.y = i;
    yiq.z = q;
    return yiq2rgb(yiq);
}

float3 hash33(float3 p3) {
    p3 = fract(p3 * float3(0.1031, 0.11369, 0.13787));
    p3 += dot(p3, p3.yxz + float3(19.19));
    return -1.0 + 2.0 * fract(float3(
        p3.x + p3.y,
        p3.x + p3.z,
        p3.y + p3.z
    ) * p3.zyx);
}

float snoise3(float3 p) {
    const float K1 = 0.333333333;
    const float K2 = 0.166666667;
    float3 i = floor(p + float3((p.x + p.y + p.z) * K1));
    float3 d0 = p - (i - float3((i.x + i.y + i.z) * K2));
    float3 e = step(float3(0.0), d0 - d0.yzx);
    float3 i1 = e * (float3(1.0) - e.zxy);
    float3 i2 = float3(1.0) - e.zxy * (float3(1.0) - e);
    float3 d1 = d0 - (i1 - float3(K2));
    float3 d2 = d0 - (i2 - float3(K1));
    float3 d3 = d0 - float3(0.5);
    float4 h = max(float4(0.6) - float4(
        dot(d0, d0),
        dot(d1, d1),
        dot(d2, d2),
        dot(d3, d3)
    ), float4(0.0));
    float4 n = h * h * h * h * float4(
        dot(d0, hash33(i)),
        dot(d1, hash33(i + i1)),
        dot(d2, hash33(i + i2)),
        dot(d3, hash33(i + float3(1.0)))
    );
    return dot(float4(31.316), n);
}

float4 extractAlpha(float3 colorIn) {
    float a = max(max(colorIn.r, colorIn.g), colorIn.b);
    return float4(colorIn.rgb / (a + 1e-5), a);
}

const float innerRadius = 0.6;
const float noiseScale = 0.65;

float light1(float intensity, float attenuation, float dist) {
    return intensity / (1.0 + dist * attenuation);
}

float light2(float intensity, float attenuation, float dist) {
    return intensity / (1.0 + dist * dist * attenuation);
}

float4 drawOrb(float2 uv) {
    float3 c1 = adjustHue(color1, hue);
    float3 c2 = adjustHue(color2, hue);
    float3 c3 = adjustHue(color3, hue);

    float ang = atan(uv.y, uv.x);
    float len = length(uv);
    float invLen = len > 0.0 ? 1.0 / len : 0.0;

    float n0 = snoise3(float3(uv * noiseScale, iTime * 0.5)) * 0.5 + 0.5;
    float r0 = mix(mix(innerRadius, 1.0, 0.4), mix(innerRadius, 1.0, 0.6), n0);
    float d0 = distance(uv, (r0 * invLen) * uv);
    float v0 = light1(1.0, 10.0, d0);
    v0 *= smoothstep(r0 * 1.05, r0, len);
    float cl = cos(ang + iTime * 2.0) * 0.5 + 0.5;

    float a = iTime * -1.0;
    float2 pos = float2(cos(a), sin(a)) * r0;
    float d = distance(uv, pos);
    float v1 = light2(1.5, 5.0, d);
    v1 *= light1(1.0, 50.0, d0);

    float v2 = smoothstep(1.0, mix(innerRadius, 1.0, n0 * 0.5), len);
    float v3 = smoothstep(innerRadius, mix(innerRadius, 1.0, 0.5), len);

    float3 col = mix(c1, c2, cl);
    col = mix(c3, col, v0);
    col = (col + v1) * v2 * v3;
    col = clamp(col, 0.0, 1.0);

    return extractAlpha(col);
}

half4 main(float2 fragCoord) {
    float2 center = iResolution.xy * 0.5;
    float size = min(iResolution.x, iResolution.y);
    float2 uv = (fragCoord - center) / size * 2.0;

    float angle = rot;
    float s = sin(angle);
    float c = cos(angle);
    uv = float2(c * uv.x - s * uv.y, s * uv.x + c * uv.y);

    uv.x += hover * hoverIntensity * 0.1 * sin(uv.y * 10.0 + iTime);
    uv.y += hover * hoverIntensity * 0.1 * sin(uv.x * 10.0 + iTime);

    float4 col = drawOrb(uv);
    return half4(col.rgb * col.a, col.a);
}
"""
