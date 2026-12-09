package com.nuvio.tv.screensaver

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.MlKit
import com.google.mlkit.common.sdkinternal.MlKitContext
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.Segmenter
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.nio.ByteOrder
import java.util.concurrent.Executor
import kotlin.coroutines.resume

/**
 * Finds the people in an artwork with ML Kit selfie segmentation, one image at a time on
 * [executor], only while the TV is dreaming. The model is bundled in the APK, so it works without
 * Google Play services (ML Kit's subject segmentation needs Play services to deliver its model,
 * which the TV edition doesn't). Pictures without a person get no cut-out and show one of the
 * layouts that don't need one.
 */
internal class SubjectCutter(private val context: Context, private val executor: Executor) {
    private var segmenter: Segmenter? = null

    private fun client(): Segmenter? {
        segmenter?.let { return it }
        return runCatching {
            // ML Kit normally initialises itself at app start (its init provider); a second
            // initialize() throws, so only do it when that didn't happen.
            runCatching { MlKitContext.getInstance() }.onFailure { MlKit.initialize(context.applicationContext) }
            Segmentation.getClient(
                SelfieSegmenterOptions.Builder()
                    .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
                    .setExecutor(executor)
                    .build(),
            )
        }.onFailure { Log.w(TAG, "segmentation unavailable", it) }.getOrNull().also { segmenter = it }
    }

    /** Foreground confidence (0..1) for each pixel of [small], row by row; null if it can't. */
    suspend fun confidence(small: Bitmap): FloatArray? {
        val client = client() ?: return null
        val mask = runCatching { await(client.process(InputImage.fromBitmap(small, 0))) }
            .onFailure { Log.w(TAG, "segmentation failed", it) }
            .getOrNull() ?: return null
        // Without enableRawSizeMask the mask is the input's size: one native-order float per pixel.
        if (mask.width != small.width || mask.height != small.height) return null
        val floats = mask.buffer.apply { rewind() }.order(ByteOrder.nativeOrder()).asFloatBuffer()
        val out = FloatArray(small.width * small.height)
        if (floats.remaining() < out.size) return null
        floats.get(out)
        return out
    }

    fun close() {
        runCatching { segmenter?.close() }
        segmenter = null
    }

    private suspend fun <T> await(task: Task<T>): T? = suspendCancellableCoroutine { cont ->
        task.addOnSuccessListener(executor) { if (cont.isActive) cont.resume(it) }
        task.addOnFailureListener(executor) { e ->
            Log.w(TAG, "task failed", e)
            if (cont.isActive) cont.resume(null)
        }
        task.addOnCanceledListener(executor) { if (cont.isActive) cont.resume(null) }
    }

    private companion object {
        const val TAG = "ScreensaverCutter"
    }
}
