package com.mistral.procam.core

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import com.mistral.procam.ui.theme.blurAndSaturateInPlace
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

enum class IspProfile(val label: String, val badge: String, val subtitle: String) {
    OFF("RAW-Like", "OFF", "Zero computational enhancement"),
    NATURAL_HDR("Smart HDR", "HDR+", "Fast local shadow/highlight recovery & natural tone"),
    CRISP_PRO("Crisp Pro", "PRO+", "Clean micro-contrast & punchy optical clarity"),
    ULTRA_VIVID("Ultra Vivid", "VIVID", "Deep dynamic range & rich color vibrance"),
}

enum class CreativeEffect(val label: String) {
    NONE("None"),
    HALATION("Halation"),
    PRO_MIST("Pro-Mist"),
    VIGNETTE("Vignette"),
    FILM_GRAIN("35mm Grain"),
}

/**
 * High-speed native Skia-accelerated computational ISP pipeline (~25-40ms on 12MP images).
 *
 * Avoids slow 12-million-pixel Kotlin loops and high-ISO color smearing by using:
 * 1. 1/8-scale inverted-luminance dodge/burn Smart HDR composited via native Skia OVERLAY
 * 2. Native C++ SIMD ColorMatrix micro-contrast & vibrance
 * 3. Tiled grain shader, RadialGradient vignette, and 1/6-scale highlight bloom
 */
object AdvancedImageProcessor {

    private val grainTile: Bitmap by lazy {
        val size = 128
        val pixels = IntArray(size * size)
        var rng = 0x9E3779B9.toInt()
        for (i in pixels.indices) {
            rng = rng xor (rng shl 13)
            rng = rng xor (rng ushr 17)
            rng = rng xor (rng shl 5)
            val v = (128 + (((rng and 0xFF) - 128) * 0.55f).roundToInt()).coerceIn(0, 255)
            pixels[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, size, 0, 0, size, size)
        }
    }

    fun enhance(
        bitmap: Bitmap,
        profile: IspProfile,
        effect: CreativeEffect,
        @Suppress("UNUSED_PARAMETER") isoValue: Int? = null,
    ) {
        if (profile == IspProfile.OFF && effect == CreativeEffect.NONE) return
        val w = bitmap.width
        val h = bitmap.height
        if (w < 8 || h < 8) return

        val canvas = Canvas(bitmap)

        // 1. Fast Smart HDR local tone mapping (inverted-luminance dodge/burn veil at 1/8 scale)
        if (profile != IspProfile.OFF) {
            applyLocalHdrOverlay(canvas, bitmap, profile)
            applyProfileToneMatrix(canvas, bitmap, profile)
        }

        // 2. Optical Creative Effects
        when (effect) {
            CreativeEffect.HALATION -> applyHighlightBloom(bitmap, tint = Color.rgb(255, 118, 56), alpha = 105)
            CreativeEffect.PRO_MIST -> applyHighlightBloom(bitmap, tint = Color.rgb(255, 248, 240), alpha = 85)
            CreativeEffect.VIGNETTE -> applyVignette(canvas, w, h)
            CreativeEffect.FILM_GRAIN -> applyTiledGrain(canvas, w, h)
            CreativeEffect.NONE -> Unit
        }
    }

    private fun applyLocalHdrOverlay(canvas: Canvas, bitmap: Bitmap, profile: IspProfile) {
        val mapW = max(12, bitmap.width / 8)
        val mapH = max(12, bitmap.height / 8)
        val small = Bitmap.createScaledBitmap(bitmap, mapW, mapH, true)
        val pixels = IntArray(mapW * mapH)
        val temp = IntArray(mapW * mapH)
        small.getPixels(pixels, 0, mapW, 0, 0, mapW, mapH)
        small.recycle()

        // Inverted luminance veil: dark shadows -> bright (>128), bright highlights -> soft dark (<128)
        for (i in pixels.indices) {
            val c = pixels[i]
            val luma = (0.2126f * ((c ushr 16) and 0xFF) +
                0.7152f * ((c ushr 8) and 0xFF) +
                0.0722f * (c and 0xFF)).roundToInt().coerceIn(0, 255)
            val inv = 255 - luma
            pixels[i] = (0xFF shl 24) or (inv shl 16) or (inv shl 8) or inv
        }

        blurAndSaturateInPlace(pixels, temp, mapW, mapH, radius = 5, saturation = 1f)
        val hdrMap = Bitmap.createBitmap(mapW, mapH, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, mapW, 0, 0, mapW, mapH)
        }

