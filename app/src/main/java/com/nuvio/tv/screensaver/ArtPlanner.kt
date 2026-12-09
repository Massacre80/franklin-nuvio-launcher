package com.nuvio.tv.screensaver

import android.graphics.Bitmap
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** How one artwork is laid out (Paper "TV UI", page 10 · Screensaver). */
enum class ArtLayout {
    /** 01: the subject's head in front of a light clock. */
    DEPTH,
    /** 01 wide: masthead-wide digits opened up so a broad head sits in the colon's gap. */
    DEPTH_WIDE,
    /** 06: a tall condensed glass clock on the side the subject leaves free. */
    GLASS,
    /** 07c: heavy picture-filled hours over minutes on the free side, the rest dimmed. */
    STACKED,
    /** 02b: one big clock in the middle, its digits filled with the picture. */
    WINDOW,
    /** 02: hours over minutes down one side (last resort). */
    CLIP,
    /** 03b: the title (logo, the art's own emblem, or typeset) behind the cast. */
    COVER,
    /** 07: the picture as a rounded card beside a tonal analog clock. */
    ANALOG,
    /** 07b: a heavy rounded tonal clock behind the cast. */
    EXPRESSIVE,
    /** The title is painted into the art: the whole picture, a small clock in its quiet corner. */
    POSTER,
}

/**
 * The layout picked for one showing. [pos]: 'L' / 'R' (Glass, Stacked, Clip, Poster corner), 'L' /
 * 'R' / 'C' (bottom centre) / 'H' (over a small figure's head) for Expressive; [fit] is what the
 * planner measured for it (where the clock goes, its colours).
 */
class ArtPlan(val layout: ArtLayout, val pos: Char = 'C', val fit: JSONObject = JSONObject()) {
    override fun equals(other: Any?) = other is ArtPlan && other.layout == layout && other.pos == pos
    override fun hashCode() = layout.hashCode() * 31 + pos.hashCode()
}

/** Genre groups: each clock family suits some of them, and its letterforms follow the group. */
enum class Voice {
    /** Horror, thriller, crime, mystery, war: bold or square clocks; thin only for sci-fi. */
    DARK,
    /** Adventure, fantasy, sci-fi, action: wide thin clocks, the logo behind the cast. */
    EPIC,
    /** Drama, romance, biography: thin Inter, Window, the Analog card. */
    CLASSIC,
    /** Animation, family, comedy, musicals: heavy rounded clocks (07b, 07c). */
    PLAYFUL;

    companion object {
        fun of(genres: Collection<String>): Voice {
            val g = genres.map { it.trim() }.toSet()
            return when {
                g.any { it in setOf("Animation", "Family", "Kids", "Musical") } ||
                    ("Comedy" in g && g.none { it in setOf("Drama", "Romance", "Horror", "Thriller", "Crime") }) -> PLAYFUL
                g.any { it in setOf("Horror", "Thriller", "Crime", "Mystery") } || ("War" in g && "History" !in g) -> DARK
                g.any { it in setOf("Adventure", "Fantasy", "Sci-Fi", "Science Fiction", "Action", "War") } -> EPIC
                else -> CLASSIC
            }
        }

        fun scifi(genres: Collection<String>) = genres.any { it == "Sci-Fi" || it == "Science Fiction" }
    }
}

/**
 * Decides, once per artwork (while the TV dreams, after the subject is cut out), where every clock
 * family could go: each digit the clock can really show must stay readable behind the subject,
 * the ground must suit the style, the title must not be painted in already. The result is stored
 * with the art; [choose] then picks from it in microseconds at every showing.
 */
internal object ArtPlanner {
    const val VERSION = 6
    private const val W = SubjectMask.W
    private const val H = SubjectMask.H
    private const val N = W * H

    class Input(
        val conf: FloatArray,
        val mask: SubjectMask,
        /** The 960x540 frame, ARGB. */
        val rgb: IntArray,
        /** The title's logo (software bitmap, cropped to its ink), when the art has one. */
        val logo: Bitmap?,
        val title: String?,
        val genres: List<String>,
        val h24: Boolean,
        val hue: Float,
        val sat: Float,
    )

    private class Ctx(val inp: Input, val fonts: ClockFonts) {
        val solid = inp.mask.solid
        val raw = BooleanArray(N) { inp.conf[it] >= 0.5f }
        val lum = FloatArray(N) { i ->
            val c = inp.rgb[i]
            (0.299f * ((c shr 16) and 255) + 0.587f * ((c shr 8) and 255) + 0.114f * (c and 255)) / 255f
        }
        val busy = FloatArray(N).also { b ->
            for (y in 1 until H - 1) for (x in 1 until W - 1) {
                val i = y * W + x
                b[i] = ((abs(lum[i + 1] - lum[i - 1]) + abs(lum[i + W] - lum[i - W])) / 2f / 0.07f).coerceAtMost(1f)
            }
        }
        val voice = Voice.of(inp.genres)
        val shapes = if (inp.h24) listOf("00:00") else listOf("0:00", "00:00")
        fun places(shape: String): List<String> = when {
            inp.h24 -> listOf("012", "0123456789", "012345", "0123456789")
            shape == "0:00" -> listOf("123456789", "012345", "0123456789")
            else -> listOf("1", "012", "012345", "0123456789")
        }
        val times: List<String> by lazy {
            if (inp.h24) (0 until 24).flatMap { h -> (0 until 60).map { m -> "%02d:%02d".format(h, m) } }
            else (1..12).flatMap { h -> (0 until 60).map { m -> "$h:%02d".format(m) } }
        }
    }

