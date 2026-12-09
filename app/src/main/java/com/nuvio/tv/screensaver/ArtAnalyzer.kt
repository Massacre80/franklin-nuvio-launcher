package com.nuvio.tv.screensaver

import android.graphics.Bitmap
import android.graphics.PointF
import android.media.FaceDetector
import android.util.Log
import org.json.JSONObject
import kotlin.math.abs

/** How one artwork is laid out (Paper "10 · Screensaver"). */
enum class ArtLayout {
    /** 01: the subject cut out and standing in front of the clock (needs a cut-out). */
    DEPTH,
    /** 03: clock and title as text over a quiet side of the picture. */
    CINEMATIC,
    /** 02b: one big clock in the middle, its digits filled with the picture; the rest dimmed. */
    WINDOW,
    /** 02: hours over minutes down one side, filled with the picture; title and notes opposite. */
    CLIP,
    /** 03b: the title as a masthead (behind the cut-out cast, or filled with the picture). */
    COVER,
    /** 07: the picture as a rounded card beside a tonal analog clock (any picture). */
    ANALOG,
    /** 07b: a big rounded tonal clock in a top corner, behind the cut-out cast. */
    EXPRESSIVE,
}

/**
 * The layout picked for one artwork. [onLeft] puts the clock on the left (Cinematic, Clip,
 * Expressive); [cut] says Cover puts its masthead behind the cut-out subject.
 */
data class ArtPlan(val layout: ArtLayout, val onLeft: Boolean = false, val cut: Boolean = false)

/** What the subject cut-out of an artwork allows (decided once, when it is cut out). */
data class CutFit(
    val depth: Boolean = false,
    val expressiveLeft: Boolean = false,
    val expressiveRight: Boolean = false,
    val masthead: Boolean = false,
) {
    val any: Boolean get() = depth || expressiveLeft || expressiveRight || masthead

    companion object {
        fun from(meta: JSONObject?) = CutFit(
            meta?.optBoolean("depthOk") == true, meta?.optBoolean("exL") == true,
            meta?.optBoolean("exR") == true, meta?.optBoolean("mast") == true,
        )
    }
}

/**
 * The 03b masthead in Google Sans Flex (wdth 151, wght 380, opsz 144, tracking 0.1 em): the
 * analysis and the UI place it with the same numbers, so the half-visible check matches what is
 * drawn. Advances are the font's own (em, read from the font at those axes).
 */
internal object Masthead {
    const val MAX_DP = 164f
    const val MIN_DP = 96f
    const val MAX_W = 880f
    const val TRACK = 0.1f
    const val CAP = 0.716f
    const val CAP_TOP = 58f
    private val ADV = mapOf(
        'A' to 1.204f, 'B' to 1.073f, 'C' to 1.157f, 'D' to 1.218f, 'E' to 0.966f, 'F' to 0.875f, 'G' to 1.278f,
        'H' to 1.169f, 'I' to 0.26f, 'J' to 0.784f, 'K' to 0.999f, 'L' to 0.869f, 'M' to 1.429f, 'N' to 1.107f,
        'O' to 1.312f, 'P' to 1.029f, 'Q' to 1.312f, 'R' to 1.087f, 'S' to 0.969f, 'T' to 0.96f, 'U' to 1.109f,
        'V' to 1.151f, 'W' to 1.562f, 'X' to 1.102f, 'Y' to 1.167f, 'Z' to 1.003f, '0' to 1.101f, '1' to 0.648f,
        '2' to 0.889f, '3' to 0.977f, '4' to 1.052f, '5' to 1.046f, '6' to 1.046f, '7' to 0.947f, '8' to 0.926f,
        '9' to 1.046f, ' ' to 0.35f, '&' to 1.184f, '\'' to 0.248f, '.' to 0.334f, '!' to 0.377f, '?' to 0.818f,
        '-' to 0.525f, ',' to 0.334f,
    )

    /** "Dune: Part Two" -> "DUNE" / "PART TWO". */
    fun split(title: String): Pair<String, String?> {
        val m = Regex("""\s*(:|\s[-–—]\s)\s*""").find(title)
        val main = (if (m != null) title.substring(0, m.range.first) else title).trim()
        val sub = m?.let { title.substring(it.range.last + 1).trim() }?.takeIf { it.isNotBlank() }
        return main.uppercase() to sub
    }

    class Layout(val text: String, val sizeDp: Float, val left: Float, val slots: List<Pair<Float, Float>>) {
        val capTop get() = CAP_TOP
        val capBottom get() = CAP_TOP + CAP * sizeDp
    }