        val overlayAlpha = when (profile) {
            IspProfile.NATURAL_HDR -> 42
            IspProfile.CRISP_PRO -> 32
            IspProfile.ULTRA_VIVID -> 52
            IspProfile.OFF -> 0
        }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            alpha = overlayAlpha
            xfermode = PorterDuffXfermode(PorterDuff.Mode.OVERLAY)
        }
        canvas.drawBitmap(hdrMap, null, Rect(0, 0, bitmap.width, bitmap.height), paint)
        hdrMap.recycle()
    }

    private fun applyProfileToneMatrix(canvas: Canvas, bitmap: Bitmap, profile: IspProfile) {
        val cm = ColorMatrix()
        when (profile) {
            IspProfile.NATURAL_HDR -> {
                cm.setSaturation(1.05f)
            }
            IspProfile.CRISP_PRO -> {
                cm.setSaturation(1.06f)
                val contrast = ColorMatrix(
                    floatArrayOf(
                        1.07f, 0f, 0f, 0f, -8f,
                        0f, 1.07f, 0f, 0f, -8f,
                        0f, 0f, 1.07f, 0f, -8f,
                        0f, 0f, 0f, 1f, 0f,
                    )
                )
                cm.postConcat(contrast)
            }
            IspProfile.ULTRA_VIVID -> {
                cm.setSaturation(1.18f)
                val punch = ColorMatrix(
                    floatArrayOf(
                        1.05f, 0f, 0f, 0f, -5f,
                        0f, 1.05f, 0f, 0f, -5f,
                        0f, 0f, 1.05f, 0f, -5f,
                        0f, 0f, 0f, 1f, 0f,
                    )
                )
                cm.postConcat(punch)
            }
            IspProfile.OFF -> return
        }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(bitmap, 0f, 0f, paint)
    }

    private fun applyTiledGrain(canvas: Canvas, w: Int, h: Int) {
        val paint = Paint().apply {
            shader = BitmapShader(grainTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            alpha = 30
            xfermode = PorterDuffXfermode(PorterDuff.Mode.OVERLAY)
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    }

    private fun lumaOf(c: Int): Float =
        0.2126f * ((c ushr 16) and 0xFF) + 0.7152f * ((c ushr 8) and 0xFF) + 0.0722f * (c and 0xFF)

    internal fun shadowHighlightGain(localLumaNorm: Float, profile: IspProfile): Float {
        if (profile == IspProfile.OFF) return 1f
        val l = localLumaNorm.coerceIn(0.02f, 1f)
        val shadowLift = when (profile) {
            IspProfile.NATURAL_HDR -> 0.24f
            IspProfile.CRISP_PRO -> 0.16f
            IspProfile.ULTRA_VIVID -> 0.28f
            IspProfile.OFF -> 0f
        }
        val highlightCompress = when (profile) {
            IspProfile.NATURAL_HDR -> 0.12f
            IspProfile.CRISP_PRO -> 0.08f
            IspProfile.ULTRA_VIVID -> 0.14f
            IspProfile.OFF -> 0f
        }
        return when {
            l < 0.36f -> 1f + shadowLift * ((0.36f - l) / 0.36f)
            l > 0.78f -> 1f - highlightCompress * ((l - 0.78f) / 0.22f)
            else -> 1f
        }
    }

    internal fun coredSharpenLuma(
        centerY: Float,
        avgNeighborY: Float,
        amount: Float,
        coringThreshold: Float = 5f,
    ): Float {
        val detail = centerY - avgNeighborY
        if (abs(detail) <= coringThreshold) return centerY
        return (centerY + detail * amount).coerceIn(0f, 255f)
    }

    internal fun skinSafeVibranceBoost(r: Int, g: Int, b: Int, strength: Float): Float {
        val maxC = maxOf(r, g, b)
        val minC = minOf(r, g, b)
        val sat = if (maxC > 0) (maxC - minC).toFloat() / maxC.toFloat() else 0f
        val isWarmSkin = r > g && g > b && (r - b) > 15
        val skinFactor = if (isWarmSkin) 0.30f else 1.0f
        return 1f + strength * (1f - sat) * skinFactor
    }

    private fun applyHighlightBloom(bitmap: Bitmap, tint: Int, alpha: Int) {
        val bw = max(8, bitmap.width / 6)
        val bh = max(8, bitmap.height / 6)
        val small = Bitmap.createScaledBitmap(bitmap, bw, bh, true)
        val pixels = IntArray(bw * bh)
        val temp = IntArray(bw * bh)
        small.getPixels(pixels, 0, bw, 0, 0, bw, bh)
        small.recycle()

        val tr = Color.red(tint) / 255f
        val tg = Color.green(tint) / 255f
        val tb = Color.blue(tint) / 255f

        for (i in pixels.indices) {
            val c = pixels[i]
            val luma = lumaOf(c)
            if (luma > 205f) {
                val strength = ((luma - 205f) / 50f).coerceIn(0f, 1f)
                val r = (255f * tr * strength).roundToInt().coerceIn(0, 255)
                val g = (255f * tg * strength).roundToInt().coerceIn(0, 255)
                val b = (255f * tb * strength).roundToInt().coerceIn(0, 255)
                pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            } else {
                pixels[i] = (0xFF shl 24)
            }
        }

        blurAndSaturateInPlace(pixels, temp, bw, bh, radius = 8, saturation = 1f)
        val bloomSmall = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, bw, 0, 0, bw, bh)
        }

        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            this.alpha = alpha
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
        canvas.drawBitmap(bloomSmall, null, Rect(0, 0, bitmap.width, bitmap.height), paint)
        bloomSmall.recycle()
    }

    private fun applyVignette(canvas: Canvas, w: Int, h: Int) {
        val cx = w / 2f
        val cy = h / 2f
        val radius = max(cx, cy) * 1.18f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx,
                cy,
                radius,
                intArrayOf(
                    Color.TRANSPARENT,
                    Color.argb(18, 0, 0, 0),
                    Color.argb(122, 0, 0, 0),
                ),
                floatArrayOf(0.45f, 0.72f, 1.0f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    }
}
