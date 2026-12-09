package com.nuvio.tv.screensaver

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest

/**
 * The screensaver's own artwork cache (cacheDir/screensaver, capped at [CAP_BYTES]). Each artwork
 * is kept as two display-size layers made once, while the TV is dreaming ([ingest]):
 * `<key>_bg.webp` (1920x1080) and `<key>_fg.webp` (the subject cut out of the same frame, trimmed
 * to its bounds), plus `<key>.json` (where the cut-out goes, how much of the clock it covers). At
 * dream time only the two finished layers are decoded ([load]); no network, no ML.
 */
internal class ArtLayerStore(private val context: Context, http: OkHttpClient) {
    private val dir = File(context.cacheDir, "screensaver").apply { mkdirs() }

    // Same connection pool as the app, but big images stay out of its 50 MB HTTP cache.
    private val http = http.newBuilder().cache(null).build()

    fun isReady(item: ArtItem): Boolean = item.source == ArtSource.PACK || meta(item.key) != null

    /** True when the art is stored but its cut-out was never tried (no model at the time). */
    fun needsCutout(item: ArtItem): Boolean = meta(item.key)?.optBoolean("tried", false) == false

    private fun meta(key: String): JSONObject? {
        val f = File(dir, "$key.json")
        if (!f.exists()) return null
        return runCatching { JSONObject(f.readText()) }.getOrNull()
    }

    /**
     * Downloads [item]'s high-res background, makes the 1920x1080 frame and (with [cutter]) the
     * subject layer. Runs on the screensaver's background thread only. Returns false on failure.
     */
    suspend fun ingest(item: ArtItem, cutter: SubjectCutter?): Boolean {
        val url = item.imageUrl ?: return false
        val bgFile = File(dir, "${item.key}_bg.webp")
        val frame: Bitmap = if (bgFile.exists()) {
            BitmapFactory.decodeFile(bgFile.path) ?: return false
        } else {
            val bytes = download(url) ?: return false
            val decoded = decodeFrame(bytes) ?: return false
            bgFile.outputStream().use { decoded.compress(Bitmap.CompressFormat.WEBP_LOSSY, 95, it) }
            decoded
        }
        try {
            val json = JSONObject().put("url", url).put("tried", cutter != null)
            if (cutter != null) cutOut(item.key, frame, cutter, json, mediaTitle(item))
            runCatching { json.put("ana", ArtAnalyzer.analyze(frame)) }
                .onFailure { Log.w(TAG, "analysis failed ${item.key}", it) }
            File(dir, "${item.key}.json").writeText(json.toString())
        } finally {
            frame.recycle()
        }
        prune()
        return true
    }

