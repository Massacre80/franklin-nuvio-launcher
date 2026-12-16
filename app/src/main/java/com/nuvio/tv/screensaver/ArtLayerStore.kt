package com.nuvio.tv.screensaver

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.text.format.DateFormat
import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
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

    /**
     * True when the art is stored but its cut-out was never tried (no model at the time), or was
     * made by an older cut-out version ([CUT_VERSION]; version 1 saved opaque rectangles).
     */
    fun needsCutout(item: ArtItem): Boolean = meta(item.key)?.let {
        !it.optBoolean("tried", false) || it.optInt("cutV", 1) < CUT_VERSION ||
            // Prepared before its logo was known: the layouts that use the title's logo need it.
            // (Tried once per logo link, so a broken link doesn't re-prepare the art every time.)
            (item.logoUrl != null && it.optString("logoUrl") != item.logoUrl && !File(dir, "${item.key}_logo.png").exists()) ||
            // The digit checks were made for the other clock (12 h vs 24 h) or an older planner version.
            it.optJSONObject("fits")?.let { f ->
                f.optBoolean("h24") != DateFormat.is24HourFormat(context) ||
                    f.optInt("v", 0) < ArtPlanner.VERSION
            } == true
    } == true

    private fun meta(key: String): JSONObject? {
        val f = File(dir, "$key.json")
        if (!f.exists()) return null
        return runCatching { JSONObject(f.readText()) }.getOrNull()
    }

    /**
     * Downloads [item]'s high-res background, makes the 1920x1080 frame and (with [cutter]) the
     * subject layer. Runs on the screensaver's background thread only. Returns false on failure.
     */
    suspend fun ingest(
        item: ArtItem,
        cutter: SubjectCutter?,
        protectedKeys: Set<String> = emptySet(),
    ): Boolean {
        val url = item.imageUrl ?: return false
        val bgFile = File(dir, "${item.key}_bg.webp")
        val frame: Bitmap = if (bgFile.exists()) {
            BitmapFactory.decodeFile(bgFile.path) ?: return false
        } else {
            val bytes = download(url) ?: return false
            val decoded = decodeFrame(bytes) ?: return false
            writeFileAtomically(bgFile) { tmp ->
                tmp.outputStream().use { decoded.compress(Bitmap.CompressFormat.WEBP_LOSSY, 95, it) }
            }
            decoded
        }
        try {
            val json = JSONObject().put("url", url).put("tried", cutter != null).put("cutV", CUT_VERSION)
            item.logoUrl?.let { json.put("logoUrl", it) }
            val ana = runCatching { ArtAnalyzer.analyze(frame) }
                .onFailure { Log.w(TAG, "analysis failed ${item.key}", it) }.getOrNull()
            ana?.let { json.put("ana", it) }
            val logo = item.logoUrl?.let { logo(item.key, it) }
            // A cut-out made again replaces the old one, or none is kept if the subject isn't usable.
            if (cutter != null) {
                File(dir, "${item.key}_fg.webp").delete()
                try {
                    cutOut(item, frame, cutter, json, ana, logo)
                } finally {
                    logo?.recycle()
                }
            }
            writeTextAtomically(File(dir, "${item.key}.json"), json.toString())
        } finally {
            frame.recycle()
        }
        prune(protectedKeys + item.key)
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
     * The title's logo, kept as `<key>_logo.png` (at most [LOGO_MAX_W] wide, trimmed to its ink):
     * returned as a software bitmap for the planner, decoded again for showing.
     */
    private fun logo(key: String, url: String): Bitmap? = runCatching {
        val f = File(dir, "${key}_logo.png")
        if (!f.exists()) {
            val bytes = download(url) ?: return null
            val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            val trimmed = trimToInk(raw)
            if (trimmed !== raw) raw.recycle()
            val k = minOf(1f, LOGO_MAX_W.toFloat() / trimmed.width)
            val out = if (k < 1f) Bitmap.createScaledBitmap(trimmed, (trimmed.width * k).toInt().coerceAtLeast(1), (trimmed.height * k).toInt().coerceAtLeast(1), true) else trimmed
            if (out !== trimmed) trimmed.recycle()
            writeFileAtomically(f) { tmp ->
                tmp.outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            return out
        }
        BitmapFactory.decodeFile(f.path)
    }.onFailure { Log.w(TAG, "logo failed $key: ${it.message}") }.getOrNull()

    private fun trimToInk(b: Bitmap): Bitmap {
        val w = b.width; val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for (y in 0 until h) for (x in 0 until w) if ((px[y * w + x] ushr 24) > 8) {
            if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y
        }
        if (x1 < 0 || (x0 == 0 && y0 == 0 && x1 == w - 1 && y1 == h - 1)) return b
        return Bitmap.createBitmap(b, x0, y0, x1 - x0 + 1, y1 - y0 + 1)
    }

    /**
     * Cuts the subject out of [frame]: the model looks at a 960x540 copy; SubjectMask cleans and
     * grades its outline; ArtPlanner works out where every clock family could go. The cut-out is
     * kept when the subject is usable (a crisp outline, a sensible size).
     */
    private suspend fun cutOut(item: ArtItem, frame: Bitmap, cutter: SubjectCutter, json: JSONObject, ana: JSONObject?, logo: Bitmap?) {
        val key = item.key
        // Shrunk area-aware (as Pillow does): the model's input bilinear, the planner's reading bicubic.
        val full = IntArray(frame.width * frame.height)
        frame.getPixels(full, 0, frame.width, 0, 0, frame.width, frame.height)
        val rgb = Resample.resize(full, frame.width, frame.height, MASK_W, MASK_H, Resample.Filter.BICUBIC)
        val small = Bitmap.createBitmap(
            Resample.resize(full, frame.width, frame.height, MASK_W, MASK_H, Resample.Filter.BILINEAR), MASK_W, MASK_H, Bitmap.Config.ARGB_8888,
        )
        val conf = try { cutter.confidence(small) } finally { small.recycle() } ?: run {
            json.put("tried", false)
            return
        }
        val mask = SubjectMask.from(conf)
        val t0 = System.currentTimeMillis()
        val fits = runCatching {
            ArtPlanner.plan(
                ClockFonts.get(context),
                ArtPlanner.Input(
                    conf, mask, rgb, logo, mediaTitle(item), item.genres, DateFormat.is24HourFormat(context),
                    ana?.optDouble("hue", 220.0)?.toFloat() ?: 220f, ana?.optDouble("sat", 0.4)?.toFloat() ?: 0.4f,
                ),
            )
        }.onFailure { Log.w(TAG, "planner failed $key", it) }.getOrNull()
        fits?.let { json.put("fits", it) }
        Log.i(TAG, "plan $key (${item.title}): ${System.currentTimeMillis() - t0} ms, ${fits?.keys()?.asSequence()?.toList()}")
        if (!mask.usable) return
        saveCut(key, frame, mask.alpha, json)
    }

    /**
     * The cut-out, built pixel by pixel: the frame's colour with [alpha] (960x540, bilinear),
     * inside the subject's bounds only. No blend modes: the pixels outside the subject are
     * transparent by construction.
     */
    private fun saveCut(key: String, frame: Bitmap, alpha: ByteArray, json: JSONObject) {
        var minX = MASK_W; var minY = MASK_H; var maxX = -1; var maxY = -1
        for (y in 0 until MASK_H) for (x in 0 until MASK_W) if (alpha[y * MASK_W + x].toInt() != 0) {
            if (x < minX) minX = x; if (x > maxX) maxX = x
            if (y < minY) minY = y; if (y > maxY) maxY = y
        }
        if (maxX < 0) return
        val sx = FRAME_W / MASK_W
        val left = ((minX - 1) * sx).coerceAtLeast(0)
        val top = ((minY - 1) * sx).coerceAtLeast(0)
        val right = ((maxX + 2) * sx).coerceAtMost(FRAME_W)
        val bottom = ((maxY + 2) * sx).coerceAtMost(FRAME_H)
        val w = right - left
        val h = bottom - top
        val px = IntArray(w * h)
        frame.getPixels(px, 0, w, left, top, w, h)
        var clear = 0
        for (y in 0 until h) {
            val my = ((top + y + 0.5f) / sx - 0.5f).coerceIn(0f, MASK_H - 1f)
            val y0 = my.toInt()
            val r0 = y0 * MASK_W
            val r1 = minOf(y0 + 1, MASK_H - 1) * MASK_W
            val fy = my - y0
            for (x in 0 until w) {
                val mx = ((left + x + 0.5f) / sx - 0.5f).coerceIn(0f, MASK_W - 1f)
                val x0 = mx.toInt()
                val x1 = minOf(x0 + 1, MASK_W - 1)
                val fx = mx - x0
                val a00 = alpha[r0 + x0].toInt() and 0xFF
                val a01 = alpha[r0 + x1].toInt() and 0xFF
                val a10 = alpha[r1 + x0].toInt() and 0xFF
                val a11 = alpha[r1 + x1].toInt() and 0xFF
                val upper = a00 + (a01 - a00) * fx
                val lower = a10 + (a11 - a10) * fx
                val a = (upper + (lower - upper) * fy + 0.5f).toInt().coerceIn(0, 255)
                if (a < 255) clear++
                val i = y * w + x
                px[i] = (a shl 24) or (px[i] and 0xFFFFFF)
            }
        }
        // A cut-out with nothing transparent would cover the text like a pasted rectangle.
        if (clear < w * h / 20) {
            Log.w(TAG, "cut-out for $key is not a cut-out (${clear * 100 / (w * h)}% transparent); dropped")
            return
        }
        val cut = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        cut.setHasAlpha(true)
        cut.setPixels(px, 0, w, 0, 0, w, h)
        writeFileAtomically(File(dir, "${key}_fg.webp")) { tmp ->
            tmp.outputStream().use { cut.compress(Bitmap.CompressFormat.WEBP_LOSSY, 95, it) }
        }
        cut.recycle()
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
        val logo = decodeDisplay(File(dir, "${item.key}_logo.png"))
        File(dir, "${item.key}.json").setLastModified(System.currentTimeMillis())
        // Without its cut-out only the layouts that need none are left.
        val fits = (meta.optJSONObject("fits") ?: JSONObject()).let { if (fg == null) withoutCut(it) else it }
        val plan = ArtPlanner.choose(fits, ana, mediaTitle(item), last)
        Log.i(TAG, "show ${item.title}: ${plan.layout} ${plan.pos} (${fits.optString("voice")})")
        return ArtLayers(item, bg, fg, meta.optInt("x"), meta.optInt("y"), plan, ana, fits, logo)
    }

    private fun withoutCut(f: JSONObject): JSONObject {
        val o = JSONObject(f.toString())
        listOf("depth", "wide", "stack", "glL", "glR", "exL", "exR", "exC", "exH").forEach { o.remove(it) }
        if (o.optJSONObject("cover")?.optString("kind") != "emblem") o.remove("cover")
        return o.put("usable", false)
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
                runCatching { writeTextAtomically(File(dir, "$key.json"), meta.put("ana", ana).toString()) }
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
        val (ana, fits) = packAnalysis(pack, bgPath, fgPath)
        val bg = context.assets.open(bgPath).use { BitmapFactory.decodeStream(it, null, opts()) } ?: return null
        val fg = context.assets.open(fgPath).use { BitmapFactory.decodeStream(it, null, opts()) }
        ArtLayers(item, bg, fg, pack.fgX, pack.fgY, ArtPlanner.choose(fits, ana, null, last), ana, fits)
    }.onFailure { Log.w(TAG, "pack art failed", it) }.getOrNull()

    private val packCache = HashMap<String, Pair<JSONObject?, JSONObject>>()

    /** The built-in art gets the same reading as downloaded art; its ready-made cut-out is the mask. */
    private fun packAnalysis(pack: PackArt, bgPath: String, fgPath: String): Pair<JSONObject?, JSONObject> =
        packCache.getOrPut(pack.key + DateFormat.is24HourFormat(context)) {
            val soft = { s: Int -> BitmapFactory.Options().apply { inSampleSize = s; inPreferredConfig = Bitmap.Config.ARGB_8888 } }
            val small = context.assets.open(bgPath).use { BitmapFactory.decodeStream(it, null, soft(2)) }!!
            try {
                val ana = runCatching { ArtAnalyzer.analyze(small) }.getOrNull()
                val fits = runCatching {
                    val rgb = IntArray(MASK_W * MASK_H)
                    val frame = if (small.width == MASK_W && small.height == MASK_H) small else Bitmap.createScaledBitmap(small, MASK_W, MASK_H, true)
                    frame.getPixels(rgb, 0, MASK_W, 0, 0, MASK_W, MASK_H)
                    if (frame !== small) frame.recycle()
                    // Half-size cut-out: one pixel per layout dp; it sits at fgX/fgY frame pixels.
                    val conf = FloatArray(MASK_W * MASK_H)
                    val fg = context.assets.open(fgPath).use { BitmapFactory.decodeStream(it, null, soft(2)) }!!
                    try {
                        val ox = pack.fgX / 2; val oy = pack.fgY / 2
                        val px = IntArray(fg.width * fg.height)
                        fg.getPixels(px, 0, fg.width, 0, 0, fg.width, fg.height)
                        for (y in 0 until fg.height) for (x in 0 until fg.width) {
                            val xx = x + ox; val yy = y + oy
                            if (xx in 0 until MASK_W && yy in 0 until MASK_H) conf[yy * MASK_W + xx] = (px[y * fg.width + x] ushr 24) / 255f
                        }
                    } finally { fg.recycle() }
                    ArtPlanner.plan(
                        ClockFonts.get(context),
                        ArtPlanner.Input(
                            conf, SubjectMask.from(conf), rgb, null, null, emptyList(), DateFormat.is24HourFormat(context),
                            ana?.optDouble("hue", 220.0)?.toFloat() ?: 220f, ana?.optDouble("sat", 0.4)?.toFloat() ?: 0.4f,
                        ),
                    )
                }.onFailure { Log.w(TAG, "pack plan failed", it) }.getOrDefault(JSONObject())
                ana to fits
            } finally { small.recycle() }
        }

    /** Keeps the cache under [CAP_BYTES]: drops stale temp files and evicts oldest non-protected art first. */
    private fun prune(protectedKeys: Set<String> = emptySet()) {
        val all = dir.listFiles() ?: return
        all.filter { it.name.endsWith(".tmp") }.forEach { it.delete() }
        val artFiles = all.filter { !it.name.endsWith(".tmp") && it.name !in RESERVED_FILES }
        var size = artFiles.sumOf { it.length() }
        if (size <= CAP_BYTES) return
        val groups = artFiles.groupBy { it.name.substringBefore('_').substringBefore('.') }
            .entries.sortedWith(
                compareBy<Map.Entry<String, List<File>>> { (k, _) -> if (k in protectedKeys) 1 else 0 }
                    .thenBy { (k, _) -> File(dir, "$k.json").lastModified() },
            )
        for ((_, group) in groups) {
            if (size <= CAP_BYTES * 3 / 4) break
            group.forEach { size -= it.length(); it.delete() }
        }
    }

    companion object {
        private const val TAG = "ScreensaverArt"
        const val FRAME_W = 1920
        /** Bumped when cut-outs must be made again. */
        const val CUT_VERSION = 9
        const val FRAME_H = 1080
        private const val MASK_W = 960
        private const val MASK_H = 540
        private const val MAX_DOWNLOAD = 12L * 1024 * 1024
        private const val CAP_BYTES = 40L * 1024 * 1024
        private const val LOGO_MAX_W = 800
        private val RESERVED_FILES = setOf("popular.json", "watched_meta.json", "state.json")

        internal fun writeTextAtomically(target: File, text: String) {
            writeFileAtomically(target) { tmp -> tmp.writeText(text) }
        }

        internal fun writeFileAtomically(target: File, write: (File) -> Unit) {
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, "${target.name}.${Thread.currentThread().id}.tmp")
            try {
                write(tmp)
                if (!tmp.renameTo(target)) {
                    target.delete()
                    if (!tmp.renameTo(target)) {
                        tmp.copyTo(target, overwrite = true)
                        tmp.delete()
                    }
                }
            } catch (t: Throwable) {
                tmp.delete()
                throw t
            }
        }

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
