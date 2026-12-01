package com.mistral.procam.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

enum class WatermarkStyle(val label: String, val subtitle: String) {
    OFF("Off", "Clean original photo"),
    GALLERY_DARK("Obsidian Frame", "Dark Leica-style gallery border + EXIF"),
    GALLERY_LIGHT("Gallery Ivory", "Classic exhibition white border + EXIF"),
    GLASS_BADGE("Liquid Glass", "Frosted translucent corner badge"),
    FILM_STAMP("35mm Stamp", "Minimal warm-gold cinema metadata"),
}

data class ShotMetadata(
    val modelTitle: String = (Build.MODEL ?: "PROCAM").uppercase(),
    val focalMm: String? = null,
    val aperture: String? = null,
    val shutter: String? = null,
    val iso: String? = null,
    val timestamp: String = "",
)

/**
 * Single-pass post-processing applied to a captured still before it becomes visible in the gallery.
 *
 * Handles selfie mirroring, aspect-ratio cropping, film-look colour grading, multi-style EXIF
 * watermarks, EXIF tag preservation, and fast 128px thumbnail generation in one decode -> encode pass.
 */
object ImageFinisher {

    data class Request(
        val mirrorHorizontally: Boolean = false,
        val aspectRatio: AspectRatio = AspectRatio.RATIO_4_3,
        val filmLook: FilmLook = FilmLook.STANDARD,
        val ispProfile: IspProfile = IspProfile.NATURAL_HDR,
        val creativeEffect: CreativeEffect = CreativeEffect.NONE,
        val portraitMode: Boolean = false,
        val portraitFStop: Float = 2.0f,
        val portraitEffect: PortraitEffect = PortraitEffect.NATURAL,
        val focusNormX: Float = 0.5f,
        val focusNormY: Float = 0.46f,
        val isoValue: Int? = null,
        val watermarkStyle: WatermarkStyle = WatermarkStyle.OFF,
        val watermarkTitle: String = "",
        val showExif: Boolean = true,
        val showTimestamp: Boolean = true,
        val fallbackMetadata: ShotMetadata = ShotMetadata(),
    ) {
        val isNoop: Boolean
            get() = !mirrorHorizontally &&
                (aspectRatio == AspectRatio.FULL || aspectRatio == AspectRatio.RATIO_4_3) &&
                filmLook == FilmLook.STANDARD &&
                ispProfile == IspProfile.OFF &&
                creativeEffect == CreativeEffect.NONE &&
                !portraitMode &&
                watermarkStyle == WatermarkStyle.OFF
    }

    data class FinishResult(
        val modified: Boolean,
        val thumbnail: Bitmap?,
    )

    private const val JPEG_QUALITY = 94
    private const val THUMB_MAX_PX = 160

    private val PRESERVED_EXIF_TAGS = arrayOf(
        ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MODEL,
        ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_FOCAL_LENGTH,
        ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
        ExifInterface.TAG_F_NUMBER,
        ExifInterface.TAG_EXPOSURE_TIME,
        ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
        ExifInterface.TAG_GPS_LATITUDE,
        ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF,
    )

    fun formatExifLine(
        focalMm: String?,
        aperture: String?,
        shutter: String?,
        iso: String?,
    ): String = listOfNotNull(
        focalMm?.takeIf { it.isNotBlank() },
        aperture?.takeIf { it.isNotBlank() },
        shutter?.takeIf { it.isNotBlank() },
        iso?.takeIf { it.isNotBlank() },
    ).joinToString("  ")