    fun plan(fonts: ClockFonts, inp: Input): JSONObject {
        val c = Ctx(inp, fonts)
        val m = inp.mask
        val comp = m.composition
        val usable = m.usable
        val out = JSONObject()
            .put("v", VERSION).put("usable", usable).put("unsure", m.unsure.toDouble())
            .put("side", comp.side.name).put("area", comp.area.toDouble()).put("top", comp.top)
            .put("voice", c.voice.name).put("scifi", Voice.scifi(inp.genres)).put("h24", inp.h24)
        out.put("winCov", winCover(c).toDouble())
        inp.logo?.let { logoInfo(it, out) }
        if (inp.logo != null && baked(c, inp.logo)) out.put("baked", true)
        out.put("corner", quietCorner(c))
        if (usable) {
            depth(c)?.let { out.put("depth", it) }
            for (pos in listOf('L', 'R', 'C', 'H')) expressive(c, pos)?.let { ex ->
                inp.logo?.let { ex.put("logo", exLogo(c, pos, it, out.optDouble("logoL", 0.5).toFloat())) }
                out.put("ex$pos", ex)
            }
            (inp.logo?.let { coverLogo(c, it) } ?: inp.title?.let { coverType(c, it) })?.let { out.put("cover", it) }
            glass(c, true)?.let { out.put("glL", it) }
            glass(c, false)?.let { out.put("glR", it) }
            val centred = comp.side == SubjectMask.Side.CENTER
            if (!out.has("depth") && inp.logo != null && centred) depthWide(c)?.let { out.put("wide", it) }
            if (!out.has("depth") && centred) (stackedFree(c, true) ?: stackedFree(c, false))?.let { out.put("stack", it) }
        }
        return out
    }

    // ---- 01 Depth --------------------------------------------------------------------------

    private const val DEPTH_CAP_TOP = 65f

    private fun headX(solid: BooleanArray): Float {
        var top = -1
        for (y in 0 until H) { for (x in 0 until W) if (solid[y * W + x]) { top = y; break }; if (top >= 0) break }
        if (top < 0) return 480f
        var sx = 0L; var n = 0
        for (y in top until min(top + 40, H)) for (x in 0 until W) if (solid[y * W + x]) { sx += x; n++ }
        return if (n > 0) sx.toFloat() / n else 480f
    }

    private fun boxMean(a: BooleanArray, x0: Int, x1: Int, y0: Int, y1: Int): Float {
        var n = 0; var hit = 0
        for (y in max(y0, 0) until min(y1, H)) for (x in max(x0, 0) until min(x1, W)) { n++; if (a[y * W + x]) hit++ }
        return if (n == 0) 0f else hit.toFloat() / n
    }

    /** Each digit's advance box must not be mostly behind the subject (nor its middle stem). */
    private fun slotsOk(c: Ctx, f: ClockType, text: String, x0: Float, capTop: Float): Boolean {
        val p = f.pens(text)
        val y0 = capTop.toInt(); val y1 = (capTop + ClockType.GSF_CAP * f.sizeDp).toInt()
        for (i in text.indices) {
            if (text[i] == ':') continue
            val a = x0 + p[i]
            val b = x0 + (if (i + 1 < text.length) p[i + 1] - f.track else p[text.length])
            if (a < 0 || b > W) return false
            val mid = (a + b) / 2; val hw = 0.15f * (b - a)
            if (boxMean(c.solid, a.toInt(), b.toInt(), y0, y1) > 0.55f) return false
            if (boxMean(c.solid, (mid - hw).toInt(), (mid + hw).toInt(), y0, y1) > 0.6f) return false
        }
        return true
    }

    private fun depth(c: Ctx): JSONObject? {
        val f = c.fonts.depth
        val base = DEPTH_CAP_TOP + f.cap
        val hx = headX(c.solid)
        for (cx in (300..660 step 10).sortedBy { abs(it - hx) }) {
            if (!c.shapes.all { s -> f.readable(c.solid, s, f.colonLeft(s, cx.toFloat()), base, 0.5f, c.places(s)) }) continue
            val x0 = f.colonLeft("00:00", cx.toFloat()); val w = f.width("00:00")
            val cov = boxMean(c.solid, x0.toInt(), (x0 + w).toInt(), DEPTH_CAP_TOP.toInt(), (DEPTH_CAP_TOP + ClockType.GSF_CAP * 232f).toInt())
            if (cov < 0.03f || cov > 0.45f) continue
            if (!c.shapes.all { s -> slotsOk(c, f, s, f.colonLeft(s, cx.toFloat()), DEPTH_CAP_TOP) }) continue
            // The white clock must read where the subject leaves it: not on glare, not on clutter.
            val free = ArrayList<Float>(); var b = 0f
            for (y in 65 until 231) for (x in max(x0.toInt(), 0) until min((x0 + w).toInt(), W)) {
                val i = y * W + x
                if (!c.solid[i]) { free += c.lum[i]; b += c.busy[i] }
            }
            if (free.isEmpty()) return null
            free.sort()
            if (free[(free.size * 0.75f).toInt().coerceAtMost(free.size - 1)] > 0.72f || b / free.size > 0.34f) return null
            return JSONObject().put("colon", cx)
        }
        return null
    }

    // ---- 01 wide ---------------------------------------------------------------------------

    private const val WIDE_CAP_TOP = 70f

