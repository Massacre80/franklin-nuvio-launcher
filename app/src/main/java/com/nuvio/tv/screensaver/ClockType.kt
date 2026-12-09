package com.nuvio.tv.screensaver

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import com.nuvio.tv.R
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * One style of the screensaver's big type (a clock or a masthead), laid out glyph by glyph: each
 * character's own advance, plus [trackEm] after it, plus [colonPadEm] on both sides of a colon.
 * The planner (ArtPlanner, on the 960x540 layout) and the layouts (on screen) use the same pens,
 * so what the planner checked against the cut-out is exactly what is drawn.
 */
internal class ClockType(
    private val typeface: Typeface?,
    val axes: String,
    val sizeDp: Float,
    val trackEm: Float = 0f,
    val tnum: Boolean = true,
    val colonPadEm: Float = 0f,
    /** Cap height per em: Google Sans Flex 0.716, Inter 0.727. */
    val capEm: Float = GSF_CAP,
) {
    private val measure = paint(1f)
    private val advances = HashMap<Char, Float>()
    private val inks = HashMap<Char, IntArray>()

    val track: Float get() = trackEm * sizeDp
    val pad: Float get() = colonPadEm * sizeDp
    val cap: Float get() = capEm * sizeDp

    /** A paint for this style at [scale] px per dp (the caller sets colour, shader, style). */
    fun paint(scale: Float): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = this@ClockType.typeface
        textSize = sizeDp * scale
        fontVariationSettings = axes
        if (tnum) fontFeatureSettings = "'tnum'"
    }

    @Synchronized
    fun advance(ch: Char): Float = advances.getOrPut(ch) { measure.measureText(ch.toString()) }

    /** Pen x of each character from the text's left edge (dp); the last entry is the width. */
    fun pens(text: String): FloatArray {
        val out = FloatArray(text.length + 1)
        var x = 0f
        for (i in text.indices) {
            val colon = text[i] == ':'
            if (colon) x += pad
            out[i] = x
            x += advance(text[i]) + track
            if (colon) x += pad
        }
        out[text.length] = if (text.isEmpty()) 0f else x - track
        return out
    }

    fun width(text: String): Float = pens(text)[text.length]

    /** Where [text] starts so the middle of its colon is at [cx]. */
    fun colonLeft(text: String, cx: Float): Float {
        val i = text.indexOf(':')
        if (i < 0) return cx - width(text) / 2f
        val p = pens(text)
        return cx - (p[i] + advance(':') / 2f)
    }

    /**
     * The layout pixels [ch] paints with its pen at (0, baseline 0), as packed (dx, dy) pairs in
     * dp: dx in the low 16 bits, dy in the high, both signed.
     */
    @Synchronized
    fun ink(ch: Char): IntArray = inks.getOrPut(ch) {
        val path = Path()
        measure.getTextPath(ch.toString(), 0, 1, 0f, 0f, path)
        val b = RectF()
        path.computeBounds(b, true)
        val bx = floor(b.left).toInt(); val by = floor(b.top).toInt()
        val bw = ceil(b.right).toInt() - bx + 1; val bh = ceil(b.bottom).toInt() - by + 1
        if (bw <= 1 || bh <= 1) return@getOrPut IntArray(0)
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ALPHA_8)
        Canvas(bmp).apply { translate(-bx.toFloat(), -by.toFloat()) }.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG))
        val stride = bmp.rowBytes
        val px = ByteArray(stride * bh)
        bmp.copyPixelsToBuffer(java.nio.ByteBuffer.wrap(px))
        bmp.recycle()
        val out = IntArray(bw * bh)
        var n = 0
        for (y in 0 until bh) for (x in 0 until bw) {
            if ((px[y * stride + x].toInt() and 0xFF) < 110) continue
            out[n++] = ((by + y) shl 16) or ((bx + x) and 0xFFFF)
        }
        out.copyOf(n)
    }

    /**
     * How much of [ch] (pen at [x], baseline [base], layout dp) the subject hides, 0..1; 1 when any
     * of it would fall off the layout.
     */
    fun hidden(solid: BooleanArray, ch: Char, x: Float, base: Float): Float {
        val ink = ink(ch)
        if (ink.isEmpty()) return 0f
        val ox = x.roundToInt(); val oy = base.roundToInt()
        var hit = 0
        for (p in ink) {
            val xx = ox + (p shl 16 shr 16)
            val yy = oy + (p shr 16)
            if (xx < 0 || xx >= SubjectMask.W || yy < 0 || yy >= SubjectMask.H) return 1f
            if (solid[yy * SubjectMask.W + xx]) hit++
        }
        return hit.toFloat() / ink.size
    }

    /**
     * True when every digit [text] could show stays readable: for each digit place, every digit in
     * [places] (what that place can really show) is at most [lim] hidden. [text] gives the shape
     * ("0:00", "00:00", "00"); its left edge is at [x0].
     */
    fun readable(solid: BooleanArray, text: String, x0: Float, base: Float, lim: Float, places: List<String>): Boolean {
        val p = pens(text)
        var k = 0
        for (i in text.indices) {
            if (text[i] == ':') continue
            val digits = places.getOrNull(k++) ?: "0123456789"
            for (d in digits) if (hidden(solid, d, x0 + p[i], base) > lim) return false
        }
        return true
    }

    /** Draws [text] with its left edge at [left] and baseline [baseline] (px), [scale] px per dp. */
    fun draw(canvas: Canvas, text: String, left: Float, baseline: Float, scale: Float, paint: Paint) {
        val p = pens(text)
        for (i in text.indices) canvas.drawText(text, i, i + 1, left + p[i] * scale, baseline, paint)
    }

    companion object {
        const val GSF_CAP = 0.716f
        const val INTER_CAP = 0.727f
    }
}

