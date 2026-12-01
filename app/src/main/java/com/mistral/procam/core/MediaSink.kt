package com.mistral.procam.core

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * Publishes captures into the system gallery.
 *
 * Two paths, because the rules genuinely changed at API 29: scoped storage has no file paths at all,
 * while API 24-28 needs a real file on shared storage plus a media scan to become visible. Both end
 * up in `DCIM/ProCam/`.
 */
class MediaSink(private val context: Context) {

    private val resolver: ContentResolver get() = context.contentResolver

    /** Collection + ContentValues for `ImageCapture.OutputFileOptions` on API 29+. */
    fun imageCollection(): Uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI

    fun videoCollection(): Uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI

    fun imageContentValues(displayName: String, mimeType: String = "image/jpeg"): ContentValues =
        ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/$ALBUM")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }

    fun clearPending(uri: Uri) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        runCatching {
            resolver.update(uri, ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }, null, null)
        }
    }

    /**
     * Legacy (API < 29) fallback target. Returns a file inside the shared DCIM album, creating it if
     * needed. The caller is responsible for calling [publishLegacyFile] afterwards.
     */
    fun legacyOutputFile(prefix: String, extension: String): File {
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM),
            ALBUM,
        )
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "$prefix.$extension")
    }

    fun publishLegacyFile(file: File, mimeType: String) {
        MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf(mimeType), null)
    }

    fun timestampedName(prefix: String, extension: String): String {
        val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss_SSS", java.util.Locale.US)
            .format(java.util.Date())
        return "${prefix}_$stamp.$extension"
    }

    /**
     * Timelapse frames go to app-specific external storage rather than DCIM: on API 29+ the public
     * DCIM tree is only writable through MediaStore (one entry per insert), and we need a plain
     * directory to drop hundreds of frames into.
     */
    fun timelapseDir(): File {
        val root = context.getExternalFilesDir("timelapse")
            ?: File(context.filesDir, "timelapse")
        val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US)
            .format(java.util.Date())
        val dir = File(root, "session_$stamp")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    companion object {
        const val ALBUM = "ProCam"
    }
}