    private fun depthWide(c: Ctx): JSONObject? {
        val hx = headX(c.solid)
        for (size in intArrayOf(176, 156, 140)) for (track in floatArrayOf(0.08f, 0.2f, 0.32f)) {
            val f = c.fonts.wide(size, track)
            val base = WIDE_CAP_TOP + f.cap
            for (cx in (300..660 step 10).sortedBy { abs(it - hx) }) {
                if (!c.shapes.all { s -> f.readable(c.solid, s, f.colonLeft(s, cx.toFloat()), base, 0.45f, c.places(s)) }) continue
                val x4 = f.colonLeft("00:00", cx.toFloat())
                if (x4 < 48f || x4 + f.width("00:00") > 912f) continue
                // White, or the picture's deep tone where white would vanish.
                val band = ArrayList<Int>()
                for (y in 70 until 196) for (x in 0 until W step 3) if (!c.solid[y * W + x]) band += c.inp.rgb[y * W + x]
                val deep = tone(c.inp.hue, 0.8f, 0.14f)
                val ink = if (contrast(band, deep) > contrast(band, Color.WHITE)) "deep" else "light"
                return JSONObject().put("size", size).put("track", track.toDouble()).put("colon", cx).put("ink", ink)
            }
        }
        return null
    }

    // ---- 06 Glass --------------------------------------------------------------------------

    private const val GLASS_BASE = 371f

    private fun glass(c: Ctx, left: Boolean): JSONObject? {
        val f = c.fonts.glass
        for (s in c.shapes) {
            val w = f.width(s); val x0 = if (left) 58f else W - 58f - w
            if (!f.readable(c.solid, s, x0, GLASS_BASE, 0.4f, c.places(s))) return null
        }
        val w = f.width("00:00"); val x0 = if (left) 58f else W - 58f - w
        var n = 0; var l = 0f
        for (y in (GLASS_BASE - f.cap).toInt() until GLASS_BASE.toInt()) for (x in x0.toInt() until min((x0 + w).toInt(), W)) { n++; l += c.lum[y * W + x] }
        if (n == 0 || l / n > 0.5f) return null
        return JSONObject().put("left", left)
    }

    // ---- 07c Stacked on the free side --------------------------------------------------------

    private fun stackedFree(c: Ctx, left: Boolean): JSONObject? {
        // 07c dims everything but the cast: a soft cut-out edge would glow as a smear round the people.
        if (c.inp.mask.unsure > 0.45f) return null
        val f = c.fonts.stacked(100)
        val w = f.width("00"); val x0 = if (left) 64f else W - 64f - w
        val hours = if (c.inp.h24) listOf("00" to listOf("012", "0123456789")) else listOf("0" to listOf("123456789"), "00" to listOf("1", "012"))
        for ((rows, base) in listOf(hours to 236f, listOf("00" to listOf("012345", "0123456789")) to 456f)) {
            for ((t, pl) in rows) if (!f.readable(c.solid, t, x0 + (w - f.width(t)), base, 0.5f, pl)) return null
        }
        // Only over a calm part of the picture (a sky, a wall).
        var n = 0; var b = 0f
        val inside = ArrayList<Int>(); val ground = ArrayList<Int>()
        for (y in 48 until 456) for (x in x0.toInt() until min((x0 + w).toInt(), W)) {
            val i = y * W + x
            if (!c.solid[i]) { n++; b += c.busy[i]; if ((x + y) % 3 == 0) ground += c.inp.rgb[i] }
            if ((x + y) % 3 == 0) inside += c.inp.rgb[i]
        }
        if (n == 0 || b / n > 0.15f) return null
        // The digits must stand clear of the dimmed ground: lift the picture fill until 4.5:1.
        val bg = ground.map { dimmed(it) }
        val bgL = median(bg.map { relLum(it) })
        var lift = 1f
        while (lift < 2.5f) {
            val fl = median(inside.map { relLum(scaled(it, lift, 18f * lift)) })
            if ((fl + 0.05f) / (bgL + 0.05f) >= 4.5f) break
            lift += 0.1f
        }
        return JSONObject().put("left", left).put("x0", x0.toDouble()).put("lift", lift.toDouble())
    }

    private fun dimmed(c: Int): Int = Color.rgb(
        (((c shr 16) and 255) * 0.34f + 6 * 0.66f).toInt(), (((c shr 8) and 255) * 0.34f + 10 * 0.66f).toInt(), ((c and 255) * 0.34f + 12 * 0.66f).toInt(),
    )

    private fun scaled(c: Int, k: Float, add: Float): Int = Color.rgb(
        (((c shr 16) and 255) * k + add).coerceIn(0f, 255f).toInt(), (((c shr 8) and 255) * k + add).coerceIn(0f, 255f).toInt(),
        ((c and 255) * k + add).coerceIn(0f, 255f).toInt(),
    )

    // ---- 07b Expressive ----------------------------------------------------------------------

    private const val EX_MARGIN = 58f
    private const val EX_CAP_TOP = 104f
    private const val EX_BOTTOM_BASE = 490f
    private const val EX_FRONT_COV = 0.18

    /**
     * Where 07b's title logo goes: the calmest free corner (not the clock's or the pill's), clear
     * of the cast and readable on its ground. Returns [x, y, w, h] plus a halo when the ground is
     * close to the logo's own lightness (-1 dark halo, 1 light halo, 0 none).
     */
    private fun exLogo(c: Ctx, pos: Char, logo: Bitmap, logoL: Float): JSONArray {
        val s = min(EX_LOGO_W / logo.width, EX_LOGO_H / logo.height)
        val w = logo.width * s; val h = logo.height * s
        val bottom = H - 36f - h; val right = W - 58f - w
        val spots = when (pos) {
            'L' -> listOf(58f to bottom, right to bottom, right to 36f)
            'R' -> listOf(58f to bottom, right to bottom, 58f to 36f)
            'C' -> listOf(58f to 36f, right to 36f)
            else -> listOf(58f to bottom, right to bottom)
        }
        var best = spots[0]; var bestCost = Float.MAX_VALUE; var bestGround = 0.5f
        for ((x, y) in spots) {
            val x0 = x.toInt(); val x1 = (x + w).toInt(); val y0 = y.toInt(); val y1 = (y + h).toInt()
            var n = 0; var b = 0f; var sub = 0; val gl = ArrayList<Float>()
            for (yy in max(y0, 0) until min(y1, H)) for (xx in max(x0, 0) until min(x1, W)) {
                val i = yy * W + xx
                n++; b += c.busy[i]; if (c.raw[i]) sub++ else gl += c.lum[i]
            }
            if (n == 0) continue
            val ground = if (gl.isEmpty()) 0.5f else median(gl)
            val cost = b / n + 2f * sub / n + if (abs(ground - logoL) < 0.3f) 0.6f else 0f
            if (cost < bestCost) { bestCost = cost; best = x to y; bestGround = ground }
        }
        val halo = if (abs(bestGround - logoL) >= 0.3f) 0 else if (logoL > 0.5f) -1 else 1
        return JSONArray().put(best.first.toDouble()).put(best.second.toDouble()).put(w.toDouble()).put(h.toDouble()).put(halo)
    }
    private const val EX_LOGO_W = 200f
    private const val EX_LOGO_H = 64f

