package com.mistral.procam.ui.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Stable
class GlassBackdropState {
    var rootSize: IntSize by mutableStateOf(IntSize.Zero)
    var frameBitmap: ImageBitmap? by mutableStateOf(null)
    var frameTick: Int by mutableIntStateOf(0)
}

val LocalGlassBackdrop = compositionLocalOf { GlassBackdropState() }

private const val BACKDROP_W = 108
private const val BACKDROP_H = 192

@Composable
fun RememberLiveGlassBackdrop(
    previewView: PreviewView?,
    active: Boolean,
): GlassBackdropState {
    val state = remember { GlassBackdropState() }

    val buffers = remember {
        BackdropBuffers(
            scratch = Bitmap.createBitmap(BACKDROP_W, BACKDROP_H, Bitmap.Config.ARGB_8888),
            transformed = Bitmap.createBitmap(BACKDROP_W, BACKDROP_H, Bitmap.Config.ARGB_8888),
            bufA = Bitmap.createBitmap(BACKDROP_W, BACKDROP_H, Bitmap.Config.ARGB_8888),
            bufB = Bitmap.createBitmap(BACKDROP_W, BACKDROP_H, Bitmap.Config.ARGB_8888),
            srcPixels = IntArray(BACKDROP_W * BACKDROP_H),
            tmpPixels = IntArray(BACKDROP_W * BACKDROP_H),
            paint = Paint(Paint.FILTER_BITMAP_FLAG),
        )
    }

    LaunchedEffect(previewView, active) {
        if (!active || previewView == null) return@LaunchedEffect
        var useA = true
        while (isActive) {
            val tv = findTextureView(previewView)
            if (tv != null && tv.isAvailable && tv.width > 0 && tv.height > 0) {
                val captured = runCatching {
                    tv.getBitmap(buffers.scratch)
                    val m = tv.getTransform(Matrix())
                    val sx = BACKDROP_W.toFloat() / tv.width.toFloat()
                    val sy = BACKDROP_H.toFloat() / tv.height.toFloat()
                    m.preScale(1f / sx, 1f / sy)
                    m.postScale(sx, sy)
                    val c = Canvas(buffers.transformed)
                    c.drawBitmap(buffers.scratch, m, buffers.paint)
                    true
                }.getOrDefault(false)

                if (captured) {
                    val targetBuf = if (useA) buffers.bufA else buffers.bufB
                    withContext(Dispatchers.Default) {
                        buffers.transformed.getPixels(
                            buffers.srcPixels, 0, BACKDROP_W, 0, 0, BACKDROP_W, BACKDROP_H
                        )
                        blurAndSaturateInPlace(
                            pixels = buffers.srcPixels,
                            temp = buffers.tmpPixels,
                            w = BACKDROP_W,
                            h = BACKDROP_H,
                            radius = 6,
                            saturation = 1.30f,
                        )
                        targetBuf.setPixels(
                            buffers.srcPixels, 0, BACKDROP_W, 0, 0, BACKDROP_W, BACKDROP_H
                        )
                    }
                    state.frameBitmap = targetBuf.asImageBitmap()
                    state.frameTick++
                    useA = !useA
                }
            }
            delay(36L)
        }
    }

    return state
}

private class BackdropBuffers(
    val scratch: Bitmap,
    val transformed: Bitmap,
    val bufA: Bitmap,
    val bufB: Bitmap,
    val srcPixels: IntArray,
    val tmpPixels: IntArray,
    val paint: Paint,
)

private fun findTextureView(view: View): TextureView? {
    if (view is TextureView) return view
    if (view is ViewGroup) {
        for (i in 0 until view.childCount) {
            findTextureView(view.getChildAt(i))?.let { return it }
        }
    }
    return null
}

/**
 * 3-pass separable sliding-window box blur (approximating Gaussian frosted glass) +
 * vibrance/saturation boost in O(1) per pixel. Pure Kotlin for direct JVM unit testing.
 */
internal fun blurAndSaturateInPlace(
    pixels: IntArray,
    temp: IntArray,
    w: Int,
    h: Int,
    radius: Int = 6,
    saturation: Float = 1.30f,
) {
    if (w <= 0 || h <= 0 || pixels.size < w * h || temp.size < w * h) return
    val r = radius.coerceIn(1, minOf(w, h) / 2)

    repeat(3) {
        boxBlurHorizontal(pixels, temp, w, h, r)
        boxBlurVertical(temp, pixels, w, h, r)
    }

    if (saturation != 1f) {
        val count = w * h
        for (i in 0 until count) {
            val c = pixels[i]
            val red = (c ushr 16) and 0xFF
            val green = (c ushr 8) and 0xFF
            val blue = c and 0xFF
            val luma = 0.2126f * red + 0.7152f * green + 0.0722f * blue
            val nr = (luma + (red - luma) * saturation).roundToInt().coerceIn(0, 255)
            val ng = (luma + (green - luma) * saturation).roundToInt().coerceIn(0, 255)
            val nb = (luma + (blue - luma) * saturation).roundToInt().coerceIn(0, 255)
            pixels[i] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
        }
    }
}

private fun boxBlurHorizontal(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
    val div = 2 * r + 1
    for (y in 0 until h) {
        val row = y * w
        var sumR = 0
        var sumG = 0
        var sumB = 0
        for (i in -r..r) {
            val c = src[row + i.coerceIn(0, w - 1)]
            sumR += (c ushr 16) and 0xFF
            sumG += (c ushr 8) and 0xFF
            sumB += c and 0xFF
        }
        for (x in 0 until w) {
            dst[row + x] = (0xFF shl 24) or ((sumR / div) shl 16) or ((sumG / div) shl 8) or (sumB / div)
            val outIdx = (x - r).coerceIn(0, w - 1)
            val inIdx = (x + r + 1).coerceIn(0, w - 1)
            val cOut = src[row + outIdx]
            val cIn = src[row + inIdx]
            sumR += ((cIn ushr 16) and 0xFF) - ((cOut ushr 16) and 0xFF)
            sumG += ((cIn ushr 8) and 0xFF) - ((cOut ushr 8) and 0xFF)
            sumB += (cIn and 0xFF) - (cOut and 0xFF)
        }
    }
}

private fun boxBlurVertical(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
    val div = 2 * r + 1
    for (x in 0 until w) {
        var sumR = 0
        var sumG = 0
        var sumB = 0
        for (i in -r..r) {
            val c = src[i.coerceIn(0, h - 1) * w + x]
            sumR += (c ushr 16) and 0xFF
            sumG += (c ushr 8) and 0xFF
            sumB += c and 0xFF
        }
        for (y in 0 until h) {
            dst[y * w + x] = (0xFF shl 24) or ((sumR / div) shl 16) or ((sumG / div) shl 8) or (sumB / div)
            val outIdx = (y - r).coerceIn(0, h - 1) * w + x
            val inIdx = (y + r + 1).coerceIn(0, h - 1) * w + x
            val cOut = src[outIdx]
            val cIn = src[inIdx]
            sumR += ((cIn ushr 16) and 0xFF) - ((cOut ushr 16) and 0xFF)
            sumG += ((cIn ushr 8) and 0xFF) - ((cOut ushr 8) and 0xFF)
            sumB += (cIn and 0xFF) - (cOut and 0xFF)
        }
    }
}
