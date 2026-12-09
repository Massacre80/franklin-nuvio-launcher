package com.nuvio.tv.screensaver

import org.json.JSONObject

/**
 * The subject of an artwork as the layouts see it, from the model's confidence map (960x540, one
 * value per layout dp): cleaned (specks dropped, holes filled), graded (a soft, unsure outline makes
 * a ghostly cut-out, so it isn't used) and read for composition (where the subject stands and how
 * much room there is above it), which decides the layouts worth trying.
 */
internal class SubjectMask private constructor(
    /** True where the subject is, row by row (W x H). */
    val solid: BooleanArray,
    /** The cut-out's alpha, 0..255 per layout dp: the eased confidence inside the cleaned subject. */
    val alpha: ByteArray,
    val composition: Composition,
    /** How unsure the outline is (0 crisp .. 1 all haze); above [MAX_UNSURE] there is no cut-out. */
    val unsure: Float,
) {
    /** Where the subject stands: its centre, which side that is, its top edge and its share of the picture. */
    data class Composition(val centerX: Float, val side: Side, val top: Int, val area: Float) {
        fun toJson(): JSONObject = JSONObject()
            .put("cx", centerX.toDouble()).put("side", side.name).put("top", top).put("area", area.toDouble())

        companion object {
            fun from(json: JSONObject?): Composition? = json?.let {
                Composition(
                    it.optDouble("cx", 0.5).toFloat(),
                    runCatching { Side.valueOf(it.optString("side")) }.getOrDefault(Side.CENTER),
                    it.optInt("top", 0), it.optDouble("area", 0.0).toFloat(),
                )
            }
        }
    }

    enum class Side { LEFT, CENTER, RIGHT }

    /** A subject worth cutting out: big enough to matter, not the whole picture, with a crisp outline. */
    val usable: Boolean get() = composition.area in MIN_AREA..MAX_AREA && unsure <= MAX_UNSURE

    fun covered(x: Int, y: Int): Boolean = x in 0 until W && y in 0 until H && solid[y * W + x]

    companion object {
        const val W = 960
        const val H = 540
        private const val MIN_AREA = 0.02f
        private const val MAX_AREA = 0.6f
        /** Pieces smaller than this share of the picture are specks, not the subject. */
        private const val MIN_PIECE = 0.015f
        /** Measured on film and series art: crisp subjects read 0.3-0.6, ghostly ones 0.85-0.95. */
        const val MAX_UNSURE = 0.84f
        private const val BAND = 6

        /** Reads [conf] (0..1 per layout dp, W x H, row by row). */
        fun from(conf: FloatArray): SubjectMask {
            require(conf.size == W * H)
            var solid = BooleanArray(W * H) { conf[it] >= 0.5f }
            solid = keepBigPieces(solid)
            fillHoles(solid)

            var n = 0; var sx = 0L; var top = H
            for (y in 0 until H) for (x in 0 until W) if (solid[y * W + x]) {
                n++; sx += x
                if (y < top) top = y
            }
            val area = n.toFloat() / (W * H)
            val cx = if (n > 0) sx.toFloat() / n / W else 0.5f
            val side = when {
                cx < 0.40f -> Side.LEFT
                cx > 0.60f -> Side.RIGHT
                else -> Side.CENTER
            }

            // The outline band: how much of it the model was unsure about.
            // A diamond band (city-block distance, the frame's edge counting as outside), as the
            // layouts were tuned with.
            val toSolid = cityBlock(solid, inside = false)
            val toOutside = cityBlock(solid, inside = true)
            val grown = BooleanArray(W * H) { toSolid[it] <= BAND }
            val shrunk = BooleanArray(W * H) { toOutside[it] > BAND }
            var band = 0; var hazy = 0
            for (i in solid.indices) if (grown[i] && !shrunk[i]) {
                band++
                if (conf[i] > 0.15f && conf[i] < 0.85f) hazy++
            }
            val unsure = if (band == 0) 1f else hazy.toFloat() / band

            // Alpha: eased confidence (0.42..0.64), only inside the cleaned subject, its edge softened by a pixel.
            // A tight ramp: half-sure hair would otherwise let the clock behind it show through as a haze.
            val soft = boxBlur3(solid)
            val alpha = ByteArray(W * H) { i ->
                val a = ((conf[i] - 0.42f) / 0.22f).coerceIn(0f, 1f)
                val s = a * a * (3 - 2 * a) * soft[i]
                (s * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
            }
            return SubjectMask(solid, alpha, Composition(cx, side, if (n > 0) top else H, area), unsure)
        }

        /** Drops the pieces smaller than [MIN_PIECE] of the picture (4-connected). */
        private fun keepBigPieces(m: BooleanArray): BooleanArray {
            val label = IntArray(W * H)
            val out = BooleanArray(W * H)
            val stack = IntArray(W * H)
            var next = 0
            val minSize = (MIN_PIECE * W * H).toInt()
            val members = IntArray(W * H)
            for (start in m.indices) {
                if (!m[start] || label[start] != 0) continue
                next++
                var sp = 0; var count = 0
                stack[sp++] = start; label[start] = next
                while (sp > 0) {
                    val i = stack[--sp]
                    members[count++] = i
                    val x = i % W; val y = i / W
                    if (x > 0 && m[i - 1] && label[i - 1] == 0) { label[i - 1] = next; stack[sp++] = i - 1 }
                    if (x < W - 1 && m[i + 1] && label[i + 1] == 0) { label[i + 1] = next; stack[sp++] = i + 1 }
                    if (y > 0 && m[i - W] && label[i - W] == 0) { label[i - W] = next; stack[sp++] = i - W }
                    if (y < H - 1 && m[i + W] && label[i + W] == 0) { label[i + W] = next; stack[sp++] = i + W }
                }
                if (count >= minSize) for (k in 0 until count) out[members[k]] = true
            }
            return out
        }

        /** Fills the background that the frame's edge can't reach (holes inside the subject). */
        private fun fillHoles(m: BooleanArray) {
            val outside = BooleanArray(W * H)
            val stack = IntArray(W * H)
            var sp = 0
            fun seed(i: Int) { if (!m[i] && !outside[i]) { outside[i] = true; stack[sp++] = i } }
            for (x in 0 until W) { seed(x); seed((H - 1) * W + x) }
            for (y in 0 until H) { seed(y * W); seed(y * W + W - 1) }
            while (sp > 0) {
                val i = stack[--sp]
                val x = i % W; val y = i / W
                if (x > 0) seed(i - 1)
                if (x < W - 1) seed(i + 1)
                if (y > 0) seed(i - W)
                if (y < H - 1) seed(i + W)
            }
            for (i in m.indices) if (!outside[i]) m[i] = true
        }

        /**
         * City-block distance of each pixel to the nearest pixel that is not [inside]-ish:
         * with inside = false, the distance to the subject (0 on it); with inside = true, the
         * distance from a subject pixel to the background or the frame's edge (0 off it).
         */
        private fun cityBlock(m: BooleanArray, inside: Boolean): IntArray {
            val big = W + H
            val d = IntArray(W * H) { i -> if (m[i] == inside) big else 0 }
            for (y in 0 until H) for (x in 0 until W) {
                val i = y * W + x
                if (d[i] == 0) continue
                var v = d[i]
                v = minOf(v, if (x > 0) d[i - 1] + 1 else if (inside) 1 else big)
                v = minOf(v, if (y > 0) d[i - W] + 1 else if (inside) 1 else big)
                d[i] = v
            }
            for (y in H - 1 downTo 0) for (x in W - 1 downTo 0) {
                val i = y * W + x
                if (d[i] == 0) continue
                var v = d[i]
                v = minOf(v, if (x < W - 1) d[i + 1] + 1 else if (inside) 1 else big)
                v = minOf(v, if (y < H - 1) d[i + W] + 1 else if (inside) 1 else big)
                d[i] = v
            }
            return d
        }

        /** 3x3 average of the mask (0..1), so the cut-out's edge fades over a pixel. */
        private fun boxBlur3(m: BooleanArray): FloatArray {
            val out = FloatArray(W * H)
            for (y in 0 until H) for (x in 0 until W) {
                var s = 0; var n = 0
                for (dy in -1..1) for (dx in -1..1) {
                    val xx = x + dx; val yy = y + dy
                    if (xx in 0 until W && yy in 0 until H) { n++; if (m[yy * W + xx]) s++ }
                }
                out[y * W + x] = s.toFloat() / n
            }
            return out
        }
    }
}