    private fun expressive(c: Ctx, pos: Char): JSONObject? {
        val f = c.fonts.expressive
        val solid = c.solid
        return when (pos) {
            'H' -> {
                // Between one small figure and what it looks at: centred on its head, the head in front.
                val comp = c.inp.mask.composition
                if (comp.area > 0.06f || comp.top < 170 || pieces(solid) > 1) return null
                val hx = headX(solid)
                for (dy in intArrayOf(26, 12, 40, 0)) expressiveAt(c, f, 'H', solid, solid, hx, comp.top + dy.toFloat())?.let { return it }
                null
            }
            'C' -> {
                // Bottom centre: in front of the lower bodies, never over a head.
                var ymin = H; var ymax = -1
                for (i in solid.indices) if (solid[i]) { val y = i / W; if (y < ymin) ymin = y; if (y > ymax) ymax = y }
                if (ymax >= 0 && EX_BOTTOM_BASE - f.cap - 8 < ymin + 0.35f * (ymax - ymin)) return null
                expressiveAt(c, f, 'C', BooleanArray(N), solid, 480f, EX_BOTTOM_BASE)?.put("front", true)
            }
            // At the top: behind the cast. A thin edge of the cast that would hide a digit at some
            // hour (Fallout's armour at 10-12 o'clock) puts the clock in front of the cast instead,
            // when little of it is under the clock and the ground is the light calm one 07b wants.
            else -> expressiveAt(c, f, pos, solid, solid, 0f, EX_CAP_TOP + f.cap)
                ?: expressiveAt(c, f, pos, BooleanArray(N), solid, 0f, EX_CAP_TOP + f.cap)
                    ?.takeIf { it.optDouble("cov") <= EX_FRONT_COV && it.optBoolean("light") }?.put("front", true)
        }
    }

    private fun expressiveAt(c: Ctx, f: ClockType, pos: Char, inkMask: BooleanArray, real: BooleanArray, cx: Float, base: Float): JSONObject? {
        val seen = HashMap<Long, Float>()
        var xmin = Float.MAX_VALUE; var wmax = 0f
        for (t in c.times) {
            val p = f.pens(t); val w = p[t.length]
            wmax = max(wmax, w)
            val x0 = when (pos) {
                'H' -> (cx - w / 2).coerceIn(EX_MARGIN, W - EX_MARGIN - w)
                'C' -> (W - w) / 2
                'L' -> EX_MARGIN
                else -> W - EX_MARGIN - w
            }
            xmin = min(xmin, x0)
            for (i in t.indices) {
                val ch = t[i]
                if (ch == ':') continue
                val x = (x0 + p[i]).roundToInt()
                val key = (ch.code.toLong() shl 32) or (x.toLong() and 0xFFFFFFFFL)
                val h = seen.getOrPut(key) { f.hidden(inkMask, ch, x.toFloat(), base) }
                if (h > 0.5f) return null
            }
        }
        val x0 = xmin
        val w = if (pos == 'R') W - EX_MARGIN - xmin else wmax
        val y0 = (base - f.cap).toInt(); val y1 = base.toInt()
        val cov = boxMean(real, x0.toInt(), (x0 + w).toInt(), y0, y1)
        val room = 1f - boxMean(real, x0.toInt() - 40, (x0 + w).toInt() + 40, y0 - 20, y1 + 20)
        var n = 0; var b = 0f
        val ground = ArrayList<Int>(); val gl = ArrayList<Float>()
        for (y in max(y0, 0) until min(y1, H)) for (x in max(x0.toInt(), 0) until min((x0 + w).toInt(), W)) {
            val i = y * W + x
            if (real[i]) continue
            n++; b += c.busy[i]; gl += c.lum[i]
            if ((x + y) % 2 == 0) ground += c.inp.rgb[i]
        }
        val busy = if (n > 0) b / n else 1f
        val lum = if (gl.isNotEmpty()) median(gl) else 0f
        val (hue, deep) = expressiveColour(c, ground)
        return JSONObject().put("pos", pos.toString()).put("x0", x0.toDouble()).put("base", base.toDouble()).put("cx", cx.toDouble())
            .put("cov", cov.toDouble()).put("room", room.toDouble()).put("busy", busy.toDouble()).put("lum", lum.toDouble())
            .put("light", lum >= 0.55f && busy <= 0.22f).put("hue", hue.toDouble()).put("deep", deep)
    }

