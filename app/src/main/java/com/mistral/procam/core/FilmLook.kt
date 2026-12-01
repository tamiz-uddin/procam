package com.mistral.procam.core

import android.graphics.ColorMatrix as AndroidColorMatrix
import android.graphics.Rect
import androidx.compose.ui.graphics.ColorMatrix as ComposeColorMatrix
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Real-time GPU & JPEG film simulation profiles inspired by Leica LUX, Hasselblad Natural Color,
 * and cinema LUTs. Both live preview (API 31+ RenderEffect) and saved JPEG (ColorMatrixColorFilter)
 * derive from the exact same 4x5 matrix so viewfinder and output match.
 */
enum class FilmLook(
    val label: String,
    val shortCode: String,
    val accentHex: Long,
) {
    STANDARD("Standard", "STD", 0xFFFFFFFF),
    LEICA_NATURAL("Leica Natural", "NAT", 0xFFF5C86B),
    VIVID_CHROME("Vivid Chrome", "VIV", 0xFF38BDF8),
    WARM_GOLD("Golden Hour", "GOLD", 0xFFFBBF24),
    COOL_CINEMA("Teal Cinema", "CINE", 0xFF2DD4BF),
    MONO_NOIR("Silver B&W", "B&W", 0xFFE4E4E7),
    ;

    fun rawColorMatrix(): FloatArray = when (this) {
        STANDARD -> floatArrayOf(
            1f, 0f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f, 0f,
            0f, 0f, 1f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )

        // Subtle contrast lift, warm mids, restrained 0.94 saturation for filmic skin tones.
        LEICA_NATURAL -> combine(
            saturationMatrix(0.94f),
            contrastMatrix(1.06f, -6f),
            floatArrayOf(
                1.02f, 0f, 0f, 0f, 2f,
                0f, 1.00f, 0f, 0f, 1f,
                0f, 0f, 0.96f, 0f, -2f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )

        // Crisp 1.24 saturation & punchy contrast.
        VIVID_CHROME -> combine(
            saturationMatrix(1.24f),
            contrastMatrix(1.09f, -9f),
        )

        // Warm amber highlights & golden hour tint.
        WARM_GOLD -> combine(
            saturationMatrix(1.10f),
            contrastMatrix(1.04f, -4f),
            floatArrayOf(
                1.08f, 0f, 0f, 0f, 6f,
                0f, 1.02f, 0f, 0f, 2f,
                0f, 0f, 0.86f, 0f, -6f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )

        // Cool shadows, teal-cyan cinema grade.
        COOL_CINEMA -> combine(
            saturationMatrix(0.92f),
            contrastMatrix(1.10f, -10f),
            floatArrayOf(
                0.92f, 0f, 0f, 0f, -4f,
                0f, 1.03f, 0f, 0f, 2f,
                0f, 0f, 1.09f, 0f, 6f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )

        // Rec.709 luminance monochrome with crisp silver-halide contrast.
        MONO_NOIR -> combine(
            floatArrayOf(
                0.2126f, 0.7152f, 0.0722f, 0f, 0f,
                0.2126f, 0.7152f, 0.0722f, 0f, 0f,
                0.2126f, 0.7152f, 0.0722f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            ),
            contrastMatrix(1.18f, -18f),
        )
    }

    fun toAndroidColorMatrix(): AndroidColorMatrix = AndroidColorMatrix(rawColorMatrix())

    fun toComposeColorMatrix(): ComposeColorMatrix = ComposeColorMatrix(rawColorMatrix())

    companion object {
        private fun saturationMatrix(sat: Float): FloatArray {
            val invSat = 1f - sat
            val r = 0.213f * invSat
            val g = 0.715f * invSat
            val b = 0.072f * invSat
            return floatArrayOf(
                r + sat, g, b, 0f, 0f,
                r, g + sat, b, 0f, 0f,
                r, g, b + sat, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            )
        }

        private fun contrastMatrix(scale: Float, translate: Float): FloatArray = floatArrayOf(
            scale, 0f, 0f, 0f, translate,
            0f, scale, 0f, 0f, translate,
            0f, 0f, scale, 0f, translate,
            0f, 0f, 0f, 1f, 0f,
        )

        private fun combine(vararg matrices: FloatArray): FloatArray {
            var acc = matrices.first().copyOf()
            for (i in 1 until matrices.size) {
                acc = multiply(matrices[i], acc)
            }
            return acc
        }

        private fun multiply(a: FloatArray, b: FloatArray): FloatArray {
            val out = FloatArray(20)
            for (row in 0 until 4) {
                val ro = row * 5
                for (col in 0 until 4) {
                    out[ro + col] =
                        a[ro] * b[col] +
                        a[ro + 1] * b[5 + col] +
                        a[ro + 2] * b[10 + col] +
                        a[ro + 3] * b[15 + col]
                }
                out[ro + 4] =
                    a[ro] * b[4] +
                    a[ro + 1] * b[9] +
                    a[ro + 2] * b[14] +
                    a[ro + 3] * b[19] +
                    a[ro + 4]
            }
            return out
        }
    }
}

data class CropBounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

/**
 * Framing aspect ratios from classic 4:3 sensor native to 2.39:1 Anamorphic Cinema.
 */
enum class AspectRatio(val label: String, val widthToHeightPortrait: Float?) {
    RATIO_4_3("4:3", 3f / 4f),
    RATIO_16_9("16:9", 9f / 16f),
    RATIO_1_1("1:1", 1f),
    RATIO_CINEMA("2.39:1", 1f / 2.39f),
    FULL("FULL", null),
    ;

    fun computeCropBounds(srcWidth: Int, srcHeight: Int): CropBounds {
        if (srcWidth <= 0 || srcHeight <= 0) return CropBounds(0, 0, srcWidth, srcHeight)
        val portraitRatio = widthToHeightPortrait ?: return CropBounds(0, 0, srcWidth, srcHeight)

        val targetRatio = if (srcWidth > srcHeight) 1f / portraitRatio else portraitRatio
        val currentRatio = srcWidth.toFloat() / srcHeight.toFloat()

        if (abs(currentRatio - targetRatio) < 0.01f) {
            return CropBounds(0, 0, srcWidth, srcHeight)
        }

        return if (currentRatio > targetRatio) {
            // Source is wider than target -> crop left & right.
            val newW = (srcHeight * targetRatio).roundToInt().coerceIn(1, srcWidth)
            val left = (srcWidth - newW) / 2
            CropBounds(left, 0, left + newW, srcHeight)
        } else {
            // Source is taller than target -> crop top & bottom.
            val newH = (srcWidth / targetRatio).roundToInt().coerceIn(1, srcHeight)
            val top = (srcHeight - newH) / 2
            CropBounds(0, top, srcWidth, top + newH)
        }
    }

    fun cropRect(srcWidth: Int, srcHeight: Int): Rect =
        computeCropBounds(srcWidth, srcHeight).let { Rect(it.left, it.top, it.right, it.bottom) }
}
