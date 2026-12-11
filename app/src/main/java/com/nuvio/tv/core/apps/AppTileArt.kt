package com.nuvio.tv.core.apps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache

data class AppTileVisual(
    val foreground: Bitmap?,
    val tintColor: Int,
    /** The logo is light (white or pastel): on a focused (white) tile it is drawn dark instead. */
    val lightLogo: Boolean = foreground?.let { AppTileArt.isLight(it) } ?: false,
)

/**
 * Launcher artwork & subtle 135-degree brand tint extractor matching Paper `03 · Home Launcher`.
 * Draws AdaptiveIconDrawable.foreground (or transparent legacy icon) borderless without any white box,
 * and computes a calm 16% brand-tinted graphite top-left gradient stop for `#23242B` tiles.
 */
object AppTileArt {
    private const val SIZE = 192
    private const val BASE_R = 0x23
    private const val BASE_G = 0x24
    private const val BASE_B = 0x2B

    private val visualCache = LruCache<String, AppTileVisual>(128)

    fun loadForegroundAndTint(context: Context, packageName: String): AppTileVisual {
        visualCache.get(packageName)?.let { return it }

        val visual = extractPackageVisual(context, packageName)

        visualCache.put(packageName, visual)
        return visual
    }

    private fun extractPackageVisual(context: Context, packageName: String): AppTileVisual {
        val pm = context.packageManager
        val drawable = runCatching {
            val intent = pm.getLeanbackLaunchIntentForPackage(packageName)
                ?: pm.getLaunchIntentForPackage(packageName)
            val component = intent?.component
            if (component != null) pm.getActivityIcon(component) else pm.getApplicationIcon(packageName)
        }.getOrNull() ?: runCatching { pm.getApplicationIcon(packageName) }.getOrNull()

        if (drawable == null) {
            return AppTileVisual(null, Color.rgb(BASE_R, BASE_G, BASE_B))
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && drawable is AdaptiveIconDrawable) {
            val fg = drawable.foreground?.let { layer ->
                val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                // 72dp safe zone inside 108dp adaptive icon: draw 1.5x centered so glyph fills cleanly
                val off = (SIZE * 0.25f).toInt()
                layer.setBounds(-off, -off, SIZE + off, SIZE + off)
                layer.draw(c)
                bmp
            }
            val fgAccent = fg?.let { sampleVibrantAccent(it) }
            val tintSource = fgAccent ?: drawable.background?.let { bgLayer ->
                val bgBmp = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
                val c = Canvas(bgBmp)
                bgLayer.setBounds(0, 0, 48, 48)
                bgLayer.draw(c)
                sampleVibrantAccent(bgBmp)
            }
            val tint = tintSource?.let { mixSubtleTint(it) } ?: Color.rgb(BASE_R, BASE_G, BASE_B)
            if (fg != null) {
                return AppTileVisual(normalize(fg), tint)
            }
        }

        // Legacy or non-adaptive drawable: render directly onto transparent canvas (no white box)
        val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        drawable.setBounds(0, 0, SIZE, SIZE)
        drawable.draw(c)
        val accent = sampleVibrantAccent(bmp)
        val tint = accent?.let { mixSubtleTint(it) } ?: Color.rgb(BASE_R, BASE_G, BASE_B)
        return AppTileVisual(normalize(bmp), tint)
    }

    /** Tile visual for an icon the user picked (icon pack or image file): the icon squared, tinted by its colour. */
    fun visualOf(icon: Bitmap): AppTileVisual {
        val art = prepare(icon)
        val tint = sampleVibrantAccent(art)?.let { mixSubtleTint(it) } ?: Color.rgb(BASE_R, BASE_G, BASE_B)
        return AppTileVisual(normalize(art), tint)
    }