    /**
     * 07b's colour: playful films take the art's signature colour (Barbie's pink: the biggest vivid
     * hue that isn't the ground's); others the subject's strongest colour (Fallout's vault blue);
     * else the ground's complement. Deep tones on light ground, light tones on dark.
     */
    private fun expressiveColour(c: Ctx, ground: List<Int>): Pair<Float, Boolean> {
        val gL = if (ground.isEmpty()) 0.5f else median(ground.map { relLum(it) })
        val gm = medianColour(ground)
        val hsv = FloatArray(3)
        Color.colorToHSV(gm, hsv)
        val groundHue = hsv[0]
        var hue: Float? = null
        if (c.voice == Voice.PLAYFUL) {
            val bins = IntArray(24); var n = 0
            for (i in 0 until N step 7) {
                val p = c.inp.rgb[i]
                val r = (p shr 16) and 255; val g = (p shr 8) and 255; val bl = p and 255
                val mx = max(r, max(g, bl)); val mn = min(r, min(g, bl))
                if (mx - mn <= 89 || mx <= 114) continue
                Color.colorToHSV(p, hsv)
                val d = abs(((hsv[0] - groundHue) + 540f) % 360f - 180f)
                if (d <= 40f) continue
                bins[(hsv[0] / 15f).toInt().coerceIn(0, 23)]++; n++
            }
            if (n > 100) hue = bins.indices.maxBy { bins[it] } * 15f + 7.5f
        }
        if (hue == null) {
            val sub = ArrayList<Int>()
            for (i in 0 until N step 3) if (c.solid[i]) sub += c.inp.rgb[i]
            if (sub.size > 170) {
                val chroma = sub.map { p -> val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255; max(r, max(g, b)) - min(r, min(g, b)) }
                val cut = chroma.sorted()[(chroma.size * 0.9f).toInt().coerceAtMost(chroma.size - 1)]
                var hx = 0.0; var hy = 0.0; var cs = 0f; var k = 0
                for (j in sub.indices) if (chroma[j] >= cut) {
                    Color.colorToHSV(sub[j], hsv)
                    hx += kotlin.math.cos(Math.toRadians(hsv[0].toDouble())); hy += kotlin.math.sin(Math.toRadians(hsv[0].toDouble()))
                    cs += chroma[j] / 255f; k++
                }
                if (k > 0 && cs / k > 0.25f) hue = ((Math.toDegrees(kotlin.math.atan2(hy, hx)) + 360) % 360).toFloat()
            }
        }
        return (hue ?: ((groundHue + 180f) % 360f)) to (gL > 0.35f)
    }

    // ---- 03b Cover ---------------------------------------------------------------------------

    /** Where the 03b logo goes: at most 760x200 dp, 44 dp from the top, centred on its letters. */
    fun logoBox(logo: Bitmap, lettersCenter: Float): FloatArray {
        val k = min(760f / logo.width, 200f / logo.height)
        val w = logo.width * k; val h = logo.height * k
        return floatArrayOf(480f - lettersCenter * w, 44f, w, h)
    }

    /** The middle of the logo's letters (0..1 of its width): a thin flare or underline doesn't count. */
    fun lettersCenter(logo: Bitmap): Float {
        val w = logo.width; val h = logo.height
        val px = IntArray(w * h)
        logo.getPixels(px, 0, w, 0, 0, w, h)
        val col = FloatArray(w)
        for (i in px.indices) col[i % w] += (px[i] ushr 24) / 255f
        val peak = col.max()
        var a = 0; var b = w - 1
        while (a < w && col[a] <= 0.15f * peak) a++
        while (b > a && col[b] <= 0.15f * peak) b--
        return (a + b) / 2f / w
    }

    private fun coverLogo(c: Ctx, logo: Bitmap): JSONObject? {
        val lc = lettersCenter(logo)
        val box = logoBox(logo, lc)
        val x0 = box[0].roundToInt(); val y0 = box[1].roundToInt(); val w = box[2].roundToInt(); val h = box[3].roundToInt()
        if (w <= 4 || h <= 4) return null
        val scaled = Bitmap.createScaledBitmap(logo, w, h, true)
        val a = IntArray(w * h)
        scaled.getPixels(a, 0, w, 0, 0, w, h)
        if (scaled !== logo) scaled.recycle()
        var ink = 0; var hid = 0; var lead = 0; var leadHid = 0
        var rect = 0; var hot = 0; var lsum = 0f
        for (y in 0 until h) for (x in 0 until w) {
            val xx = x0 + x; val yy = y0 + y
            if (xx !in 0 until W || yy !in 0 until H) continue
            val i = yy * W + xx
            val sub = c.solid[i]
            if ((a[y * w + x] ushr 24) > 110) {
                ink++; if (sub) hid++
                if (x < w / 5) { lead++; if (sub) leadHid++ }
            }
            rect++; lsum += c.lum[i]
            if (!sub && hotAt(c, i)) hot++
        }
        if (lead > 0 && leadHid.toFloat() / lead > 0.4f) return null
        // The art may already carry the title's emblem where the logo would go (The Dark Knight's
        // burning bat), concentrated there: then the art is the masthead and nothing is pasted.
        val emblem = if (rect > 0) hot.toFloat() / rect else 0f
        var restN = 0; var restHot = 0
        for (yy in min(y0 + h, H) until H) for (xx in 0 until W step 2) { restN++; if (hotAt(c, yy * W + xx)) restHot++ }
        val rest = if (restN > 0) restHot.toFloat() / restN else 0f
        if (emblem > 0.06f && emblem > 3 * rest) return JSONObject().put("kind", "emblem")
        val share = if (ink > 0) hid.toFloat() / ink else 0f
        if (share < 0.03f || share > 0.2f) return null
        // A light sky gets a soft shade behind the title so its own colours read.
        return JSONObject().put("kind", "logo").put("lc", lc.toDouble()).put("light", rect > 0 && lsum / rect > 0.42f)
    }

