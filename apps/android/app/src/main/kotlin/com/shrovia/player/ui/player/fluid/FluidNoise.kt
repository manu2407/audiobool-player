package com.shrovia.player.ui.player.fluid

import android.graphics.Bitmap
import android.graphics.Color

/**
 * Precomputed noise texture (spec #7): one 256x256 bitmap holding two smooth
 * value-noise fields, R = field A, G = field B. Sampled by the AGSL shader as
 * a repeating child shader, so all runtime "noise" is cheap texture lookups.
 * Generated once per process.
 */
object FluidNoise {

    const val SIZE = 256

    private var cached: Bitmap? = null

    fun get(): Bitmap {
        cached?.let { return it }
        val a = bakeField(grid = 8, octaves = 3)
        val b = bakeField(grid = 12, octaves = 3)
        val pixels = IntArray(SIZE * SIZE)
        for (y in 0 until SIZE) {
            for (x in 0 until SIZE) {
                val i = y * SIZE + x
                pixels[i] = Color.rgb(a[i].toInt() and 0xFF, b[i].toInt() and 0xFF, 0)
            }
        }
        val bmp = Bitmap.createBitmap(pixels, SIZE, SIZE, Bitmap.Config.ARGB_8888)
        cached = bmp
        return bmp
    }

    /** Multi-octave tileable value noise baked into a byte per texel. */
    private fun bakeField(grid: Int, octaves: Int): ByteArray {
        val rnd = java.util.Random(20260821L)
        val out = ByteArray(SIZE * SIZE)
        var amp = 1f
        var total = 0f
        var cells = grid
        repeat(octaves) {
            val base = FloatArray(cells * cells) { rnd.nextFloat() }
            val fx = SIZE.toFloat() / cells
            for (y in 0 until SIZE) {
                val gyF = y / fx
                val gy = gyF.toInt()
                val ty = smooth(gyF - gy)
                for (x in 0 until SIZE) {
                    val gxF = x / fx
                    val gx = gxF.toInt()
                    val tx = smooth(gxF - gx)
                    val v = bilerp(
                        base[gy % cells * cells + gx % cells],
                        base[gy % cells * cells + (gx + 1) % cells],
                        base[(gy + 1) % cells * cells + gx % cells],
                        base[(gy + 1) % cells * cells + (gx + 1) % cells],
                        tx, ty
                    )
                    out[y * SIZE + x] = ((out[y * SIZE + x].toInt() and 0xFF) + (v * amp * 255f)).toInt().coerceIn(0, 255).toByte()
                }
            }
            total += amp
            amp *= 0.5f
            cells *= 2
        }
        // normalize to full range
        var min = 255; var max = 0
        for (i in out.indices) {
            val v = out[i].toInt() and 0xFF
            if (v < min) min = v
            if (v > max) max = v
        }
        val span = (max - min).coerceAtLeast(1)
        for (i in out.indices) {
            val v = (out[i].toInt() and 0xFF)
            out[i] = (((v - min) * 255) / span).toByte()
        }
        return out
    }

    private fun smooth(t: Float): Float = t * t * (3f - 2f * t)

    private fun bilerp(c00: Float, c10: Float, c01: Float, c11: Float, tx: Float, ty: Float): Float {
        val a = c00 + (c10 - c00) * tx
        val b = c01 + (c11 - c01) * tx
        return a + (b - a) * ty
    }
}