    /** Samples the most representative vibrant (non-white, non-gray) hue in the bitmap. */
    private fun sampleVibrantAccent(b: Bitmap): Int? {
        var r = 0.0; var g = 0.0; var bl = 0.0; var weightSum = 0.0
        val hsv = FloatArray(3)
        val step = (b.width / 24).coerceAtLeast(1)
        var y = 0
        while (y < b.height) {
            var x = 0
            while (x < b.width) {
                val p = b.getPixel(x, y)
                if (Color.alpha(p) > 140) {
                    val pr = Color.red(p)
                    val pg = Color.green(p)
                    val pb = Color.blue(p)
                    Color.RGBToHSV(pr, pg, pb, hsv)
                    if (hsv[1] >= 0.22f && hsv[2] >= 0.18f) {
                        val w = (hsv[1] * hsv[1]).toDouble()
                        r += pr * w
                        g += pg * w
                        bl += pb * w
                        weightSum += w
                    }
                }
                x += step
            }
            y += step
        }
        if (weightSum < 1.0) return null
        return Color.rgb(
            (r / weightSum).toInt().coerceIn(0, 255),
            (g / weightSum).toInt().coerceIn(0, 255),
            (bl / weightSum).toInt().coerceIn(0, 255),
        )
    }

    /** Mixes 15% of the brand accent into Graphite #23242B: a clear but calm brand tint. */
    private fun mixSubtleTint(accentColor: Int): Int {
        val alpha = 0.15f
        val r = (BASE_R * (1f - alpha) + Color.red(accentColor) * alpha).toInt().coerceIn(0, 255)
        val g = (BASE_G * (1f - alpha) + Color.green(accentColor) * alpha).toInt().coerceIn(0, 255)
        val b = (BASE_B * (1f - alpha) + Color.blue(accentColor) * alpha).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    /**
     * [source] as tile art: a square bitmap. Used for legacy Nuvio square icon-pack paths.
     */
    fun prepare(source: Bitmap, round: Boolean = false): Bitmap {
        val w = source.width.toFloat()
        val h = source.height.toFloat()
        if (kotlin.math.abs(w - h) <= maxOf(w, h) * 0.04f && cornersSolid(source)) {
            return Bitmap.createScaledBitmap(source, SIZE, SIZE, true)
        }
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val aspect = w / h
        val (fitW, fitH) = if (round) {
            val diameter = SIZE * 0.90f
            val width = diameter * aspect / kotlin.math.sqrt(1f + aspect * aspect)
            width to width / aspect
        } else {
            val box = SIZE * 0.80f
            if (aspect >= 1f) box to box / aspect else box * aspect to box
        }
        val left = (SIZE - fitW) / 2f
        val top = (SIZE - fitH) / 2f
        canvas.drawBitmap(source, null, RectF(left, top, left + fitW, top + fitH), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    /** An adaptive icon drawn full-bleed, or null for any other kind of icon. */
    fun fullBleed(drawable: Drawable): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || drawable !is AdaptiveIconDrawable) return null
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val off = (SIZE * 0.25f).toInt()
        listOfNotNull(drawable.background, drawable.foreground).forEach { layer ->
            layer.setBounds(-off, -off, SIZE + off, SIZE + off)
            layer.draw(canvas)
        }
        return out
    }

    /**
     * Every tile logo drawn the same way (Paper: a bare logo on the tile's tint, never a square plate):
     * 1. a solid plate the logo sits on (YouTube's white square, Apple TV's black one, a rounded app
     *    square) is cleared by a flood fill from the edges, with a soft edge so the logo stays smooth;
     *    holes inside the logo (YouTube's white play mark) are not reached from the edge and stay;
     * 2. a dark one-colour logo (black on a white plate) is turned light, or it would vanish on the tile;
     * 3. artwork that fills its square edge to edge (no plain plate) gets rounded corners instead;
     * 4. the result is trimmed to the logo and centred, so every logo is the same size.
     */
    fun normalize(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        if (w < 8 || h < 8) return src
        val px = IntArray(w * h)
        val soft = if (src.config == Bitmap.Config.ARGB_8888) src else src.copy(Bitmap.Config.ARGB_8888, false)
        soft.getPixels(px, 0, w, 0, 0, w, h)

        val plate = plateColour(px, w, h)
        var cleared = false
        if (plate != null) cleared = clearPlate(px, w, h, plate)
        if (cleared) lightenDarkMono(px)

        var out = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        if (!cleared && cornersSolid(out)) out = rounded(out)
        return trimAndFit(out)
    }

    private fun dist(a: Int, b: Int): Int {
        val dr = Color.red(a) - Color.red(b)
        val dg = Color.green(a) - Color.green(b)
        val db = Color.blue(a) - Color.blue(b)
        return kotlin.math.sqrt((dr * dr + dg * dg + db * db).toDouble()).toInt()
    }

    /** The colour of a solid plate behind the logo: most of the edge is opaque and one colour. Null when there is none. */
    private fun plateColour(px: IntArray, w: Int, h: Int): Int? {
        val edge = ArrayList<Int>(2 * (w + h))
        for (x in 0 until w) { edge += px[x]; edge += px[(h - 1) * w + x] }
        for (y in 1 until h - 1) { edge += px[y * w]; edge += px[y * w + w - 1] }
        val opaque = edge.filter { Color.alpha(it) > 200 }
        if (opaque.size < edge.size * 0.4f) return null
        var r = 0L; var g = 0L; var b = 0L
        opaque.forEach { r += Color.red(it); g += Color.green(it); b += Color.blue(it) }
        val avg = Color.rgb((r / opaque.size).toInt(), (g / opaque.size).toInt(), (b / opaque.size).toInt())
        val same = opaque.count { dist(it, avg) <= PLATE_TOLERANCE }
        return if (same >= opaque.size * 0.88f) avg else null
    }

    /** Clears the plate reachable from the edges. True when something was cleared and a logo is left. */
    private fun clearPlate(px: IntArray, w: Int, h: Int, plate: Int): Boolean {
        val n = w * h
        val seen = BooleanArray(n)
        val queue = IntArray(n)
        var head = 0; var tail = 0
        fun passable(i: Int): Boolean {
            val p = px[i]
            return Color.alpha(p) <= 40 || dist(p, plate) <= PLATE_TOLERANCE
        }
        fun seed(i: Int) { if (!seen[i] && passable(i)) { seen[i] = true; queue[tail++] = i } }
        for (x in 0 until w) { seed(x); seed((h - 1) * w + x) }
        for (y in 0 until h) { seed(y * w); seed(y * w + w - 1) }
        val rim = BooleanArray(n)
        val band = IntArray(n)
        var bandSize = 0
        var clearedCount = 0
        while (head < tail) {
            val i = queue[head++]
            px[i] = 0
            clearedCount++
            val x = i % w
            val y = i / w
            for (k in 0 until 4) {
                val nx = x + if (k == 0) -1 else if (k == 1) 1 else 0
                val ny = y + if (k == 2) -1 else if (k == 3) 1 else 0
                if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                val j = ny * w + nx
                if (seen[j]) continue
                if (passable(j)) { seen[j] = true; queue[tail++] = j }
                else if (!rim[j]) { rim[j] = true; band[bandSize++] = j }
            }
        }
        // The logo's edge was blended with the plate (pale pink on YouTube's red against white): take
        // the plate back out of a 3px band (colour to alpha), so the edge keeps the logo's own colour.
        var from = 0
        repeat(2) {
            val to = bandSize
            for (k in from until to) {
                val i = band[k]
                val x = i % w
                val y = i / w
                for (d in 0 until 4) {
                    val nx = x + if (d == 0) -1 else if (d == 1) 1 else 0
                    val ny = y + if (d == 2) -1 else if (d == 3) 1 else 0
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val j = ny * w + nx
                    if (!seen[j] && !rim[j]) { rim[j] = true; band[bandSize++] = j }
                }
            }
            from = to
        }
        for (k in 0 until bandSize) px[band[k]] = unblend(px[band[k]], plate)
        val left = px.count { Color.alpha(it) > 40 }
        return clearedCount > 0 && left > n / 200
    }

    /** [p] seen as a colour laid over [plate]: the colour and how opaque it must be (GIMP's "colour to alpha"). */
    private fun unblend(p: Int, plate: Int): Int {
        val pc = intArrayOf(Color.red(p), Color.green(p), Color.blue(p))
        val bc = intArrayOf(Color.red(plate), Color.green(plate), Color.blue(plate))
        var a = 0f
        for (c in 0 until 3) {
            val v = when {
                pc[c] > bc[c] -> (pc[c] - bc[c]).toFloat() / (255 - bc[c]).coerceAtLeast(1)
                pc[c] < bc[c] -> (bc[c] - pc[c]).toFloat() / bc[c].coerceAtLeast(1)
                else -> 0f
            }
            if (v > a) a = v
        }
        if (a <= 0.01f) return 0
        val out = IntArray(3) { c -> ((pc[c] - bc[c]) / a + bc[c]).toInt().coerceIn(0, 255) }
        val alpha = (Color.alpha(p) * a.coerceAtMost(1f)).toInt().coerceIn(0, 255)
        return Color.argb(alpha, out[0], out[1], out[2])
    }

    /** A logo that is all dark grey/black (no colour) turns near-white, so it shows on the dark tile. */
    private fun lightenDarkMono(px: IntArray) {
        var count = 0; var grey = 0; var lum = 0.0
        val hsv = FloatArray(3)
        for (p in px) {
            if (Color.alpha(p) <= 120) continue
            count++
            Color.RGBToHSV(Color.red(p), Color.green(p), Color.blue(p), hsv)
            if (hsv[1] < 0.25f) grey++
            lum += hsv[2]
        }
        if (count == 0 || grey < count * 0.85f || lum / count > 0.38) return
        for (i in px.indices) {
            val a = Color.alpha(px[i])
            if (a > 0) px[i] = (a shl 24) or (LIGHT and 0x00FFFFFF)
        }
    }

    private fun rounded(b: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val r = b.width * 0.22f
        c.drawRoundRect(RectF(0f, 0f, b.width.toFloat(), b.height.toFloat()), r, r, paint)
        paint.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN)
        c.drawBitmap(b, 0f, 0f, paint)
        return out
    }