    private fun hotAt(c: Ctx, i: Int): Boolean {
        val p = c.inp.rgb[i]
        val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
        val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
        return mx > 153 && (mx - mn) > 0.55f * mx && c.busy[i] > 0.35f
    }

    /** The typeset masthead behind the cast: every letter readable, the first one mostly, 3-35% hidden. */
    private fun coverType(c: Ctx, title: String): JSONObject? {
        val text = Masthead.split(title).first
        if (text.isBlank()) return null
        // Checked in the masthead's reference cut (wght 380, as the layouts were tuned); drawn in the voice's own cut.
        val size = min(164f, 880f / (c.fonts.mastCheck(100).width(text) / 100f)).toInt()
        if (size < 96) return null
        val f = c.fonts.mastCheck(size)
        val left = (W - f.width(text)) / 2f
        val base = 58f + f.cap
        val p = f.pens(text)
        var tot = 0; var hid = 0; var first = true
        val under = ArrayList<Int>()
        for (i in text.indices) {
            val ch = text[i]
            if (ch == ' ') continue
            val ink = f.ink(ch)
            if (ink.isEmpty()) continue
            val ox = (left + p[i]).roundToInt(); val oy = base.roundToInt()
            var h = 0
            for (q in ink) {
                val xx = ox + (q shl 16 shr 16); val yy = oy + (q shr 16)
                if (xx !in 0 until W || yy !in 0 until H) return null
                val idx = yy * W + xx
                if (c.solid[idx]) h++ else if ((xx + yy) % 2 == 0) under += c.inp.rgb[idx]
            }
            val frac = h.toFloat() / ink.size
            if (frac > 0.95f || (first && frac > 0.5f)) return null
            first = false
            tot += ink.size; hid += h
        }
        val share = if (tot > 0) hid.toFloat() / tot else 0f
        if (share < 0.03f || share > 0.35f) return null
        // The title takes whichever of the picture's two tones stands out more from what is behind its letters.
        val light = if (c.inp.sat < 0.12f) tone(c.inp.hue, 0.15f, 0.92f) else tone(c.inp.hue, 1f, 0.80f)
        val deep = tone(c.inp.hue, 0.75f, 0.13f)
        val tint = if (contrast(under, deep) > contrast(under, light)) "deep" else "light"
        return JSONObject().put("kind", "type").put("tint", tint)
    }

    // ---- painted-in titles, the poster corner, Window's cover --------------------------------

    /** The art's "subject" is the title's own logo painted in: a wide blob in the logo's colours. */
    private fun baked(c: Ctx, logo: Bitmap): Boolean {
        val lw = min(logo.width, 200); val lh = max(1, logo.height * lw / logo.width)
        val small = Bitmap.createScaledBitmap(logo, lw, lh, true)
        val lp = IntArray(lw * lh)
        small.getPixels(lp, 0, lw, 0, 0, lw, lh)
        if (small !== logo) small.recycle()
        val (h1, c1) = hueHist(lp.indices.map { lp[it] }, lp.indices.map { (lp[it] ushr 24) / 255f })
        if (c1 <= 0.5f) return false
        var best = 0f
        forEachPiece(c.raw) { members, n, x0, y0, x1, y1 ->
            if (n < 0.003f * N || (x1 - x0 + 1) < 1.8f * (y1 - y0 + 1)) return@forEachPiece
            val cols = ArrayList<Int>(n / 2 + 1)
            for (k in 0 until n step 2) cols += c.inp.rgb[members[k]]
            val (h2, c2) = hueHist(cols, null)
            if (c2 > 0.5f) best = max(best, h1.indices.sumOf { min(h1[it], h2[it]).toDouble() }.toFloat())
        }
        return best > 0.35f
    }

    private fun hueHist(px: List<Int>, w: List<Float>?): Pair<FloatArray, Float> {
        val bins = FloatArray(18); val hsv = FloatArray(3)
        var tot = 0f; var colourful = 0f
        for (k in px.indices) {
            val wt = w?.get(k) ?: 1f
            if (wt <= 0f) continue
            tot += wt
            Color.colorToHSV(px[k], hsv)
            if (hsv[1] > 0.25f && hsv[2] > 0.2f) {
                bins[(hsv[0] / 20f).toInt().coerceIn(0, 17)] += wt; colourful += wt
            }
        }
        if (colourful > 0f) for (i in bins.indices) bins[i] /= colourful
        return bins to (if (tot > 0f) colourful / tot else 0f)
    }

    private fun quietCorner(c: Ctx): String {
        fun cost(x0: Int, x1: Int): Float {
            var n = 0; var b = 0f; var s = 0
            for (y in 30 until 170) for (x in x0 until x1) { val i = y * W + x; n++; b += c.busy[i]; if (c.raw[i]) s++ }
            return b / n + 2f * s / n
        }
        return if (cost(40, 380) <= cost(580, 920)) "L" else "R"
    }

    /** How much of the 02b clock the subject covers (it may stand in front only while the clock reads). */
    private fun winCover(c: Ctx): Float {
        val f = c.fonts.window
        val w = f.width("00:00"); val x0 = ((W - w) / 2).toInt()
        return boxMean(c.solid, x0, (x0 + w).toInt(), (337 - 0.727f * 300).toInt(), 337)
    }

