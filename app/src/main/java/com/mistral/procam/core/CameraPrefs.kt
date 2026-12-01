package com.mistral.procam.core

import android.content.Context
import android.content.SharedPreferences
import com.mistral.procam.camera.GridMode

/**
 * Lightweight SharedPreferences persistence for photographer preferences.
 */
class CameraPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("procam_prefs", Context.MODE_PRIVATE)

    var watermarkStyle: WatermarkStyle
        get() = runCatching {
            WatermarkStyle.valueOf(
                prefs.getString(KEY_WATERMARK_STYLE, WatermarkStyle.GALLERY_DARK.name)
                    ?: WatermarkStyle.GALLERY_DARK.name
            )
        }.getOrDefault(WatermarkStyle.GALLERY_DARK)
        set(value) = prefs.edit().putString(KEY_WATERMARK_STYLE, value.name).apply()

    var watermarkCustomTitle: String
        get() = prefs.getString(KEY_WATERMARK_TITLE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_WATERMARK_TITLE, value).apply()

    var watermarkShowExif: Boolean
        get() = prefs.getBoolean(KEY_WATERMARK_EXIF, true)
        set(value) = prefs.edit().putBoolean(KEY_WATERMARK_EXIF, value).apply()

    var watermarkShowTimestamp: Boolean
        get() = prefs.getBoolean(KEY_WATERMARK_TIME, true)
        set(value) = prefs.edit().putBoolean(KEY_WATERMARK_TIME, value).apply()

    var mirrorFrontCamera: Boolean
        get() = prefs.getBoolean(KEY_MIRROR_FRONT, true)
        set(value) = prefs.edit().putBoolean(KEY_MIRROR_FRONT, value).apply()

    var gridMode: GridMode
        get() = runCatching {
            GridMode.valueOf(
                prefs.getString(KEY_GRID_MODE, GridMode.THIRDS.name) ?: GridMode.THIRDS.name
            )
        }.getOrDefault(GridMode.THIRDS)
        set(value) = prefs.edit().putString(KEY_GRID_MODE, value.name).apply()

    var showLevel: Boolean
        get() = prefs.getBoolean(KEY_SHOW_LEVEL, true)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_LEVEL, value).apply()

    var showHistogram: Boolean
        get() = prefs.getBoolean(KEY_SHOW_HISTOGRAM, false)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_HISTOGRAM, value).apply()

    var aspectRatio: AspectRatio
        get() = runCatching {
            AspectRatio.valueOf(
                prefs.getString(KEY_ASPECT_RATIO, AspectRatio.RATIO_4_3.name)
                    ?: AspectRatio.RATIO_4_3.name
            )
        }.getOrDefault(AspectRatio.RATIO_4_3)
        set(value) = prefs.edit().putString(KEY_ASPECT_RATIO, value.name).apply()

    var filmLook: FilmLook
        get() = runCatching {
            FilmLook.valueOf(
                prefs.getString(KEY_FILM_LOOK, FilmLook.STANDARD.name)
                    ?: FilmLook.STANDARD.name
            )
        }.getOrDefault(FilmLook.STANDARD)
        set(value) = prefs.edit().putString(KEY_FILM_LOOK, value.name).apply()

    var timerSeconds: Int
        get() = prefs.getInt(KEY_TIMER_SECONDS, 0)
        set(value) = prefs.edit().putInt(KEY_TIMER_SECONDS, value).apply()

    var ispProfile: IspProfile
        get() = runCatching {
            IspProfile.valueOf(
                prefs.getString(KEY_ISP_PROFILE, IspProfile.NATURAL_HDR.name)
                    ?: IspProfile.NATURAL_HDR.name
            )
        }.getOrDefault(IspProfile.NATURAL_HDR)
        set(value) = prefs.edit().putString(KEY_ISP_PROFILE, value.name).apply()

    var creativeEffect: CreativeEffect
        get() = runCatching {
            CreativeEffect.valueOf(
                prefs.getString(KEY_CREATIVE_EFFECT, CreativeEffect.NONE.name)
                    ?: CreativeEffect.NONE.name
            )
        }.getOrDefault(CreativeEffect.NONE)
        set(value) = prefs.edit().putString(KEY_CREATIVE_EFFECT, value.name).apply()

    var portraitFStop: Float
        get() = prefs.getFloat(KEY_PORTRAIT_FSTOP, 2.0f)
        set(value) = prefs.edit().putFloat(KEY_PORTRAIT_FSTOP, value).apply()

    var portraitEffect: PortraitEffect
        get() = runCatching {
            PortraitEffect.valueOf(
                prefs.getString(KEY_PORTRAIT_EFFECT, PortraitEffect.NATURAL.name)
                    ?: PortraitEffect.NATURAL.name
            )
        }.getOrDefault(PortraitEffect.NATURAL)
        set(value) = prefs.edit().putString(KEY_PORTRAIT_EFFECT, value.name).apply()

    private companion object {
        const val KEY_WATERMARK_STYLE = "watermark_style"
        const val KEY_WATERMARK_TITLE = "watermark_title"
        const val KEY_WATERMARK_EXIF = "watermark_exif"
        const val KEY_WATERMARK_TIME = "watermark_time"
        const val KEY_MIRROR_FRONT = "mirror_front"
        const val KEY_GRID_MODE = "grid_mode"
        const val KEY_SHOW_LEVEL = "show_level"
        const val KEY_SHOW_HISTOGRAM = "show_histogram"
        const val KEY_ASPECT_RATIO = "aspect_ratio"
        const val KEY_FILM_LOOK = "film_look"
        const val KEY_TIMER_SECONDS = "timer_seconds"
        const val KEY_ISP_PROFILE = "isp_profile"
        const val KEY_CREATIVE_EFFECT = "creative_effect"
        const val KEY_PORTRAIT_FSTOP = "portrait_fstop"
        const val KEY_PORTRAIT_EFFECT = "portrait_effect"
    }
}