    /** Where the masthead goes, or null when the title is too long to be a masthead. */
    fun layout(title: String): Layout? {
        val text = split(title).first
        if (text.isEmpty()) return null
        val adv = text.map { ADV[it] ?: 1f }
        val em = adv.sum() + TRACK * (text.length - 1)
        val size = minOf(MAX_DP, MAX_W / em)
        if (size < MIN_DP) return null
        val left = (960f - em * size) / 2f
        var x = left
        val slots = ArrayList<Pair<Float, Float>>()
        text.forEachIndexed { i, ch ->
            if (ch != ' ') slots += x to x + adv[i] * size
            x += (adv[i] + TRACK) * size
        }
        return Layout(text, size, left, slots)
    }
}

/**
 * The 07b clock: Google Sans Flex wght 720, ROND 100, 206 dp, tabular digits, in the top corner
 * (right edge 58 dp in). Four digit slots and the colon, as for "10:42".
 */
internal object ExpressiveClock {
    const val SIZE_DP = 206f
    const val TRACK = -0.045f
    const val CAP_TOP = 104f
    const val MARGIN = 58f
    private const val DIGIT = 0.606f
    private const val COLON = 0.266f
    val width: Float get() = (4 * DIGIT + COLON + 5 * TRACK) * SIZE_DP

    fun slots(onLeft: Boolean): List<Pair<Float, Float>> {
        val left = if (onLeft) MARGIN else 960f - MARGIN - width
        val d = (DIGIT + TRACK) * SIZE_DP
        val c = (COLON + TRACK) * SIZE_DP
        return listOf(left to left + d, left + d to left + 2 * d, left + 2 * d + c to left + 3 * d + c, left + 3 * d + c to left + 4 * d + c)
    }

    val capBottom: Float get() = CAP_TOP + 0.716f * SIZE_DP
}

/**
 * Reads an artwork once, without any model or Play services: how busy each part of the picture
 * is (a 192x108 detail map, one cell = 5x5 dp of the 960x540 layout), how light it is, and where
 * the faces are (the platform's FaceDetector). From that it scores each place a layout would put
 * text or a picture-filled clock. [choose] then picks the layout for each showing, so text never
 * sits on a face or a busy part of the picture, and the filled clocks only go where they would
 * show something.
 */
internal object ArtAnalyzer {
    const val VERSION = 3
    private const val TAG = "ScreensaverAnalyzer"
    private const val W = 192
    private const val H = 108
    private const val CELL_DP = 5

    /** A box of the 960x540 layout, in dp. */
    private class Zone(val l: Int, val t: Int, val r: Int, val b: Int)

    // Where each layout puts things (match ScreensaverUi).
    private val CINEMATIC_RIGHT = listOf(Zone(690, 26, 906, 205), Zone(530, 232, 906, 446))
    private val CINEMATIC_LEFT = mirror(CINEMATIC_RIGHT)
    private val WINDOW = listOf(Zone(120, 110, 840, 350))
    private val CLIP_LEFT = listOf(Zone(54, 28, 330, 432))
    private val CLIP_RIGHT = mirror(CLIP_LEFT)
    private val MASTHEAD = listOf(Zone(40, 50, 920, 190))
    private val EXPRESSIVE_RIGHT = listOf(Zone(394, 90, 902, 260))
    private val EXPRESSIVE_LEFT = mirror(EXPRESSIVE_RIGHT)

    private fun mirror(z: List<Zone>) = z.map { Zone(960 - it.r, it.t, 960 - it.l, it.b) }

    /** Text over the picture only where this busy at most (0 = flat, 1 = all edges or faces). */
    private const val TEXT_MAX_COST = 0.32f
    /** A picture-filled clock only where at least this much of it would show the picture. */
    private const val FILL_MIN = 0.42f

