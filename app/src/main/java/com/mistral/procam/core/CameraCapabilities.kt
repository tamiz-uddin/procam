package com.mistral.procam.core

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.os.Build
import android.util.Range
import android.util.Size
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Tier reported by the camera HAL. This is the single most useful predictor of what a device can
 * actually do: `LEGACY` devices emulate a modern pipeline over an old one and silently ignore most
 * capture requests, while `FULL` and `LEVEL_3` guarantee per-frame control.
 */
enum class HardwareTier {
    LEGACY,
    LIMITED,
    FULL,
    LEVEL_3,
    EXTERNAL,
    UNKNOWN;

    val supportsPerFrameControl: Boolean
        get() = this == FULL || this == LEVEL_3

    val label: String
        get() = when (this) {
            LEGACY -> "Legacy"
            LIMITED -> "Limited"
            FULL -> "Full"
            LEVEL_3 -> "Level 3"
            EXTERNAL -> "External"
            UNKNOWN -> "Unknown"
        }

    companion object {
        fun from(raw: Int?): HardwareTier = when (raw) {
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> LEGACY
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> LIMITED
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> FULL
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> LEVEL_3
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> EXTERNAL
            else -> UNKNOWN
        }
    }
}

enum class VideoQualityOption(val label: String, val badge: String) {
    SD("480p SD", "SD"),
    HD("720p HD", "HD"),
    FHD("1080p FHD", "FHD"),
    UHD("4K UHD", "4K"),
    ;

    fun toCameraXQuality(): Quality = when (this) {
        SD -> Quality.SD
        HD -> Quality.HD
        FHD -> Quality.FHD
        UHD -> Quality.UHD
    }
}

enum class WhiteBalanceMode(val label: String, val awbMode: Int) {
    AUTO("Auto", CameraMetadata.CONTROL_AWB_MODE_AUTO),
    DAYLIGHT("Day", CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT),
    CLOUDY("Cloudy", CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT),
    INCANDESCENT("Tungsten", CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT),
    FLUORESCENT("Fluor", CameraMetadata.CONTROL_AWB_MODE_FLUORESCENT),
    SHADE("Shade", CameraMetadata.CONTROL_AWB_MODE_SHADE),
}

data class OpticalLensInfo(
    val cameraId: String,
    val isStandaloneBindable: Boolean,
    val isLogicalMultiCamera: Boolean = false,
    val parentLogicalId: String? = null,
    val focalLengthMm: Float,
    val focalLength35mm: Int,
    val aperture: Float?,
    val opticalZoomRatio: Float,
    val roleLabel: String,
)

/**
 * Everything the UI is allowed to know about one lens. Every field is discovered at runtime; there
 * is no hardcoded device list, so a phone that is not on any compatibility table still gets the
 * subset of controls it can genuinely honour.
 */
data class CameraCapabilities(
    val hardwareTier: HardwareTier = HardwareTier.UNKNOWN,
    val supportsRaw: Boolean = false,
    val supportsManualSensor: Boolean = false,
    val isLogicalMultiCamera: Boolean = false,
    val hasFlash: Boolean = false,
    val hasAutofocus: Boolean = false,
    val isoRange: IntRange? = null,
    val exposureRangeNs: LongRange? = null,
    /** Focus distances in dioptres, 0.0 being infinity. */
    val focusRangeDioptres: ClosedFloatingPointRange<Float>? = null,
    val focalLengthsMm: List<Float> = emptyList(),
    val apertures: List<Float> = emptyList(),
    val minZoomRatio: Float = 1f,
    val maxZoomRatio: Float = 1f,
    val intrinsicZoomRatio: Float = 1f,
    val maxJpegSize: Size? = null,
    val fpsRanges: List<Range<Int>> = emptyList(),
    val supportedVideoQualities: List<VideoQualityOption> = listOf(VideoQualityOption.FHD),
    val supportedWhiteBalances: List<WhiteBalanceMode> = listOf(WhiteBalanceMode.AUTO),
    val availableExtensions: Set<Int> = emptySet(),
    val hasRotationVector: Boolean = false,
    val hasAccelerometer: Boolean = false,
) {
    /** Pro mode needs both a manual-capable sensor and an advertised ISO/exposure range. */
    val supportsProMode: Boolean
        get() = supportsManualSensor && isoRange != null && exposureRangeNs != null

    val supportsManualFocus: Boolean
        get() = hasAutofocus && focusRangeDioptres != null && supportsManualSensor

    val supportsOpticalZoomSwitch: Boolean
        get() = isLogicalMultiCamera || maxZoomRatio > 2.5f

    val sensorMegapixels: String?
        get() = maxJpegSize?.let {
            val mp = (it.width.toLong() * it.height) / 1_000_000.0
            String.format(java.util.Locale.US, "%.1f MP", mp)
        }
}

