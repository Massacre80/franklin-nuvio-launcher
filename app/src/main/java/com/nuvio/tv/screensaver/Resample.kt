package com.nuvio.tv.screensaver

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Area-aware image shrinking, as Pillow does it (separable convolution whose kernel widens with
 * the scale). Bitmap.createScaledBitmap samples only the nearest 2x2 pixels, so a 3x shrink
 * skips detail; the subject model and the planner's busy / colour readings were tuned on
 * Pillow-shrunk pictures and need the same input to make the same decisions.
 */
internal object Resample {
    enum class Filter(val support: Double) { BILINEAR(1.0), BICUBIC(2.0) }

    private fun kernel(f: Filter, x: Double): Double {
        val a = abs(x)
        return when (f) {
            Filter.BILINEAR -> if (a < 1.0) 1.0 - a else 0.0
            Filter.BICUBIC -> {
                val c = -0.5
                when {
                    a < 1.0 -> ((c + 2.0) * a - (c + 3.0)) * a * a + 1.0
                    a < 2.0 -> (((a - 5.0) * a + 8.0) * a - 4.0) * c
                    else -> 0.0
                }
            }
        }
    }

    /** Per output position: the first input index and the normalised weights. */
    private class Coeffs(val start: IntArray, val count: IntArray, val w: Array<DoubleArray>)

    private fun coeffs(inSize: Int, outSize: Int, f: Filter): Coeffs {
        val scale = inSize.toDouble() / outSize
        val fs = max(scale, 1.0)
        val support = f.support * fs
        val start = IntArray(outSize); val count = IntArray(outSize)
        val w = Array(outSize) { DoubleArray(0) }
        for (o in 0 until outSize) {
            val center = (o + 0.5) * scale
            val x0 = max(floor(center - support + 0.5).toInt(), 0)
            val x1 = min(floor(center + support + 0.5).toInt(), inSize)
            val n = x1 - x0
            val ws = DoubleArray(n)
            var sum = 0.0
            for (k in 0 until n) { ws[k] = kernel(f, (k + x0 - center + 0.5) / fs); sum += ws[k] }
            if (sum != 0.0) for (k in 0 until n) ws[k] /= sum
            start[o] = x0; count[o] = n; w[o] = ws
        }
        return Coeffs(start, count, w)
    }

    /** [src] (ARGB, [sw] x [sh]) shrunk or grown to [dw] x [dh]; opaque output. */
    fun resize(src: IntArray, sw: Int, sh: Int, dw: Int, dh: Int, f: Filter): IntArray {
        // Horizontal pass, rounded to 8 bits like Pillow's, then vertical.
        val cx = coeffs(sw, dw, f)
        val mid = IntArray(dw * sh)
        for (y in 0 until sh) {
            val row = y * sw
            for (x in 0 until dw) {
                var r = 0.0; var g = 0.0; var b = 0.0
                val s = cx.start[x]; val ws = cx.w[x]
                for (k in 0 until cx.count[x]) {
                    val p = src[row + s + k]; val wk = ws[k]
                    r += wk * ((p shr 16) and 255); g += wk * ((p shr 8) and 255); b += wk * (p and 255)
                }
                mid[y * dw + x] = pack(r, g, b)
            }
        }
        val cy = coeffs(sh, dh, f)
        val out = IntArray(dw * dh)
        for (y in 0 until dh) {
            val s = cy.start[y]; val ws = cy.w[y]; val n = cy.count[y]
            for (x in 0 until dw) {
                var r = 0.0; var g = 0.0; var b = 0.0
                for (k in 0 until n) {
                    val p = mid[(s + k) * dw + x]; val wk = ws[k]
                    r += wk * ((p shr 16) and 255); g += wk * ((p shr 8) and 255); b += wk * (p and 255)
                }
                out[y * dw + x] = pack(r, g, b)
            }
        }
        return out
    }

    private fun pack(r: Double, g: Double, b: Double): Int =
        (0xFF shl 24) or (r.roundToInt().coerceIn(0, 255) shl 16) or (g.roundToInt().coerceIn(0, 255) shl 8) or b.roundToInt().coerceIn(0, 255)
}