    /** One-colour logos that would vanish on the ground get drawn in light or dark ink instead. */
    private fun logoInfo(logo: Bitmap, out: JSONObject) {
        val lw = min(logo.width, 200); val lh = max(1, logo.height * lw / logo.width)
        val small = Bitmap.createScaledBitmap(logo, lw, lh, true)
        val px = IntArray(lw * lh)
        small.getPixels(px, 0, lw, 0, 0, lw, lh)
        if (small !== logo) small.recycle()
        var sa = 0.0; var sl = 0.0; var sll = 0.0; var r = 0.0; var g = 0.0; var b = 0.0
        for (p in px) {
            val a = (p ushr 24) / 255.0
            if (a <= 0) continue
            val l = (0.2126 * ((p shr 16) and 255) + 0.7152 * ((p shr 8) and 255) + 0.0722 * (p and 255)) / 255.0
            sa += a; sl += a * l; sll += a * l * l
            r += a * ((p shr 16) and 255); g += a * ((p shr 8) and 255); b += a * (p and 255)
        }
        if (sa <= 0) return
        val mean = sl / sa
        val sd = sqrt(max(0.0, sll / sa - mean * mean))
        val ink = Color.rgb((r / sa).toInt(), (g / sa).toInt(), (b / sa).toInt())
        out.put("logoMono", sd < 0.15).put("logoL", relLum(ink).toDouble())
    }

    // ---- small helpers -------------------------------------------------------------------------

    private fun pieces(m: BooleanArray): Int {
        var n = 0
        forEachPiece(m) { _, _, _, _, _, _ -> n++ }
        return n
    }

    /** Calls [block] for each 4-connected piece of [m]: its members, count and bounds. */
    private inline fun forEachPiece(m: BooleanArray, block: (IntArray, Int, Int, Int, Int, Int) -> Unit) {
        val seen = BooleanArray(N)
        val stack = IntArray(N)
        val members = IntArray(N)
        for (start in 0 until N) {
            if (!m[start] || seen[start]) continue
            var sp = 0; var n = 0
            var x0 = W; var y0 = H; var x1 = -1; var y1 = -1
            stack[sp++] = start; seen[start] = true
            while (sp > 0) {
                val i = stack[--sp]
                members[n++] = i
                val x = i % W; val y = i / W
                if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y
                if (x > 0 && m[i - 1] && !seen[i - 1]) { seen[i - 1] = true; stack[sp++] = i - 1 }
                if (x < W - 1 && m[i + 1] && !seen[i + 1]) { seen[i + 1] = true; stack[sp++] = i + 1 }
                if (y > 0 && m[i - W] && !seen[i - W]) { seen[i - W] = true; stack[sp++] = i - W }
                if (y < H - 1 && m[i + W] && !seen[i + W]) { seen[i + W] = true; stack[sp++] = i + W }
            }
            block(members, n, x0, y0, x1, y1)
        }
    }

    private fun median(v: List<Float>): Float {
        if (v.isEmpty()) return 0f
        val s = v.sorted()
        return s[s.size / 2]
    }

    private fun medianColour(px: List<Int>): Int {
        if (px.isEmpty()) return Color.GRAY
        fun ch(shift: Int) = px.map { (it shr shift) and 255 }.sorted()[px.size / 2]
        return Color.rgb(ch(16), ch(8), ch(0))
    }

    /** WCAG relative luminance. */
    fun relLum(c: Int): Float {
        fun lin(v: Int): Float { val s = v / 255f; return if (s <= 0.04045f) s / 12.92f else ((s + 0.055f) / 1.055f).pow(2.4f) }
        return 0.2126f * lin((c shr 16) and 255) + 0.7152f * lin((c shr 8) and 255) + 0.0722f * lin(c and 255)
    }

    /** WCAG contrast of [ink] against the median of [region]. */
    private fun contrast(region: List<Int>, ink: Int): Float {
        val bg = median(region.map { relLum(it) })
        val l = relLum(ink)
        return (max(l, bg) + 0.05f) / (min(l, bg) + 0.05f)
    }

    /** A tone of [hue] (HSL), as the layouts draw it. */
    fun tone(hue: Float, s: Float, l: Float): Int {
        val h = ((hue % 360f) + 360f) % 360f
        val cc = (1 - abs(2 * l - 1)) * s
        val x = cc * (1 - abs((h / 60f) % 2 - 1))
        val m = l - cc / 2
        val (r, g, b) = when {
            h < 60 -> Triple(cc, x, 0f); h < 120 -> Triple(x, cc, 0f); h < 180 -> Triple(0f, cc, x)
            h < 240 -> Triple(0f, x, cc); h < 300 -> Triple(x, 0f, cc); else -> Triple(cc, 0f, x)
        }
        return Color.rgb(((r + m) * 255).roundToInt().coerceIn(0, 255), ((g + m) * 255).roundToInt().coerceIn(0, 255), ((b + m) * 255).roundToInt().coerceIn(0, 255))
    }

    // ---- the choice at each showing --------------------------------------------------------------

    private val FAMILIES = mapOf(
        Voice.DARK to setOf(ArtLayout.DEPTH, ArtLayout.DEPTH_WIDE, ArtLayout.GLASS, ArtLayout.STACKED, ArtLayout.WINDOW, ArtLayout.COVER, ArtLayout.POSTER, ArtLayout.CLIP),
        Voice.EPIC to setOf(ArtLayout.DEPTH, ArtLayout.DEPTH_WIDE, ArtLayout.GLASS, ArtLayout.STACKED, ArtLayout.WINDOW, ArtLayout.COVER, ArtLayout.POSTER, ArtLayout.CLIP, ArtLayout.EXPRESSIVE),
        Voice.CLASSIC to setOf(ArtLayout.DEPTH, ArtLayout.DEPTH_WIDE, ArtLayout.WINDOW, ArtLayout.COVER, ArtLayout.POSTER, ArtLayout.CLIP, ArtLayout.ANALOG, ArtLayout.EXPRESSIVE),
        Voice.PLAYFUL to setOf(ArtLayout.EXPRESSIVE, ArtLayout.STACKED, ArtLayout.ANALOG, ArtLayout.COVER, ArtLayout.POSTER, ArtLayout.WINDOW, ArtLayout.CLIP),
    )
    private const val FILL_MIN = 0.42