    fun analyze(frame: Bitmap): JSONObject {
        val small480 = shrink(frame, 480, 270)
        val small = Bitmap.createScaledBitmap(small480, W, H, true)
        val px = IntArray(W * H)
        small.getPixels(px, 0, W, 0, 0, W, H)
        small.recycle()
        val lum = FloatArray(W * H) { i ->
            val c = px[i]
            (0.2126f * ((c shr 16) and 255) + 0.7152f * ((c shr 8) and 255) + 0.0722f * (c and 255)) / 255f
        }
        // Edges: central differences, so a flat sky or a dark wall reads 0 and texture or a
        // silhouette reads up to 1.
        val detail = FloatArray(W * H)
        for (y in 1 until H - 1) for (x in 1 until W - 1) {
            val i = y * W + x
            val g = abs(lum[i + 1] - lum[i - 1]) + abs(lum[i + W] - lum[i - W])
            detail[i] = (g / 0.14f).coerceAtMost(1f)
        }
        val face = BooleanArray(W * H)
        val faces = findFaces(small480, face)
        if (small480 !== frame) small480.recycle()

        fun stats(zones: List<Zone>): FloatArray {
            var n = 0; var d = 0f; var l = 0f; var f = 0; var mid = 0
            for (z in zones) {
                for (cy in z.t / CELL_DP until (z.b / CELL_DP).coerceAtMost(H)) for (cx in z.l / CELL_DP until (z.r / CELL_DP).coerceAtMost(W)) {
                    val i = cy * W + cx
                    n++; d += detail[i]; l += lum[i]
                    if (face[i]) f++
                    if (lum[i] in 0.10f..0.92f) mid++
                }
            }
            if (n == 0) return floatArrayOf(1f, 0f, 0f, 0f)
            return floatArrayOf(d / n, l / n, f.toFloat() / n, mid.toFloat() / n)
        }

        /** Text over the picture: busy cells, faces and (behind white text) bright cells cost. */
        fun textCost(zones: List<Zone>): Float {
            val (d, l, f) = stats(zones)
            return d + 3f * f + (l - 0.55f).coerceAtLeast(0f) * 0.8f
        }

        /** A picture-filled clock: mid tones show, some detail and a face make it worth looking at. */
        fun fillScore(zones: List<Zone>): Float {
            val (d, l, f, mid) = stats(zones)
            if (l < 0.08f) return 0f
            return 0.55f * mid + 0.25f * (d * 2.5f).coerceAtMost(1f) + 0.20f * (f * 4f).coerceAtMost(1f)
        }

        /** The main hue of a zone (or the picture), as hue 0..360 and how colourful it is 0..1. */
        fun hue(zones: List<Zone>?): FloatArray {
            val bins = FloatArray(24)
            val hsv = FloatArray(3)
            var lumSum = 0f; var n = 0
            fun each(block: (Int) -> Unit) {
                if (zones == null) { for (i in 0 until W * H) block(i); return }
                for (z in zones) for (cy in z.t / CELL_DP until (z.b / CELL_DP).coerceAtMost(H)) for (cx in z.l / CELL_DP until (z.r / CELL_DP).coerceAtMost(W)) block(cy * W + cx)
            }
            each { i ->
                android.graphics.Color.colorToHSV(px[i], hsv)
                lumSum += lum[i]; n++
                if (hsv[2] >= 0.15f) bins[(hsv[0] / 15f).toInt().coerceIn(0, 23)] += hsv[1] * hsv[2]
            }
            val top = bins.indices.maxBy { bins[it] }
            var hx = 0f; var hy = 0f; var w = 0f; var sat = 0f; var sw = 0
            each { i ->
                android.graphics.Color.colorToHSV(px[i], hsv)
                val b = (hsv[0] / 15f).toInt().coerceIn(0, 23)
                if (hsv[2] >= 0.15f && (b == top || b == (top + 1) % 24 || b == (top + 23) % 24)) {
                    val a = Math.toRadians(hsv[0].toDouble())
                    val k = hsv[1] * hsv[2]
                    hx += (kotlin.math.cos(a) * k).toFloat(); hy += (kotlin.math.sin(a) * k).toFloat(); w += k
                    sat += hsv[1]; sw++
                }
            }
            val h = if (w > 0f) ((Math.toDegrees(kotlin.math.atan2(hy, hx).toDouble()) + 360) % 360).toFloat() else 220f
            return floatArrayOf(h, if (sw > 0) sat / sw else 0f, if (n > 0) lumSum / n else 0f)
        }

        // Where the Analog card centres its crop: the faces, else the busiest columns.
        var fx = 0f; var fw = 0f
        for (y in 0 until H) for (x in 0 until W) {
            val i = y * W + x
            val k = if (face[i]) 6f else detail[i] * detail[i]
            fx += x * k; fw += k
        }
        val focusX = if (fw > 0f) fx / fw / W else 0.5f
        val (gh, gs) = hue(null)
        val er = hue(EXPRESSIVE_RIGHT)
        val el = hue(EXPRESSIVE_LEFT)

        return JSONObject()
            .put("v", VERSION)
            .put("hue", gh.toDouble()).put("sat", gs.toDouble()).put("focusX", focusX.toDouble())
            .put("exR", JSONObject().put("hue", er[0].toDouble()).put("sat", er[1].toDouble()).put("lum", er[2].toDouble()))
            .put("exL", JSONObject().put("hue", el[0].toDouble()).put("sat", el[1].toDouble()).put("lum", el[2].toDouble()))
            .put("mastFill", fillScore(MASTHEAD).toDouble())
            .put("faces", faces)
            .put("cinR", textCost(CINEMATIC_RIGHT).toDouble())
            .put("cinL", textCost(CINEMATIC_LEFT).toDouble())
            .put("win", fillScore(WINDOW).toDouble())
            .put("clipL", fillScore(CLIP_LEFT).toDouble())
            .put("clipR", fillScore(CLIP_RIGHT).toDouble())
            // The clip layout's text column goes over the other side.
            .put("clipLText", textCost(CINEMATIC_RIGHT).toDouble())
            .put("clipRText", textCost(CINEMATIC_LEFT).toDouble())
    }