    /** Crops to the logo and centres it in a SIZE square, as large as fits, so every logo is the same size. */
    private fun trimAndFit(b: Bitmap): Bitmap {
        val w = b.width; val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        var l = w; var t = h; var r = -1; var bo = -1
        for (y in 0 until h) for (x in 0 until w) {
            if (Color.alpha(px[y * w + x]) > 24) {
                if (x < l) l = x
                if (x > r) r = x
                if (y < t) t = y
                if (y > bo) bo = y
            }
        }
        if (r < l || bo < t) return b
        val cw = (r - l + 1).toFloat(); val ch = (bo - t + 1).toFloat()
        val scale = SIZE / maxOf(cw, ch)
        val dw = cw * scale; val dh = ch * scale
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val left = (SIZE - dw) / 2f; val top = (SIZE - dh) / 2f
        Canvas(out).drawBitmap(
            b, android.graphics.Rect(l, t, r + 1, bo + 1), RectF(left, top, left + dw, top + dh),
            Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        )
        return out
    }

    /** True when most of the logo is light (luminance over 0.7): white or pastel, lost on a white tile. */
    fun isLight(b: Bitmap): Boolean {
        val step = (b.width / 32).coerceAtLeast(1)
        var count = 0; var light = 0
        var y = 0
        while (y < b.height) {
            var x = 0
            while (x < b.width) {
                val p = b.getPixel(x, y)
                if (Color.alpha(p) > 140) {
                    count++
                    val lum = (0.2126 * Color.red(p) + 0.7152 * Color.green(p) + 0.0722 * Color.blue(p)) / 255.0
                    if (lum > 0.7) light++
                }
                x += step
            }
            y += step
        }
        return count > 0 && light >= count * 0.7f
    }

    private const val PLATE_TOLERANCE = 44
    private val LIGHT = Color.rgb(0xF5, 0xF6, 0xFA)

    /** True when the four corners are (almost) opaque, so the icon already fills its square. */
    private fun cornersSolid(b: Bitmap): Boolean {
        val m = (b.width * 0.03f).toInt().coerceAtLeast(1)
        val points = listOf(m to m, (b.width - 1 - m) to m, m to (b.height - 1 - m), (b.width - 1 - m) to (b.height - 1 - m))
        return points.all { (x, y) -> Color.alpha(b.getPixel(x, y)) >= 230 }
    }
}