object DeviceCapabilityProbe {

    /**
     * Reads [CameraCharacteristics] through CameraX's Camera2 interop.
     *
     * MUST be called for the lens that is currently bound: the characteristic map is per camera id,
     * and front/rear sensors on the same phone routinely land in different hardware tiers.
     */
    fun probe(context: Context, cameraInfo: CameraInfo, availableExtensions: Set<Int>): CameraCapabilities {
        val interop = Camera2CameraInfo.from(cameraInfo)

        val tier = HardwareTier.from(
            interop.getCameraCharacteristic(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)
        )

        val requestCapabilities =
            interop.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                ?: IntArray(0)

        val supportsManualSensor =
            requestCapabilities.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)
        val supportsRaw =
            requestCapabilities.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW)
        val isLogical =
            requestCapabilities.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA)

        val isoRange = interop
            .getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
            ?.let { Range(it.lower, it.upper) }
            ?.takeIf { it.upper > it.lower }
            ?.let { it.lower..it.upper }

        val exposureRange = interop
            .getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
            ?.takeIf { it.upper > it.lower }
            ?.let { it.lower..it.upper }

        val minFocusDistance =
            interop.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE)

        val focusRange = if (minFocusDistance != null && minFocusDistance > 0f) {
            0f..minFocusDistance
        } else {
            null
        }

        val afModes = interop.getCameraCharacteristic(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)
            ?: IntArray(0)
        val hasAutofocus = afModes.contains(CameraMetadata.CONTROL_AF_MODE_AUTO) ||
            afModes.contains(CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE)

        val maxDigitalZoom =
            interop.getCameraCharacteristic(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1f

        val zoomRangeApi30 = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            interop.getCameraCharacteristic(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
        } else {
            null
        }
        val liveZoom = cameraInfo.zoomState.value
        val minZoomRatio = minOf(
            liveZoom?.minZoomRatio ?: 1f,
            zoomRangeApi30?.lower ?: 1f,
        ).coerceIn(0.2f, 1f)
        val maxZoomRatio = maxOf(
            maxDigitalZoom,
            liveZoom?.maxZoomRatio ?: 1f,
            zoomRangeApi30?.upper ?: 1f,
        )

        val streamMap =
            interop.getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val maxJpegSize = streamMap?.getOutputSizes(ImageFormat.JPEG)
            ?.maxByOrNull { it.width.toLong() * it.height }
            ?: streamMap?.getOutputSizes(ImageFormat.PRIVATE)?.maxByOrNull { it.width.toLong() * it.height }

        val supportedQualities = runCatching {
            val raw = QualitySelector.getSupportedQualities(cameraInfo)
            VideoQualityOption.entries.filter { raw.contains(it.toCameraXQuality()) }
        }.getOrDefault(emptyList()).ifEmpty { listOf(VideoQualityOption.FHD) }

        val awbModes = interop.getCameraCharacteristic(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES)
            ?: intArrayOf(CameraMetadata.CONTROL_AWB_MODE_AUTO)
        val supportedWb = WhiteBalanceMode.entries.filter { awbModes.contains(it.awbMode) }
            .ifEmpty { listOf(WhiteBalanceMode.AUTO) }

        val sensor = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

        return CameraCapabilities(
            hardwareTier = tier,
            supportsRaw = supportsRaw,
            supportsManualSensor = supportsManualSensor || tier.supportsPerFrameControl,
            isLogicalMultiCamera = isLogical,
            hasFlash = interop.getCameraCharacteristic(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true,
            hasAutofocus = hasAutofocus,
            isoRange = isoRange,
            exposureRangeNs = exposureRange,
            focusRangeDioptres = focusRange,
            focalLengthsMm = interop
                .getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                ?.toList() ?: emptyList(),
            apertures = interop
                .getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)
                ?.toList() ?: emptyList(),
            minZoomRatio = minZoomRatio,
            maxZoomRatio = maxZoomRatio,
            intrinsicZoomRatio = cameraInfo.intrinsicZoomRatio.coerceAtLeast(minZoomRatio),
            maxJpegSize = maxJpegSize,
            fpsRanges = interop
                .getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                ?.map { Range(it.lower, it.upper) } ?: emptyList(),
            supportedVideoQualities = supportedQualities,
            supportedWhiteBalances = supportedWb,
            availableExtensions = availableExtensions,
            hasRotationVector = sensor?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null,
            hasAccelerometer = sensor?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null,
        )
    }

    /** Log-spaced ISO stops inside the advertised range, so sliders land on recognisable values. */
    fun isoTiers(range: IntRange): List<Int> {
        val standard = listOf(
            25, 50, 64, 80, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000,
            1250, 1600, 2000, 2500, 3200, 4000, 5000, 6400, 8000, 10000, 12800, 25600,
        )
        val inRange = standard.filter { it in range }
        return inRange.ifEmpty { listOf(range.first, range.last) }
    }

    /** Shutter speeds from 1/8000 s up to the longest exposure the sensor advertises. */
    fun shutterSteps(range: LongRange): List<Long> {
        val denominators = listOf(8000, 6400, 5000, 4000, 3200, 2500, 2000, 1600, 1250, 1000,
            800, 640, 500, 400, 320, 250, 200, 160, 125, 100, 80, 60, 50, 40, 30, 25, 20, 15, 13,
            10, 8, 6, 5, 4, 3, 2)
        val steps = denominators
            .map { 1_000_000_000L / it }
            .filter { it in range }
            .toMutableList()
        // Multi-second exposures (star trails) only exist on LEVEL_3 hardware.
        if (range.last >= 2_000_000_000L) steps.add(range.last)
        return steps.distinct().sorted()
    }

    /**
     * Builds logical zoom presets including Ultrawide (<1×) when advertised by the HAL or
     * discovered optical lenses, Wide (1×), and Telephoto/Digital stops inside [minZoom]..[maxZoom].
     */
    fun buildZoomPresets(
        minZoom: Float,
        intrinsicZoom: Float,
        maxZoom: Float,
        opticalLenses: List<OpticalLensInfo> = emptyList(),
    ): List<Float> {
        val base = intrinsicZoom.coerceAtLeast(minZoom).coerceAtLeast(0.1f)
        val stops = mutableListOf<Float>()
        if (minZoom < base * 0.92f) {
            stops.add(minZoom)
        }
        stops.add(base)

        opticalLenses.forEach { lens ->
            val r = lens.opticalZoomRatio
            if (stops.none { abs(it - r) < 0.12f }) {
                stops.add(r)
            }
        }

        val effectiveMax = max(
            maxZoom,
            opticalLenses.maxOfOrNull { it.opticalZoomRatio } ?: 1f,
        )
        listOf(2f, 3f, 5f, 10f).forEach { factor ->
            if (factor == 3f && effectiveMax >= base * 4.9f) return@forEach
            val candidate = base * factor
            if (candidate <= effectiveMax + 0.02f && stops.none { abs(it - candidate) < 0.18f }) {
                stops.add(candidate)
            }
        }
        return stops.distinct().sorted()
    }

    /**
     * Computes 35mm full-frame equivalent focal length from physical focal length & sensor size
     * using the 43.266mm full-frame 35mm diagonal.
     */
    fun compute35mmEquivalent(
        focalMm: Float,
        sensorWidthMm: Float?,
        sensorHeightMm: Float?,
    ): Int {
        if (focalMm <= 0f) return 24
        if (sensorWidthMm != null && sensorHeightMm != null &&
            sensorWidthMm > 0.5f && sensorHeightMm > 0.5f
        ) {
            val diag = hypot(sensorWidthMm.toDouble(), sensorHeightMm.toDouble()).toFloat()
            if (diag > 0.5f) {
                return ((focalMm / diag) * 43.266f).roundToInt().coerceIn(10, 400)
            }
        }
        return 24
    }

    /**
     * Discovers all rear/front optical sensors — both physical sub-cameras inside a fused
     * LOGICAL_MULTI_CAMERA and separate standalone camera IDs exposed by the OEM HAL.
     */
    fun probeLensCatalog(
        context: Context,
        availableInfos: List<CameraInfo>,
        lensFacing: Int,
    ): List<OpticalLensInfo> {
        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return emptyList()
        val expectedFacing = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }

        data class RawLens(
            val cameraId: String,
            val isStandalone: Boolean,
            val isLogical: Boolean,
            val parentLogicalId: String?,
            val focalMm: Float,
            val focal35: Int,
            val aperture: Float?,
        )

        val bindableIds = availableInfos.mapNotNull {
            runCatching { Camera2CameraInfo.from(it).cameraId }.getOrNull()
        }.toSet()

        val allCandidateIds = linkedSetOf<String>().apply {
            addAll(bindableIds)
            runCatching { addAll(cameraManager.cameraIdList.toList()) }
        }

        val rawMap = linkedMapOf<String, RawLens>()

        allCandidateIds.forEach { camId ->
            runCatching {
                val chars = cameraManager.getCameraCharacteristics(camId)
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                if (facing != expectedFacing) return@runCatching

                val focal = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                    ?.firstOrNull() ?: 4.5f
                val physSize = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                val aperture = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)
                    ?.firstOrNull()
                val focal35 = compute35mmEquivalent(focal, physSize?.width, physSize?.height)

                val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
                val isLogical = caps.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA)
                val isBindable = camId in bindableIds

                rawMap[camId] = RawLens(
                    cameraId = camId,
                    isStandalone = isBindable,
                    isLogical = isLogical,
                    parentLogicalId = null,
                    focalMm = focal,
                    focal35 = focal35,
                    aperture = aperture,
                )

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && isLogical) {
                    val physIds = chars.physicalCameraIds
                    if (physIds.size >= 2) {
                        physIds.forEach { physId ->
                            runCatching {
                                if (!rawMap.containsKey(physId)) {
                                    val pChars = cameraManager.getCameraCharacteristics(physId)
                                    val pFocal = pChars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                                        ?.firstOrNull() ?: focal
                                    val pSize = pChars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                                    val pAp = pChars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)
                                        ?.firstOrNull() ?: aperture
                                    val pFocal35 = compute35mmEquivalent(pFocal, pSize?.width, pSize?.height)
                                    rawMap[physId] = RawLens(
                                        cameraId = physId,
                                        isStandalone = physId in bindableIds,
                                        isLogical = false,
                                        parentLogicalId = camId,
                                        focalMm = pFocal,
                                        focal35 = pFocal35,
                                        aperture = pAp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        val rawList = rawMap.values.toList()
        if (rawList.isEmpty()) return emptyList()

        // Primary wide lens: closest to 24mm
        val wideRef = rawList.minByOrNull { abs(it.focal35 - 24) } ?: rawList.first()
        val wideFocal = wideRef.focal35.coerceAtLeast(12)

        return rawList
            .map { raw ->
                val rawRatio = raw.focal35.toFloat() / wideFocal.toFloat()
                val snappedRatio = when {
                    rawRatio in 0.90f..1.10f -> 1.0f
                    rawRatio in 1.85f..2.18f -> 2.0f
                    rawRatio in 2.80f..3.20f -> 3.0f
                    rawRatio in 4.75f..5.25f -> 5.0f
                    else -> (rawRatio * 10f).roundToInt() / 10f
                }.coerceAtLeast(0.4f)

                val role = when {
                    raw.isLogical -> "AUTO MULTI"
                    snappedRatio < 0.9f -> "ULTRAWIDE"
                    snappedRatio <= 1.1f -> "WIDE"
                    snappedRatio <= 2.2f -> "OPTICAL 2×"
                    else -> "TELEPHOTO ${snappedRatio.roundToInt()}×"
                }
                OpticalLensInfo(
                    cameraId = raw.cameraId,
                    isStandaloneBindable = raw.isStandalone,
                    isLogicalMultiCamera = raw.isLogical,
                    parentLogicalId = raw.parentLogicalId,
                    focalLengthMm = raw.focalMm,
                    focalLength35mm = raw.focal35,
                    aperture = raw.aperture,
                    opticalZoomRatio = snappedRatio,
                    roleLabel = role,
                )
            }
            .sortedWith(
                compareByDescending<OpticalLensInfo> { it.isLogicalMultiCamera }
                    .thenBy { it.opticalZoomRatio }
                    .thenBy { it.cameraId }
            )
    }
}