    /**
     * Picks this showing's layout from [ana]: every layout the picture allows gets a quality
     * (0..1); the one shown last time loses some, so the screensaver changes look from one
     * artwork to the next instead of always showing the same clock.
     */
    fun choose(ana: JSONObject?, cut: CutFit, title: String?, last: ArtPlan?): ArtPlan {
        val options = ArrayList<Pair<ArtPlan, Float>>()
        if (cut.depth) options += ArtPlan(ArtLayout.DEPTH) to 0.9f
        if (cut.expressiveRight) options += ArtPlan(ArtLayout.EXPRESSIVE, onLeft = false) to 0.88f
        if (cut.expressiveLeft) options += ArtPlan(ArtLayout.EXPRESSIVE, onLeft = true) to 0.86f
        val masthead = title?.let(Masthead::layout) != null
        if (masthead && cut.masthead) options += ArtPlan(ArtLayout.COVER, cut = true) to 0.95f
        // Any picture can be the Analog card; it is what busy pictures fall back to.
        options += ArtPlan(ArtLayout.ANALOG) to 0.3f
        if (ana != null) {
            val mastFill = ana.optDouble("mastFill", 0.0).toFloat()
            if (masthead && !cut.masthead && mastFill >= FILL_MIN) options += ArtPlan(ArtLayout.COVER) to quality(mastFill) * 0.9f
            val r = ana.optDouble("cinR", 9.0).toFloat()
            val l = ana.optDouble("cinL", 9.0).toFloat()
            val left = l < r
            val cost = minOf(l, r)
            if (cost < TEXT_MAX_COST) options += ArtPlan(ArtLayout.CINEMATIC, left) to (1f - cost / TEXT_MAX_COST)

            val win = ana.optDouble("win", 0.0).toFloat()
            if (win >= FILL_MIN) options += ArtPlan(ArtLayout.WINDOW) to quality(win)

            // Clip: the clock on the side it fills best, as long as the text then fits opposite.
            for (onLeft in listOf(true, false)) {
                val fill = ana.optDouble(if (onLeft) "clipL" else "clipR", 0.0).toFloat()
                val text = ana.optDouble(if (onLeft) "clipLText" else "clipRText", 9.0).toFloat()
                if (fill >= FILL_MIN && text < TEXT_MAX_COST * 1.6f) {
                    options += ArtPlan(ArtLayout.CLIP, onLeft) to quality(fill) * 0.95f
                }
            }
        }
        // Variety only breaks near-ties (plus a little chance, so a picture shown again may get
        // another of the layouts it suits): a picture that clearly suits a layout gets it.
        return options.maxBy { (plan, q) ->
            q + kotlin.random.Random.nextFloat() * 0.1f - when {
                plan == last -> 0.12f
                plan.layout == last?.layout -> 0.06f
                else -> 0f
            }
        }.first
    }

    private fun quality(score: Float) = ((score - FILL_MIN) / (1f - FILL_MIN)).coerceIn(0.05f, 1f)

    /** Halves until close, so the scale-down averages pixels instead of skipping them. */
    private fun shrink(src: Bitmap, w: Int, h: Int): Bitmap {
        var cur = src
        while (cur.width >= w * 2 && cur.height >= h * 2) {
            val next = Bitmap.createScaledBitmap(cur, cur.width / 2, cur.height / 2, true)
            if (cur !== src) cur.recycle()
            cur = next
        }
        if (cur.width == w && cur.height == h) return cur
        val out = Bitmap.createScaledBitmap(cur, w, h, true)
        if (cur !== src) cur.recycle()
        return out
    }