/** The typefaces and every clock style of the layouts (one set per process). */
internal class ClockFonts private constructor(context: Context) {
    val gsf: Typeface? = runCatching { ResourcesCompat.getFont(context, R.font.google_sans_flex) }.getOrNull()
    val inter: Typeface? = runCatching { ResourcesCompat.getFont(context, R.font.inter_variable) }.getOrNull()

    private fun g(axes: String, size: Float, track: Float, tnum: Boolean = true, pad: Float = 0f) =
        ClockType(gsf, axes, size, track, tnum, pad, ClockType.GSF_CAP)
    private fun i(axes: String, size: Float, track: Float) = ClockType(inter, axes, size, track, true, 0f, ClockType.INTER_CAP)

    /** 01 Depth: light Inter Display, the subject's head in front of it. */
    val depth = i("'wght' 300, 'opsz' 32", 232f, -0.02f)
    /** 02b Window: heavy Inter Display filled with the picture. */
    val window = i("'wght' 760, 'opsz' 32", 300f, -0.04f)
    /** 02b Window for playful films: heavy rounded Google Sans Flex. */
    val windowPlayful = g("'wght' 800, 'ROND' 100, 'opsz' 144", 300f, -0.04f)
    /** 06 Glass: tall, condensed, square. */
    val glass = g("'wght' 300, 'wdth' 25, 'ROND' 0, 'opsz' 144", 384f, 0f)
    /** 07b Expressive: heavy round tonal clock, proportional figures, a small gap round the colon. */
    val expressive = g("'wght' 720, 'ROND' 100, 'opsz' 144", 206f, -0.045f, tnum = false, pad = 0.035f)
    /** Under the 03b logo or emblem: the wide clock (epic) or heavy Inter (dark films). */
    val coverWide = g("'wght' 460, 'wdth' 151, 'ROND' 0, 'opsz' 144", 132f, 0.08f)
    val coverDark = i("'wght' 760, 'opsz' 32", 150f, -0.03f)
    /** The poster's small corner clock. */
    val poster = i("'wght' 300, 'opsz' 32", 76f, -0.02f)

    private val wide = HashMap<Triple<Int, Float, Int>, ClockType>()
    private val stacks = HashMap<Int, ClockType>()
    private val mastheads = HashMap<Pair<Boolean, Int>, ClockType>()

    /** The wide Depth clock (masthead letterforms), opened up by [trackEm]. */
    @Synchronized
    fun wide(size: Int, trackEm: Float, weight: Int = 300): ClockType = wide.getOrPut(Triple(size, trackEm, weight)) {
        g("'wght' $weight, 'wdth' 151, 'ROND' 0, 'opsz' 144", size.toFloat(), trackEm)
    }

    /** 07c Stacked: heavy picture-filled digits; square for dark films, rounded for playful ones. */
    @Synchronized
    fun stacked(rond: Int): ClockType = stacks.getOrPut(rond) { g("'wght' 780, 'ROND' $rond, 'opsz' 144", 262f, -0.05f) }

    private val mastChecks = HashMap<Int, ClockType>()

    /** The masthead cut the planner checks letter visibility with. */
    @Synchronized
    fun mastCheck(sizeDp: Int): ClockType = mastChecks.getOrPut(sizeDp) { g("'wght' 380, 'wdth' 151, 'opsz' 144", sizeDp.toFloat(), 0.1f, tnum = false) }

    /** The 03b typeset masthead at [sizeDp]: chunky and round for playful films, wide and square otherwise. */
    @Synchronized
    fun masthead(playful: Boolean, sizeDp: Int): ClockType = mastheads.getOrPut(playful to sizeDp) {
        if (playful) g("'wght' 800, 'wdth' 125, 'ROND' 100, 'opsz' 144", sizeDp.toFloat(), 0.06f, tnum = false)
        else g("'wght' 640, 'wdth' 151, 'ROND' 0, 'opsz' 144", sizeDp.toFloat(), 0.06f, tnum = false)
    }

    companion object {
        @Volatile private var instance: ClockFonts? = null
        fun get(context: Context): ClockFonts = instance ?: synchronized(this) {
            instance ?: ClockFonts(context.applicationContext).also { instance = it }
        }
    }
}