    private fun download(url: String): ByteArray? = runCatching {
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) return null
            val body = r.body ?: return null
            if (body.contentLength() > MAX_DOWNLOAD) return null
            body.bytes().takeIf { it.size <= MAX_DOWNLOAD }
        }
    }.onFailure { Log.w(TAG, "download failed $url: ${it.message}") }.getOrNull()

    /** Decodes at no more than needed (inSampleSize), then centre-crops to exactly 1920x1080. */
    private fun decodeFrame(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= FRAME_W && bounds.outHeight / (sample * 2) >= FRAME_H) sample *= 2
        val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }) ?: return null
        val scale = maxOf(FRAME_W.toFloat() / src.width, FRAME_H.toFloat() / src.height)
        val out = Bitmap.createBitmap(FRAME_W, FRAME_H, Bitmap.Config.ARGB_8888)
        val m = Matrix().apply {
            setScale(scale, scale)
            postTranslate((FRAME_W - src.width * scale) / 2f, (FRAME_H - src.height * scale) / 2f)
        }
        Canvas(out).drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))
        src.recycle()
        return out
    }

    /**
     * Cuts the subject out of [frame]: the model looks at a 960x540 copy, its mask is tightened
     * (confidence 0.55..0.85, which also pulls the edge in by about a pixel so no old background
     * fringes) and scaled up over the full frame. Kept only when the subject covers 3-45% of the
     * clock's box (design 09), so the time stays readable; otherwise the art shows Cinematic.
     */
    private suspend fun cutOut(key: String, frame: Bitmap, cutter: SubjectCutter, json: JSONObject, title: String?) {
        val small = Bitmap.createScaledBitmap(frame, MASK_W, MASK_H, true)
        val conf = try { cutter.confidence(small) } finally { small.recycle() } ?: run {
            json.put("tried", false)
            return
        }
        val alpha = ByteArray(MASK_W * MASK_H)
        var minX = MASK_W; var minY = MASK_H; var maxX = -1; var maxY = -1
        var inBox = 0; var boxArea = 0; var total = 0
        for (y in 0 until MASK_H) for (x in 0 until MASK_W) {
            val i = y * MASK_W + x
            val c = conf[i]
            val a = ((c - 0.55f) / 0.30f).coerceIn(0f, 1f)
            val s = a * a * (3 - 2 * a)
            alpha[i] = (s * 255f + 0.5f).toInt().toByte()
            val solid = c >= 0.5f
            if (x in CLOCK_BOX.left until CLOCK_BOX.right && y in CLOCK_BOX.top until CLOCK_BOX.bottom) {
                boxArea++
                if (solid) inBox++
            }
            if (s > 0f) {
                total++
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
            }
        }
        val coverage = inBox.toFloat() / boxArea
        json.put("cov", coverage.toDouble())
        val share = total.toFloat() / (MASK_W * MASK_H)
        if (maxX < 0 || share < 0.02f || share > 0.6f) return
        // Mask pixels are layout dp (960x540). Kept only if some layout can put its text behind
        // the subject with every glyph at least half visible.
        val fit = ArtAnalyzer.cutFit({ x, y -> conf[y * MASK_W + x] >= 0.5f }, coverage, title)
        json.put("depthOk", fit.depth).put("exL", fit.expressiveLeft).put("exR", fit.expressiveRight).put("mast", fit.masthead)
        if (!fit.any) return
        val mask = Bitmap.createBitmap(MASK_W, MASK_H, Bitmap.Config.ALPHA_8)
        mask.copyPixelsFromBuffer(ByteBuffer.wrap(alpha))
        val full = Bitmap.createBitmap(FRAME_W, FRAME_H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(full)
        canvas.drawBitmap(frame, 0f, 0f, null)
        canvas.drawBitmap(mask, null, Rect(0, 0, FRAME_W, FRAME_H), Paint(Paint.FILTER_BITMAP_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        })
        mask.recycle()
        val sx = FRAME_W / MASK_W
        val left = ((minX - 1) * sx).coerceAtLeast(0)
        val top = ((minY - 1) * sx).coerceAtLeast(0)
        val right = ((maxX + 2) * sx).coerceAtMost(FRAME_W)
        val bottom = ((maxY + 2) * sx).coerceAtMost(FRAME_H)
        val trimmed = Bitmap.createBitmap(full, left, top, right - left, bottom - top)
        File(dir, "${key}_fg.webp").outputStream().use { trimmed.compress(Bitmap.CompressFormat.WEBP_LOSSY, 95, it) }
        if (trimmed !== full) trimmed.recycle()
        full.recycle()
        json.put("fg", true).put("x", left).put("y", top)
    }

    /**
     * Decodes [item]'s layers for showing: straight to graphics memory (HARDWARE bitmaps, no
     * second copy on the Java heap), already at display size. Null when it isn't ready.
     */
    fun load(item: ArtItem, last: ArtPlan?): ArtLayers? {
        if (item.source == ArtSource.PACK) return loadPack(item, last)
        val meta = meta(item.key) ?: return null
        val bgFile = File(dir, "${item.key}_bg.webp")
        val ana = analysis(item.key, meta, bgFile)
        val bg = decodeDisplay(bgFile) ?: return null
        val fgFile = File(dir, "${item.key}_fg.webp")
        val fg = if (meta.optBoolean("fg", false) && fgFile.exists()) decodeDisplay(fgFile) else null
        File(dir, "${item.key}.json").setLastModified(System.currentTimeMillis())
        val cut = if (fg != null) CutFit.from(meta).let { if (meta.has("depthOk")) it else it.copy(depth = true) } else CutFit()
        return ArtLayers(item, bg, fg, meta.optInt("x"), meta.optInt("y"), ArtAnalyzer.choose(ana, cut, mediaTitle(item), last), ana)
    }

    /** Films and shows have a title worth a masthead; the built-in photos don't. */
    private fun mediaTitle(item: ArtItem): String? =
        item.title.takeIf { item.source != ArtSource.PACK && it.isNotBlank() }

    /**
     * The stored analysis, or (for art stored before there was one, or by an older version) one
     * made now from a quarter-size decode of the frame (a few tens of ms) and written back.
     */
    private fun analysis(key: String, meta: JSONObject, bgFile: File): JSONObject? {
        meta.optJSONObject("ana")?.takeIf { it.optInt("v") == ArtAnalyzer.VERSION }?.let { return it }
        val small = BitmapFactory.decodeFile(bgFile.path, BitmapFactory.Options().apply {
            inSampleSize = 2
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }) ?: return null
        return try {
            ArtAnalyzer.analyze(small).also { ana ->
                runCatching { File(dir, "$key.json").writeText(meta.put("ana", ana).toString()) }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "analysis failed $key", t)
            null
        } finally {
            small.recycle()
        }
    }

    private fun decodeDisplay(file: File): Bitmap? {
        if (!file.exists()) return null
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.HARDWARE
        }) ?: BitmapFactory.decodeFile(file.path)
    }

    private fun loadPack(item: ArtItem, last: ArtPlan?): ArtLayers? = runCatching {
        val pack = PACK.firstOrNull { it.key == item.key } ?: return null
        val opts = { BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.HARDWARE } }
        val bgPath = "screensaver/${pack.key}_bg.webp"
        val fgPath = "screensaver/${pack.key}_fg.webp"
        val (ana, fit) = packAnalysis(pack, bgPath, fgPath)
        val bg = context.assets.open(bgPath).use { BitmapFactory.decodeStream(it, null, opts()) } ?: return null
        val fg = if (fit.any) context.assets.open(fgPath).use { BitmapFactory.decodeStream(it, null, opts()) } else null
        ArtLayers(item, bg, fg, pack.fgX, pack.fgY, ArtAnalyzer.choose(ana, if (fg != null) fit else CutFit(), null, last), ana)
    }.onFailure { Log.w(TAG, "pack art failed", it) }.getOrNull()

    private val packCache = HashMap<String, Pair<JSONObject?, CutFit>>()

    /** The built-in art gets the same reading as downloaded art: layout scores and the digit rule. */
    private fun packAnalysis(pack: PackArt, bgPath: String, fgPath: String): Pair<JSONObject?, CutFit> =
        packCache.getOrPut(pack.key) {
            val soft = { s: Int -> BitmapFactory.Options().apply { inSampleSize = s; inPreferredConfig = Bitmap.Config.ARGB_8888 } }
            val ana = runCatching {
                val small = context.assets.open(bgPath).use { BitmapFactory.decodeStream(it, null, soft(2)) }!!
                try { ArtAnalyzer.analyze(small) } finally { small.recycle() }
            }.getOrNull()
            val fit = runCatching {
                // Half-size cut-out: one pixel per layout dp; it sits at fgX/fgY frame pixels.
                val fg = context.assets.open(fgPath).use { BitmapFactory.decodeStream(it, null, soft(2)) }!!
                try {
                    val ox = pack.fgX / 2; val oy = pack.fgY / 2
                    val covered = { x: Int, y: Int ->
                        val fx = x - ox; val fy = y - oy
                        fx in 0 until fg.width && fy in 0 until fg.height && (fg.getPixel(fx, fy) ushr 24) >= 128
                    }
                    // The pack photos were chosen for the depth clock (29-38% of its box).
                    ArtAnalyzer.cutFit(covered, 0.3f, null)
                } finally { fg.recycle() }
            }.getOrDefault(CutFit())
            ana to fit
        }

    /** Keeps the cache under [CAP_BYTES]: the least recently shown artwork goes first. */
    private fun prune() {
        val files = dir.listFiles() ?: return
        var size = files.sumOf { it.length() }
        if (size <= CAP_BYTES) return
        val groups = files.groupBy { it.name.substringBefore('_').substringBefore('.') }
            .entries.sortedBy { (k, _) -> File(dir, "$k.json").lastModified() }
        for ((_, group) in groups) {
            if (size <= CAP_BYTES * 3 / 4) break
            group.forEach { size -= it.length(); it.delete() }
        }
    }

    companion object {
        private const val TAG = "ScreensaverArt"
        const val FRAME_W = 1920
        const val FRAME_H = 1080
        private const val MASK_W = 960
        private const val MASK_H = 540
        private const val MAX_DOWNLOAD = 12L * 1024 * 1024
        private const val CAP_BYTES = 40L * 1024 * 1024

        /** The clock's box in the depth layout, in 960x540 dp (= mask pixels): design 01. */
        val CLOCK_BOX = Rect(230, 54, 730, 254)

        fun keyFor(url: String): String {
            val d = MessageDigest.getInstance("SHA-1").digest(url.toByteArray())
            return d.take(8).joinToString("") { "%02x".format(it) }
        }

        /**
         * Built-in art for when there is nothing else yet (first boot, no network). Public-domain
         * photos (NASA, USFWS, NPS via Wikimedia Commons), cut out ahead of time with Apple's
         * Vision subject lifting; the subject covers 29-38% of the clock box.
         */
        internal data class PackArt(val key: String, val fgX: Int, val fgY: Int, val title: String, val credit: String)

        internal val PACK = listOf(
            PackArt("owl", 218, 139, "Great horned owl", "Seedskadee refuge · USFWS"),
            PackArt("astronaut", 574, 100, "First untethered spacewalk, 1984", "Bruce McCandless II · NASA"),
            PackArt("goat", 630, 168, "Mountain goat", "Glacier National Park · NPS"),
        )
    }
}
