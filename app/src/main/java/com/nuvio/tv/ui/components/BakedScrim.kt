package com.nuvio.tv.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt

/**
 * Large gradient scrims drawn as a small pre-rendered bitmap, stretched with bilinear filtering.
 *
 * A multi-stop gradient brush is evaluated per pixel by the GPU on every frame; on the box's
 * Mali-G31 full-screen gradients were the largest part of a Home frame's GPU time. Gradients are
 * smooth ramps, so a low-resolution bake sampled bilinearly matches them to within about one
 * 8-bit level, for the cost of one texture lookup per pixel.
 *
 * [draw] paints the scrim into a [width] x [height] canvas (density 1, LTR); it runs once per
 * [key] (include every colour the scrim uses in the key). Use enough pixels along a direction to
 * resolve the brush's stops (a 1/4-scale bake is plenty for screen-sized ramps).
 */
object BakedScrims {
    private const val MaxEntries = 16
    private val cache = LinkedHashMap<Any, ImageBitmap>()

    fun get(key: Any, width: Int, height: Int, draw: DrawScope.() -> Unit): ImageBitmap {
        cache[key]?.let { return it }
        val bitmap = ImageBitmap(width, height)
        CanvasDrawScope().draw(
            density = Density(1f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = Canvas(bitmap),
            size = Size(width.toFloat(), height.toFloat()),
            block = draw
        )
        bitmap.prepareToDraw()
        if (cache.size >= MaxEntries) cache.remove(cache.keys.first())
        cache[key] = bitmap
        return bitmap
    }
}

/** Draws the baked scrim (see [BakedScrims]) stretched over this element, behind its content. */
fun Modifier.bakedScrim(
    key: Any,
    width: Int,
    height: Int,
    draw: DrawScope.() -> Unit
): Modifier = drawWithCache {
    val bitmap = BakedScrims.get(key, width, height, draw)
    val dst = IntSize(size.width.roundToInt(), size.height.roundToInt())
    onDrawBehind {
        drawImage(image = bitmap, dstSize = dst, filterQuality = FilterQuality.Low)
    }
}
