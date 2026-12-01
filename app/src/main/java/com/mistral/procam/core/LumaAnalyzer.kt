package com.mistral.procam.core

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import java.nio.ByteBuffer

data class HistogramStats(
    val bins: FloatArray = FloatArray(0),
    val shadowClipPct: Float = 0f,
    val highlightClipPct: Float = 0f,
) {
    override fun equals(other: Any?): Boolean =
        other is HistogramStats &&
            bins.contentEquals(other.bins) &&
            shadowClipPct == other.shadowClipPct &&
            highlightClipPct == other.highlightClipPct

    override fun hashCode(): Int {
        var result = bins.contentHashCode()
        result = 31 * result + shadowClipPct.hashCode()
        result = 31 * result + highlightClipPct.hashCode()
        return result
    }
}

/**
 * Builds a luminance histogram from the preview stream.
 *
 * Works directly on the Y plane of the YUV_420_888 preview image: luminance is already isolated there,
 * so no colour conversion is needed. The plane is read with an absolute-index [ByteBuffer.get], which
 * is required because `rowStride` is usually larger than the image width — using the buffer position
 * or `array()` would shear the image on devices that pad rows.
 */
class LumaAnalyzer(
    private val binCount: Int = DEFAULT_BINS,
    private val onHistogram: (HistogramStats) -> Unit,
) : ImageAnalysis.Analyzer {

    private val bins = IntArray(binCount)
    private var frameCounter = 0

    override fun analyze(image: ImageProxy) {
        try {
            // Live histogram at 30-60 fps is pointless work; a few updates per second reads as live.
            if (frameCounter++ % FRAME_DECIMATION != 0) return

            val plane = image.planes.getOrNull(0) ?: return
            val buffer = plane.buffer
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride
            val width = image.width
            val height = image.height
            if (width <= 0 || height <= 0) return

            bins.fill(0)
            val columnStep = maxOf(pixelStride, (width / SAMPLE_COLUMNS) * pixelStride)
            val rowStep = maxOf(1, height / SAMPLE_ROWS)

            var y = 0
            while (y < height) {
                val rowStart = y * rowStride
                var x = 0
                while (x < width) {
                    val index = rowStart + x * pixelStride
                    if (index < buffer.limit()) {
                        val luma = buffer.get(index).toInt() and 0xFF
                        // 256 luma values mapped onto binCount buckets.
                        bins[(luma * binCount) shr 8]++
                    }
                    x += columnStep / pixelStride
                }
                y += rowStep
            }

            onHistogram(stats(bins))
        } catch (_: IllegalStateException) {
            // The image was closed out from under us during a rebind; nothing to report.
        } finally {
            image.close()
        }
    }

    companion object {
        const val DEFAULT_BINS = 64
        private const val SAMPLE_COLUMNS = 96
        private const val SAMPLE_ROWS = 96
        private const val FRAME_DECIMATION = 4

        /** Normalises a raw histogram into 0..1 heights for drawing. */
        fun normalise(bins: IntArray): FloatArray {
            val peak = bins.maxOrNull() ?: 0
            if (peak <= 0) return FloatArray(bins.size)
            return FloatArray(bins.size) { bins[it].toFloat() / peak }
        }

        fun stats(bins: IntArray): HistogramStats {
            val norm = normalise(bins)
            val total = bins.sum().toFloat()
            if (total <= 0f || bins.size < 4) return HistogramStats(norm, 0f, 0f)
            val shadow = (bins[0] + bins[1]) * 100f / total
            val highlight = (bins[bins.lastIndex] + bins[bins.lastIndex - 1]) * 100f / total
            return HistogramStats(norm, shadow, highlight)
        }
    }
}