    /** Marks the cells covered by faces (head and some shoulder) in [mask]; returns how many. */
    private fun findFaces(src480: Bitmap, mask: BooleanArray): Int = runCatching {
        val rgb = src480.copy(Bitmap.Config.RGB_565, false) ?: return 0
        try {
            val found = arrayOfNulls<FaceDetector.Face>(MAX_FACES)
            val n = FaceDetector(rgb.width, rgb.height, MAX_FACES).findFaces(rgb, found)
            val toCell = W.toFloat() / rgb.width
            val mid = PointF()
            var kept = 0
            for (k in 0 until n) {
                val f = found[k] ?: continue
                if (f.confidence() < 0.3f) continue
                f.getMidPoint(mid)
                val e = f.eyesDistance() * toCell
                val cx = mid.x * toCell
                val cy = mid.y * toCell
                val x0 = (cx - 1.5f * e).toInt().coerceAtLeast(0)
                val x1 = (cx + 1.5f * e).toInt().coerceAtMost(W - 1)
                val y0 = (cy - 1.6f * e).toInt().coerceAtLeast(0)
                val y1 = (cy + 2.4f * e).toInt().coerceAtMost(H - 1)
                for (y in y0..y1) for (x in x0..x1) mask[y * W + x] = true
                kept++
            }
            kept
        } finally {
            rgb.recycle()
        }
    }.onFailure { Log.w(TAG, "face detection failed", it) }.getOrDefault(0)

    private const val MAX_FACES = 4

    /**
     * Depth puts the subject in front of the clock; it is allowed only while every digit stays at
     * least half visible. [covered] says whether the subject covers the point (x, y) of the
     * 960x540 layout. The digit slots are those of the Depth clock ("10:42", tabular figures,
     * centred in ArtLayerStore.CLOCK_BOX: four digit slots and a narrower colon).
     */
    fun digitsVisible(covered: (x: Int, y: Int) -> Boolean): Boolean {
        val box = ArtLayerStore.CLOCK_BOX
        val w = box.width().toFloat()
        val unit = w / 2.7f // digit 0.6 em, colon 0.3 em
        val l = box.left.toFloat()
        val slots = listOf(l to l + unit, l + unit to l + 2 * unit, l + 2.5f * unit to l + 3.5f * unit, l + 3.5f * unit to l + w)
        return slotsVisible(box.top.toFloat(), box.bottom.toFloat(), slots, covered)
    }

    /**
     * True when the subject covers at most [maxCover] of every slot (a glyph's box, x0..x1 by
     * [top]..[bottom] in layout dp); a slot off the screen counts as hidden.
     */
    fun slotsVisible(
        top: Float, bottom: Float, slots: List<Pair<Float, Float>>,
        covered: (x: Int, y: Int) -> Boolean, maxCover: Float = 0.5f,
    ): Boolean {
        for ((x0, x1) in slots) {
            if (x0 < 0f || x1 > 960f) return false
            var n = 0; var hit = 0
            var y = top.toInt()
            while (y < bottom.toInt().coerceAtMost(539)) {
                var x = x0.toInt()
                while (x < x1.toInt().coerceAtMost(959)) {
                    n++
                    if (covered(x, y)) hit++
                    x += 2
                }
                y += 2
            }
            if (n == 0 || hit > n * maxCover) return false
        }
        return true
    }

    /** What a cut-out allows: each layout that puts text behind the subject, checked letter by letter. */
    fun cutFit(covered: (x: Int, y: Int) -> Boolean, coverage: Float, title: String?): CutFit {
        val depth = coverage in 0.03f..0.45f && digitsVisible(covered)
        val exR = slotsVisible(ExpressiveClock.CAP_TOP, ExpressiveClock.capBottom, ExpressiveClock.slots(false), covered)
        val exL = slotsVisible(ExpressiveClock.CAP_TOP, ExpressiveClock.capBottom, ExpressiveClock.slots(true), covered)
        // A masthead the subject doesn't touch at all is just a title: Cover wants the overlap.
        val mast = title?.let(Masthead::layout)?.let { m ->
            slotsVisible(m.capTop, m.capBottom, m.slots, covered, maxCover = 0.45f) &&
                !slotsVisible(m.capTop, m.capBottom, m.slots, covered, maxCover = 0.02f)
        } == true
        return CutFit(depth, exL, exR, mast)
    }
}