    /**
     * This showing's layout: every family the art allows gets a score (the rules worked out on the
     * reference art), the genre group keeps the families that suit it, the best one wins. The one
     * shown last time only loses a near-tie.
     */
    fun choose(fits: JSONObject?, ana: JSONObject?, title: String?, last: ArtPlan?): ArtPlan {
        val f = fits ?: JSONObject()
        val voice = runCatching { Voice.valueOf(f.optString("voice")) }.getOrDefault(Voice.CLASSIC)
        if (f.optBoolean("baked")) return ArtPlan(ArtLayout.POSTER, f.optString("corner", "R").first(), f)
        val side = f.optString("side", "CENTER")
        val usable = f.optBoolean("usable")
        val o = ArrayList<Pair<ArtPlan, Float>>()
        f.optJSONObject("cover")?.let { cv ->
            o += ArtPlan(ArtLayout.COVER, 'K', cv) to (if (cv.optString("kind") == "type") 0.93f else 0.96f)
        }
        f.optJSONObject("depth")?.let { o += ArtPlan(ArtLayout.DEPTH, 'C', it) to 0.98f }
        for (pos in listOf('L', 'R', 'C', 'H')) {
            val ex = f.optJSONObject("ex$pos") ?: continue
            if (pos in "CH" && voice != Voice.PLAYFUL) continue
            if (pos == 'H') { o += ArtPlan(ArtLayout.EXPRESSIVE, 'H', ex) to 0.978f; continue }
            val away = pos == 'C' || side == "CENTER" || (side == "RIGHT" && pos == 'L') || (side == "LEFT" && pos == 'R')
            val light = ex.optBoolean("light")
            var sc = when {
                light && away -> 0.975f
                voice == Voice.PLAYFUL && away -> 0.965f
                ex.optDouble("lum") < 0.45 && voice == Voice.DARK -> 0.6f
                away -> 0.88f
                else -> 0.7f
            }
            sc -= 0.03f * ex.optDouble("busy").toFloat() + 0.02f * (1f - ex.optDouble("room").toFloat())
            if (pos == 'C') {
                val calmTop = listOf("exL", "exR").any { k -> f.optJSONObject(k)?.let { it.optDouble("busy") <= 0.4 } == true }
                sc -= if (calmTop) 0.02f else -0.02f
            }
            o += ArtPlan(ArtLayout.EXPRESSIVE, pos, ex) to sc
        }
        val win = ana?.optDouble("win", 0.0) ?: 0.0
        if (win >= FILL_MIN) o += windowPlan(f) to (0.35f + 0.4f * ((win - FILL_MIN) / (1 - FILL_MIN)).toFloat())
        for (s in listOf('L', 'R')) {
            val fill = ana?.optDouble("clip$s", 0.0) ?: 0.0
            val txt = ana?.optDouble("clip${s}Text", 9.0) ?: 9.0
            if (fill >= FILL_MIN && txt < 0.5) o += ArtPlan(ArtLayout.CLIP, s) to (0.1f + 0.2f * ((fill - FILL_MIN) / (1 - FILL_MIN)).toFloat())
        }
        val mastFill = ana?.optDouble("mastFill", 0.0) ?: 0.0
        if (title != null && Masthead.layout(title) != null && !f.has("cover") && mastFill >= FILL_MIN) {
            o += ArtPlan(ArtLayout.COVER, 'F') to (0.3f + 0.4f * ((mastFill - FILL_MIN) / (1 - FILL_MIN)).toFloat())
        }
        f.optJSONObject("wide")?.let { o += ArtPlan(ArtLayout.DEPTH_WIDE, 'C', it) to 0.94f }
        f.optJSONObject("stack")?.let { o += ArtPlan(ArtLayout.STACKED, if (it.optBoolean("left")) 'L' else 'R', it) to 0.945f }
        for (s in listOf('L', 'R')) f.optJSONObject("gl$s")?.let { o += ArtPlan(ArtLayout.GLASS, s, it) to 0.95f }
        if ((side == "CENTER" || usable) && listOf("depth", "cover", "stack", "wide").none { f.has(it) } && win >= FILL_MIN) {
            o += windowPlan(f) to 0.8f
        }
        // Crowded or soft-edged off-centre pictures: the card shows the picture whole.
        val cin = min(ana?.optDouble("cinL", 9.0) ?: 9.0, ana?.optDouble("cinR", 9.0) ?: 9.0)
        val nothing = listOf("depth", "cover", "stack", "exL", "exR", "glL", "glR").none { f.has(it) }
        o += ArtPlan(ArtLayout.ANALOG) to (if (side != "CENTER" && nothing && cin > 0.3) 0.8f else 0.3f)

        val fam = FAMILIES.getValue(voice)
        val kept = o.filter { (p, _) ->
            p.layout in fam && (p.layout != ArtLayout.EXPRESSIVE || voice == Voice.PLAYFUL || p.fit.optBoolean("light"))
        }.ifEmpty { listOf(ArtPlan(ArtLayout.ANALOG) to 0.3f) }
        val best = kept.maxOf { it.second }
        return kept.filter { it.second >= best - 0.012f }
            .maxBy { (p, q) -> q - (if (p == last) 0.015f else 0f) }.first
    }

    private fun windowPlan(f: JSONObject): ArtPlan {
        // A crisp cut-out that leaves the clock readable stands in front of it.
        val front = f.optBoolean("usable") && f.optDouble("unsure", 1.0) <= 0.5 && f.optDouble("winCov", 1.0) <= 0.42
        return ArtPlan(ArtLayout.WINDOW, 'C', JSONObject().put("castFront", front))
    }
}
