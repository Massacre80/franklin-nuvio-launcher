package com.nuvio.tv.screensaver

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Finds the subject of an artwork (people, and the main object when there are none) with
 * U²-Net-p salient-object segmentation (https://github.com/xuebinqin/U-2-Net, Apache-2.0), run on
 * LiteRT from the model bundled in the APK. It works without Google Play services: ML Kit's
 * subject segmentation needs Play services to deliver its model, which the TV edition never does.
 *
 * The model is loaded for one picture and closed again right after it: it takes over 200 MB of native
 * memory on a 2 GB box, loading takes a fraction of a second, and callers wait minutes in between.
 *
 * Thread safety: [confidence] and [close] share [lock], and [cancel] sets [closed] without
 * blocking. Callers can call [cancel] on the main thread and enqueue [close] on the ingest
 * executor so native `tflite::Interpreter` teardown never races with an in-flight inference.
 */
internal class SubjectCutter(
    private val context: Context,
    private val threads: Int = DEFAULT_THREADS,
) {
    private val lock = ReentrantLock()
    private var failed = false
    @Volatile private var closed = false

    private fun loadLocked(): Interpreter? {
        if (closed || failed) return null
        return runCatching {
            val buffer = context.assets.openFd(MODEL).use { fd ->
                FileInputStream(fd.fileDescriptor).channel.use {
                    it.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
                }
            }
            Interpreter(buffer, Interpreter.Options().setNumThreads(threads))
        }.onFailure {
            failed = true
            Log.w(TAG, "model unavailable", it)
        }.getOrNull()
    }

    /** Non-blocking cancellation signal: prevents any new inference from starting. */
    fun cancel() {
        closed = true
    }

    /** Subject confidence (0..1) for each pixel of [small], row by row; null if cancelled or unavailable. */
    @Suppress("RedundantSuspendModifier")
    suspend fun confidence(small: Bitmap): FloatArray? {
        if (closed) return null
        return lock.withLock {
            if (closed) return@withLock null
            val model = loadLocked() ?: return@withLock null
            try {
                runCatching { run(model, small) }
                    .onFailure { Log.w(TAG, "segmentation failed", it) }
                    .getOrNull()
            } finally {
                runCatching { model.close() }
            }
        }
    }

    private fun run(model: Interpreter, small: Bitmap): FloatArray {
        val input = model.getInputTensor(0)
        val nchw = input.shape()[1] == 3
        val side = if (nchw) input.shape()[2] else input.shape()[1]

        // U²-Net's preprocessing: RGB scaled by the image's brightest channel value, then the
        // ImageNet mean and deviation.
        // Shrunk area-aware (Pillow's bilinear), as the model was run when the layouts were tuned.
        val smallPx = IntArray(small.width * small.height)
        small.getPixels(smallPx, 0, small.width, 0, 0, small.width, small.height)
        val px = Resample.resize(smallPx, small.width, small.height, side, side, Resample.Filter.BILINEAR)
        var peak = 1
        for (p in px) peak = maxOf(peak, (p shr 16) and 0xFF, (p shr 8) and 0xFF, p and 0xFF)
        val inBuf = ByteBuffer.allocateDirect(4 * 3 * side * side).order(ByteOrder.nativeOrder())
        val plane = side * side
        val fin = inBuf.asFloatBuffer()
        for (i in px.indices) {
            val p = px[i]
            val r = (((p shr 16) and 0xFF).toFloat() / peak - MEAN[0]) / STD[0]
            val g = (((p shr 8) and 0xFF).toFloat() / peak - MEAN[1]) / STD[1]
            val b = ((p and 0xFF).toFloat() / peak - MEAN[2]) / STD[2]
            if (nchw) {
                fin.put(i, r); fin.put(plane + i, g); fin.put(2 * plane + i, b)
            } else {
                fin.put(3 * i, r); fin.put(3 * i + 1, g); fin.put(3 * i + 2, b)
            }
        }

        // The first output is the fused, full-resolution map (already 0..1).
        val outBuf = ByteBuffer.allocateDirect(4 * plane).order(ByteOrder.nativeOrder())
        val outputs = HashMap<Int, Any>()
        outputs[0] = outBuf
        for (k in 1 until model.outputTensorCount) {
            outputs[k] = ByteBuffer.allocateDirect(model.getOutputTensor(k).numBytes()).order(ByteOrder.nativeOrder())
        }
        model.runForMultipleInputsOutputs(arrayOf(inBuf), outputs)
        outBuf.rewind()
        val map = FloatArray(plane)
        outBuf.asFloatBuffer().get(map)

        // Bilinear back up to [small]'s size.
        val w = small.width
        val h = small.height
        val out = FloatArray(w * h)
        for (y in 0 until h) {
            val sy = ((y + 0.5f) * side / h - 0.5f).coerceIn(0f, side - 1f)
            val y0 = sy.toInt()
            val y1 = minOf(y0 + 1, side - 1)
            val fy = sy - y0
            for (x in 0 until w) {
                val sx = ((x + 0.5f) * side / w - 0.5f).coerceIn(0f, side - 1f)
                val x0 = sx.toInt()
                val x1 = minOf(x0 + 1, side - 1)
                val fx = sx - x0
                val top = map[y0 * side + x0] + (map[y0 * side + x1] - map[y0 * side + x0]) * fx
                val bottom = map[y1 * side + x0] + (map[y1 * side + x1] - map[y1 * side + x0]) * fx
                out[y * w + x] = (top + (bottom - top) * fy).coerceIn(0f, 1f)
            }
        }
        return out
    }

    /**
     * Returns once any in-flight inference has finished and closed its model.
     * Prefer invoking this from the ingest thread after calling [cancel].
     */
    fun close() {
        closed = true
        lock.withLock { }
    }

    private companion object {
        const val TAG = "ScreensaverCutter"
        const val MODEL = "screensaver/u2netp_320.tflite"
        // Two threads keep segmentation responsive while leaving cores free for 60fps TV UI / playback.
        const val DEFAULT_THREADS = 2
        val MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
        val STD = floatArrayOf(0.229f, 0.224f, 0.225f)
    }
}
