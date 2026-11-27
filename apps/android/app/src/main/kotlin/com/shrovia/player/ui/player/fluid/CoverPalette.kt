package com.shrovia.player.ui.player.fluid

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Cover palette extraction (spec #15/#35): expensive color science runs ONCE
 * per cover, producing display-ready colors. Runtime only interpolates.
 *
 * Now extracts TWO dominant hues (primary + secondary) for split-complementary
 * harmony: primary = most frequent saturated (cover's cyan/teal), secondary =
 * second most frequent distinct hue (the gold "ONLY" badge).
 */
data class FluidPalette(
    val bgR: Float, val bgG: Float, val bgB: Float,
    val midR: Float, val midG: Float, val midB: Float,
    val ac1R: Float, val ac1G: Float, val ac1B: Float,   // primary accent
    val ac2R: Float, val ac2G: Float, val ac2B: Float    // secondary accent
) {
    companion object {
        /** Neutral fallback — used until cover palette is ready or for ambient harmony. */
        fun fallback(baseR: Float, baseG: Float, baseB: Float, ac1R: Float, ac1G: Float, ac1B: Float, ac2R: Float, ac2G: Float, ac2B: Float): FluidPalette {
            val isLightBase = (0.2126f * baseR + 0.7152f * baseG + 0.0722f * baseB) > 0.45f
            val mid = if (isLightBase) {
                // For light parchment themes, mid is a soft, luminous blend between base paper and primary accent
                listOf(
                    (baseR * 0.72f + ac1R * 0.20f + ac2R * 0.08f).coerceIn(0f, 1f),
                    (baseG * 0.72f + ac1G * 0.20f + ac2G * 0.08f).coerceIn(0f, 1f),
                    (baseB * 0.72f + ac1B * 0.20f + ac2B * 0.08f).coerceIn(0f, 1f)
                )
            } else {
                // For dark themes, mid is an atmospheric bridge between deep base and accents
                listOf(
                    (baseR * 0.48f + ac1R * 0.38f + ac2R * 0.14f).coerceIn(0f, 1f),
                    (baseG * 0.48f + ac1G * 0.38f + ac2G * 0.14f).coerceIn(0f, 1f),
                    (baseB * 0.48f + ac1B * 0.38f + ac2B * 0.14f).coerceIn(0f, 1f)
                )
            }
            val bgShift = if (isLightBase) 0.02f else 0.04f
            return FluidPalette(
                (baseR * (1f - bgShift) + ac1R * bgShift).coerceIn(0f, 1f),
                (baseG * (1f - bgShift) + ac1G * bgShift).coerceIn(0f, 1f),
                (baseB * (1f - bgShift) + ac1B * bgShift).coerceIn(0f, 1f),
                mid[0], mid[1], mid[2],
                ac1R, ac1G, ac1B,
                ac2R, ac2G, ac2B
            )
        }
    }
}

object CoverPalette {

    /**
     * Extracts TWO dominant accents from the cover bitmap and harmonizes them
     * with the theme background through OKLab color science.
     * Accents are extracted using perceptual OKLab clustering. If the image has
     * a genuine distinct secondary hue, it is preserved. If monochromatic, a
     * split-complementary harmony is derived.
     */
    fun extract(coverPath: String, themeBg: Int, themeAccent: Int): FluidPalette? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(coverPath, opts)
        if (opts.outWidth <= 0) return null
        var sample = 1
        while (opts.outWidth / sample > 64 || opts.outHeight / sample > 64) sample *= 2
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = BitmapFactory.decodeFile(coverPath, decodeOpts) ?: return null

        val accents = dominantColors(bmp, minSaturation = 0.14f, count = 2) ?: run {
            bmp.recycle(); return null
        }
        bmp.recycle()

        if (accents.isEmpty()) return null

        val primary = accents[0]

        // Primary: OKLab clamp chroma to 0.16, ensure comfortable luminance (L >= 0.52)
        val lab1 = srgbToOklab(Color.red(primary)/255f, Color.green(primary)/255f, Color.blue(primary)/255f)
        clampChroma(lab1, 0.16f)
        lab1[0] = lab1[0].coerceIn(0.50f, 0.82f)
        val (ac1R, ac1G, ac1B) = oklabToSrgb(lab1[0], lab1[1], lab1[2])

        // Secondary: If a real distinct accent was extracted from the cover art, use it!
        // Otherwise, synthesize a split-complementary harmony (+150° hue shift) in OKLab.
        val (ac2R, ac2G, ac2B) = if (accents.size >= 2) {
            val secondary = accents[1]
            val lab2 = srgbToOklab(Color.red(secondary)/255f, Color.green(secondary)/255f, Color.blue(secondary)/255f)
            clampChroma(lab2, 0.18f)
            lab2[0] = lab2[0].coerceIn(0.52f, 0.85f)
            oklabToSrgb(lab2[0], lab2[1], lab2[2])
        } else {
            val L = lab1[0]
            val a = lab1[1]
            val b = lab1[2]
            val chroma = sqrt(a * a + b * b)
            val hueRad = atan2(b, a)
            val compHue = hueRad + (150f * Math.PI.toFloat() / 180f)
            val targetChroma = max(0.14f, chroma * 1.05f)
            val compA = targetChroma * cos(compHue)
            val compB = targetChroma * sin(compHue)
            val lab2 = floatArrayOf(max(0.52f, L), compA, compB)
            oklabToSrgb(lab2[0], lab2[1], lab2[2])
        }

        val bgR = Color.red(themeBg)/255f; val bgG = Color.green(themeBg)/255f; val bgB = Color.blue(themeBg)/255f
        return FluidPalette.fallback(bgR, bgG, bgB, ac1R, ac1G, ac1B, ac2R, ac2G, ac2B)
    }

    private fun clampChroma(lab: FloatArray, cap: Float) {
        val c = sqrt(lab[1]*lab[1] + lab[2]*lab[2])
        if (c > cap) { lab[1] *= cap/c; lab[2] *= cap/c }
    }

    /**
     * Returns up to `count` distinct dominant colors by frequency, filtering out
     * extreme darks/lights and grays, and ensuring returned colors are perceptually distinct
     * (Delta E >= 0.18 in OKLab space).
     */
    private fun dominantColors(bmp: Bitmap, minSaturation: Float, count: Int): List<Int>? {
        val w = bmp.width; val h = bmp.height
        val pixels = IntArray(w * h); bmp.getPixels(pixels, 0, w, 0, 0, w, h)

        class Bucket(var r: Long = 0, var g: Long = 0, var b: Long = 0, var n: Long = 0)

        val buckets = HashMap<Int, Bucket>(256)
        for (p in pixels) {
            val a = (p ushr 24) and 0xFF; if (a < 128) continue
            val r = (p ushr 16) and 0xFF; val g = (p ushr 8) and 0xFF; val b = p and 0xFF
            val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
            
            // Filter out near-black and near-white
            if (mx < 28 || mn > 238) continue

            // Filter out low-saturation grays
            val sat = if (mx == 0) 0f else (mx - mn).toFloat() / mx
            if (sat < minSaturation) continue

            val key = ((r ushr 3) shl 10) or ((g ushr 3) shl 5) or (b ushr 3)
            val bucket = buckets.getOrPut(key) { Bucket() }
            bucket.r += r.toLong(); bucket.g += g.toLong(); bucket.b += b.toLong(); bucket.n++
        }
        if (buckets.isEmpty()) return null

        val sorted = buckets.values.sortedByDescending { it.n }
        val distinct = mutableListOf<Int>()
        val distinctLabs = mutableListOf<FloatArray>()

        for (bucket in sorted) {
            val cr = (bucket.r / bucket.n).toInt()
            val cg = (bucket.g / bucket.n).toInt()
            val cb = (bucket.b / bucket.n).toInt()
            val lab = srgbToOklab(cr / 255f, cg / 255f, cb / 255f)

            // Check perceptual distance from all already accepted accents
            val isDistinct = distinctLabs.all { prevLab ->
                val dL = lab[0] - prevLab[0]
                val da = lab[1] - prevLab[1]
                val db = lab[2] - prevLab[2]
                val deltaE = sqrt(dL * dL + da * da + db * db)
                deltaE >= 0.18f
            }

            if (isDistinct) {
                distinct.add(Color.rgb(cr, cg, cb))
                distinctLabs.add(lab)
                if (distinct.size >= count) break
            }
        }

        return if (distinct.isNotEmpty()) distinct else sorted.take(count).map {
            Color.rgb((it.r / it.n).toInt(), (it.g / it.n).toInt(), (it.b / it.n).toInt())
        }
    }

    // --- OKLab (Björn Ottosson's matrices), linear-light sRGB in/out ---

    private fun srgbToOklab(r: Float, g: Float, b: Float): FloatArray {
        val lr = linearize(r); val lg = linearize(g); val lb = linearize(b)
        val l = 0.4122214708f*lr + 0.5363325363f*lg + 0.0514459929f*lb
        val m = 0.2119034982f*lr + 0.6806995451f*lg + 0.1073969566f*lb
        val s = 0.0883024619f*lr + 0.2817188376f*lg + 0.6299787005f*lb
        val l_ = cbrt(l); val m_ = cbrt(m); val s_ = cbrt(s)
        return floatArrayOf(
            0.2104542553f*l_ + 0.7936177850f*m_ - 0.0040720468f*s_,
            1.9779984951f*l_ - 2.4285922050f*m_ + 0.4505937099f*s_,
            0.0259040371f*l_ + 0.7827717662f*m_ - 0.8086757660f*s_
        )
    }

    private fun oklabToSrgb(L: Float, a: Float, b: Float): FloatArray {
        val l_ = L + 0.3963377774f*a + 0.2158037573f*b
        val m_ = L - 0.1055613458f*a - 0.0638541728f*b
        val s_ = L - 0.0894841775f*a - 1.2914855480f*b
        val l = l_*l_*l_; val m = m_*m_*m_; val s = s_*s_*s_
        val lr = 4.0767416621f*l - 3.3077115913f*m + 0.2309699292f*s
        val lg = -1.2684380046f*l + 2.6097574011f*m - 0.3413193965f*s
        val lb = -0.0041960863f*l - 0.7034186147f*m + 1.7076147010f*s
        return floatArrayOf(delinearize(lr), delinearize(lg), delinearize(lb))
    }

    private fun linearize(c: Float) = if (c <= 0.04045f) c/12.92f else ((c+0.055f)/1.055f).pow(2.4f)
    private fun delinearize(c: Float): Float { val v = if (c <= 0.0031308f) c*12.92f else 1.055f*c.pow(1f/2.4f)-0.055f; return abs(v).coerceIn(0f, 1f) }
    private fun cbrt(x: Float): Float = if (x >= 0f) x.pow(1f/3f) else -(-x).pow(1f/3f)
}