    fun finish(context: Context, uri: Uri, request: Request): FinishResult {
        val resolver = context.contentResolver

        if (request.isNoop) {
            val thumb = decodeThumbnailOnly(context, uri)
            return FinishResult(modified = false, thumbnail = thumb)
        }

        val savedTags = mutableMapOf<String, String>()
        var orientation = ExifInterface.ORIENTATION_NORMAL
        var resolvedMeta = request.fallbackMetadata

        runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                orientation = exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
                for (tag in PRESERVED_EXIF_TAGS) {
                    exif.getAttribute(tag)?.let { savedTags[tag] = it }
                }
                resolvedMeta = readRealExif(exif, request.fallbackMetadata)
            }
        }

        var source: Bitmap? = null
        var oriented: Bitmap? = null
        var processed: Bitmap? = null
        var output: Bitmap? = null

        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val sampleSize = if (bounds.outWidth.toLong() * bounds.outHeight > 16_500_000L) 2 else 1

            source = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(
                    stream,
                    null,
                    BitmapFactory.Options().apply {
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                        inSampleSize = sampleSize
                        inScaled = false
                    },
                )
            } ?: return FinishResult(modified = false, thumbnail = null)

            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    matrix.postRotate(90f); matrix.postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    matrix.postRotate(270f); matrix.postScale(-1f, 1f)
                }
                else -> Unit
            }
            if (request.mirrorHorizontally) {
                matrix.postScale(-1f, 1f)
            }

            oriented = if (!matrix.isIdentity) {
                Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true).also {
                    if (it !== source) source.recycle()
                }
            } else {
                source
            }
            source = null

            val crop = request.aspectRatio.cropRect(oriented.width, oriented.height)
            val photoW = crop.width().coerceAtLeast(1)
            val photoH = crop.height().coerceAtLeast(1)

            // Crop into mutable working bitmap so Portrait + Computational ISP run cleanly in-place
            processed = Bitmap.createBitmap(photoW, photoH, Bitmap.Config.ARGB_8888)
            Canvas(processed).drawBitmap(
                oriented,
                crop,
                Rect(0, 0, photoW, photoH),
                Paint(Paint.FILTER_BITMAP_FLAG),
            )
            oriented.recycle()
            oriented = null

            if (request.portraitMode) {
                val portraitOut = PortraitProcessor.process(
                    source = processed,
                    fStop = request.portraitFStop,
                    effect = request.portraitEffect,
                    focusNormX = request.focusNormX,
                    focusNormY = request.focusNormY,
                )
                if (portraitOut !== processed) {
                    processed.recycle()
                    processed = portraitOut
                }
            }

            val resolvedIso = request.isoValue
                ?: resolvedMeta.iso?.removePrefix("ISO ")?.trim()?.toIntOrNull()
            AdvancedImageProcessor.enhance(
                bitmap = processed,
                profile = request.ispProfile,
                effect = request.creativeEffect,
                isoValue = resolvedIso,
            )

            val isFrameStyle = request.watermarkStyle == WatermarkStyle.GALLERY_DARK ||
                request.watermarkStyle == WatermarkStyle.GALLERY_LIGHT
            val frameH = if (isFrameStyle) {
                (min(photoW, photoH) * 0.145f).roundToInt().coerceAtLeast(110)
            } else {
                0
            }

            if (frameH == 0 && request.filmLook == FilmLook.STANDARD) {
                // Zero-copy reuse of processed bitmap when no gallery border or look matrix is needed
                output = processed
                processed = null
            } else {
                output = Bitmap.createBitmap(photoW, photoH + frameH, Bitmap.Config.ARGB_8888)
                val photoPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                    if (request.filmLook != FilmLook.STANDARD) {
                        colorFilter = ColorMatrixColorFilter(request.filmLook.toAndroidColorMatrix())
                    }
                }
                Canvas(output).drawBitmap(processed, 0f, 0f, photoPaint)
                processed.recycle()
                processed = null
            }
            val canvas = Canvas(output)

            val displayTitle = request.watermarkTitle.trim()
                .ifEmpty { resolvedMeta.modelTitle }
                .uppercase()

            val exifText = if (request.showExif) {
                formatExifLine(
                    resolvedMeta.focalMm,
                    resolvedMeta.aperture,
                    resolvedMeta.shutter,
                    resolvedMeta.iso,
                )
            } else {
                ""
            }
            val timeText = if (request.showTimestamp) resolvedMeta.timestamp else ""

            when (request.watermarkStyle) {
                WatermarkStyle.OFF -> Unit
                WatermarkStyle.GALLERY_DARK -> drawGalleryFrame(
                    canvas = canvas,
                    width = photoW,
                    photoHeight = photoH,
                    frameHeight = frameH,
                    dark = true,
                    title = displayTitle,
                    exif = exifText,
                    timestamp = timeText,
                )
                WatermarkStyle.GALLERY_LIGHT -> drawGalleryFrame(
                    canvas = canvas,
                    width = photoW,
                    photoHeight = photoH,
                    frameHeight = frameH,
                    dark = false,
                    title = displayTitle,
                    exif = exifText,
                    timestamp = timeText,
                )
                WatermarkStyle.GLASS_BADGE -> drawGlassBadge(
                    canvas = canvas,
                    width = photoW,
                    height = photoH,
                    title = displayTitle,
                    exif = exifText,
                    timestamp = timeText,
                )
                WatermarkStyle.FILM_STAMP -> drawFilmStamp(
                    canvas = canvas,
                    width = photoW,
                    height = photoH,
                    title = displayTitle,
                    exif = exifText,
                    timestamp = timeText,
                )
            }

            val stream = resolver.openOutputStream(uri, "wt")
                ?: return FinishResult(modified = false, thumbnail = createThumbnail(output))
            stream.use { output.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }

            // Restore EXIF tags and normalize orientation because pixels are now upright.
            runCatching {
                resolver.openFileDescriptor(uri, "rw")?.use { pfd ->
                    val outExif = ExifInterface(pfd.fileDescriptor)
                    savedTags.forEach { (tag, value) -> outExif.setAttribute(tag, value) }
                    outExif.setAttribute(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL.toString(),
                    )
                    outExif.saveAttributes()
                }
            }

            val thumb = createThumbnail(output)
            FinishResult(modified = true, thumbnail = thumb)
        } catch (_: OutOfMemoryError) {
            FinishResult(modified = false, thumbnail = decodeThumbnailOnly(context, uri))
        } catch (_: Exception) {
            FinishResult(modified = false, thumbnail = decodeThumbnailOnly(context, uri))
        } finally {
            source?.takeIf { !it.isRecycled }?.recycle()
            oriented?.takeIf { !it.isRecycled }?.recycle()
            processed?.takeIf { !it.isRecycled }?.recycle()
            output?.takeIf { !it.isRecycled }?.recycle()
        }
    }

    private fun readRealExif(exif: ExifInterface, fallback: ShotMetadata): ShotMetadata {
        val focal35 = exif.getAttributeInt(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, 0)
        val focalRaw = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0)
        val focalStr = when {
            focal35 > 0 -> "${focal35}mm"
            focalRaw > 0.0 -> "${focalRaw.roundToInt()}mm"
            else -> fallback.focalMm
        }

        val fNum = exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0)
        val apertureStr = if (fNum > 0.0) {
            String.format(java.util.Locale.US, "f/%.1f", fNum)
        } else {
            fallback.aperture
        }

        val expSec = exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0)
        val shutterStr = when {
            expSec >= 1.0 -> String.format(java.util.Locale.US, "%.1fs", expSec)
            expSec > 0.0 -> "1/${(1.0 / expSec).roundToInt()}s"
            else -> fallback.shutter
        }

        val isoInt = exif.getAttributeInt(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, 0)
        val isoStr = if (isoInt > 0) "ISO $isoInt" else fallback.iso

        val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.takeIf { it.isNotBlank() }
            ?: fallback.modelTitle

        return ShotMetadata(
            modelTitle = model.uppercase(),
            focalMm = focalStr,
            aperture = apertureStr,
            shutter = shutterStr,
            iso = isoStr,
            timestamp = fallback.timestamp,
        )
    }

    private fun decodeThumbnailOnly(context: Context, uri: Uri): Bitmap? = runCatching {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val maxDim = max(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        var sample = 1
        while (maxDim / (sample * 2) >= THUMB_MAX_PX) sample *= 2

        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(
                it,
                null,
                BitmapFactory.Options().apply { inSampleSize = sample },
            )
        } ?: return null

        val orientation = resolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        } ?: ExifInterface.ORIENTATION_NORMAL

        val rotated = if (orientation != ExifInterface.ORIENTATION_NORMAL) {
            val m = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            }
            if (!m.isIdentity) {
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }
        } else {
            decoded
        }
        createThumbnail(rotated).also { if (it !== rotated) rotated.recycle() }
    }.getOrNull()

    private fun createThumbnail(source: Bitmap): Bitmap {
        val scale = THUMB_MAX_PX.toFloat() / max(source.width, source.height).coerceAtLeast(1)
        if (scale >= 1f) return source.copy(Bitmap.Config.ARGB_8888, false)
        val w = (source.width * scale).roundToInt().coerceAtLeast(1)
        val h = (source.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, w, h, true)
    }

    /**
     * Leica LUX / Hasselblad Master inspired exhibition frame:
     * Left: 6-blade geometric aperture emblem + bold uppercase camera/custom signature + subtitle
     * Right: Vertical hairline divider + crisp EXIF telemetry + muted timestamp
     */
    private fun drawGalleryFrame(
        canvas: Canvas,
        width: Int,
        photoHeight: Int,
        frameHeight: Int,
        dark: Boolean,
        title: String,
        exif: String,
        timestamp: String,
    ) {
        val bg = if (dark) Color.rgb(12, 12, 15) else Color.rgb(250, 249, 245)
        val fgPrimary = if (dark) Color.rgb(245, 245, 247) else Color.rgb(18, 18, 22)
        val fgSecondary = if (dark) Color.argb(175, 245, 245, 247) else Color.argb(165, 18, 18, 22)
        val accent = if (dark) Color.rgb(245, 200, 107) else Color.rgb(212, 46, 46)
        val dividerColor = if (dark) Color.argb(55, 255, 255, 255) else Color.argb(45, 0, 0, 0)

        canvas.drawRect(
            0f,
            photoHeight.toFloat(),
            width.toFloat(),
            (photoHeight + frameHeight).toFloat(),
            Paint().apply { color = bg },
        )

        // Subtle top separator line between photo and frame
        canvas.drawLine(
            0f,
            photoHeight.toFloat(),
            width.toFloat(),
            photoHeight.toFloat(),
            Paint().apply {
                color = dividerColor
                strokeWidth = max(1f, frameHeight * 0.012f)
            },
        )

        val padX = width * 0.042f
        val centerY = photoHeight + frameHeight * 0.5f

        // Geometric aperture badge on the left
        val emblemR = frameHeight * 0.24f
        val emblemCx = padX + emblemR
        drawApertureEmblem(canvas, emblemCx, centerY, emblemR, accent, fgPrimary)

        val textStartX = emblemCx + emblemR + frameHeight * 0.20f

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fgPrimary
            textSize = frameHeight * 0.23f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.12f
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fgSecondary
            textSize = frameHeight * 0.14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            letterSpacing = 0.18f
        }

        canvas.drawText(title, textStartX, centerY - frameHeight * 0.02f, titlePaint)
        canvas.drawText("OPTICAL MASTER", textStartX, centerY + frameHeight * 0.19f, subPaint)

        // Right block: EXIF + timestamp separated by vertical hairline
        if (exif.isNotEmpty() || timestamp.isNotEmpty()) {
            val exifPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fgPrimary
                textSize = frameHeight * 0.185f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.RIGHT
                letterSpacing = 0.04f
            }
            val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fgSecondary
                textSize = frameHeight * 0.145f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                textAlign = Paint.Align.RIGHT
                letterSpacing = 0.05f
            }

            val rightX = width - padX
            val exifW = if (exif.isNotEmpty()) exifPaint.measureText(exif) else 0f
            val timeW = if (timestamp.isNotEmpty()) timePaint.measureText(timestamp) else 0f
            val rightBlockW = max(exifW, timeW)

            if (exif.isNotEmpty() && timestamp.isNotEmpty()) {
                canvas.drawText(exif, rightX, centerY - frameHeight * 0.02f, exifPaint)
                canvas.drawText(timestamp, rightX, centerY + frameHeight * 0.19f, timePaint)
            } else if (exif.isNotEmpty()) {
                canvas.drawText(exif, rightX, centerY + frameHeight * 0.07f, exifPaint)
            } else {
                canvas.drawText(timestamp, rightX, centerY + frameHeight * 0.07f, timePaint)
            }

            val lineX = rightX - rightBlockW - frameHeight * 0.22f
            if (lineX > textStartX + titlePaint.measureText(title) + 16f) {
                canvas.drawLine(
                    lineX,
                    centerY - frameHeight * 0.24f,
                    lineX,
                    centerY + frameHeight * 0.24f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = dividerColor
                        strokeWidth = max(1.5f, frameHeight * 0.015f)
                    },
                )
            }
        }
    }

    private fun drawApertureEmblem(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        accent: Int,
        ringColor: Int,
    ) {
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = radius * 0.14f
            color = ringColor
        }
        canvas.drawCircle(cx, cy, radius, ringPaint)

        val bladePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = radius * 0.10f
            color = accent
        }
        val innerR = radius * 0.44f
        val outerR = radius * 0.88f
        for (i in 0 until 6) {
            val a1 = Math.toRadians(i * 60.0)
            val a2 = Math.toRadians(i * 60.0 + 48.0)
            canvas.drawLine(
                cx + (innerR * cos(a1)).toFloat(),
                cy + (innerR * sin(a1)).toFloat(),
                cx + (outerR * cos(a2)).toFloat(),
                cy + (outerR * sin(a2)).toFloat(),
                bladePaint,
            )
        }
        canvas.drawCircle(cx, cy, radius * 0.20f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent })
    }

    /**
     * Frosted Liquid Glass corner badge with top specular highlight and warm gold hairline.
     */
    private fun drawGlassBadge(
        canvas: Canvas,
        width: Int,
        height: Int,
        title: String,
        exif: String,
        timestamp: String,
    ) {
        val unit = min(width, height) / 100f
        val margin = unit * 3.4f
        val padX = unit * 2.4f
        val padY = unit * 1.7f

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = unit * 2.4f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.13f
        }
        val exifPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(235, 255, 255, 255)
            textSize = unit * 1.65f
            letterSpacing = 0.05f
        }
        val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(175, 255, 255, 255)
            textSize = unit * 1.4f
            letterSpacing = 0.04f
        }

        val contentW = maxOf(
            titlePaint.measureText(title),
            if (exif.isNotEmpty()) exifPaint.measureText(exif) else 0f,
            if (timestamp.isNotEmpty()) timePaint.measureText(timestamp) else 0f,
        )

        val ruleH = unit * 0.34f
        val lineGap = unit * 0.85f
        var blockH = ruleH + lineGap + unit * 2.4f
        if (exif.isNotEmpty()) blockH += lineGap + unit * 1.65f
        if (timestamp.isNotEmpty()) blockH += lineGap * 0.8f + unit * 1.4f

        val panelW = min(contentW + padX * 2f, width - margin * 2f)
        val panelH = blockH + padY * 2f
        val left = width - margin - panelW
        val top = height - margin - panelH
        val panel = RectF(left, top, left + panelW, top + panelH)
        val radius = unit * 2.0f

        // Layered frosted scrim + top-down specular sheen
        canvas.drawRoundRect(panel, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(142, 10, 10, 14)
        })
        canvas.drawRoundRect(panel, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                left, top, left, top + panelH,
                Color.argb(54, 255, 255, 255),
                Color.argb(8, 255, 255, 255),
                Shader.TileMode.CLAMP,
            )
        })
        canvas.drawRoundRect(panel, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(1f, unit * 0.14f)
            shader = LinearGradient(
                left, top, left, top + panelH,
                Color.argb(130, 255, 255, 255),
                Color.argb(30, 255, 255, 255),
                Shader.TileMode.CLAMP,
            )
        })

        var y = top + padY
        canvas.drawRoundRect(
            RectF(left + padX, y, left + padX + unit * 3.4f, y + ruleH),
            ruleH,
            ruleH,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(245, 200, 107) },
        )
        y += ruleH + lineGap

        val textX = left + padX
        canvas.drawText(title, textX, y + unit * 2.4f * 0.78f, titlePaint)
        y += unit * 2.4f
        if (exif.isNotEmpty()) {
            y += lineGap
            canvas.drawText(exif, textX, y + unit * 1.65f * 0.78f, exifPaint)
            y += unit * 1.65f
        }
        if (timestamp.isNotEmpty()) {
            y += lineGap * 0.8f
            canvas.drawText(timestamp, textX, y + unit * 1.4f * 0.78f, timePaint)
        }
    }

    /**
     * Minimal 35mm cinema / warm-gold editorial stamp in bottom-right with soft drop shadow.
     */
    private fun drawFilmStamp(
        canvas: Canvas,
        width: Int,
        height: Int,
        title: String,
        exif: String,
        timestamp: String,
    ) {
        val unit = min(width, height) / 100f
        val margin = unit * 3.6f
        val rightX = width - margin
        val shadowColor = Color.argb(165, 0, 0, 0)

        val stampPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(245, 200, 107)
            textSize = unit * 2.2f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
            letterSpacing = 0.14f
            setShadowLayer(unit * 0.45f, 0f, unit * 0.12f, shadowColor)
        }
        val detailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(235, 255, 245, 224)
            textSize = unit * 1.55f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textAlign = Paint.Align.RIGHT
            letterSpacing = 0.08f
            setShadowLayer(unit * 0.4f, 0f, unit * 0.1f, shadowColor)
        }

        var y = height - margin
        if (timestamp.isNotEmpty()) {
            canvas.drawText(timestamp, rightX, y, detailPaint)
            y -= unit * 2.1f
        }
        if (exif.isNotEmpty()) {
            canvas.drawText(exif, rightX, y, detailPaint)
            y -= unit * 2.3f
        }
        canvas.drawText(title, rightX, y, stampPaint)
    }
}
