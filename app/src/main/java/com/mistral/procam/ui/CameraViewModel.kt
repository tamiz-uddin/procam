package com.mistral.procam.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.view.Surface
import androidx.camera.core.CameraSelector
import androidx.camera.view.PreviewView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.mistral.procam.camera.BindRequest
import com.mistral.procam.camera.CameraExtension
import com.mistral.procam.camera.CaptureMode
import com.mistral.procam.camera.FlashMode
import com.mistral.procam.camera.GridMode
import com.mistral.procam.camera.ProCamera
import com.mistral.procam.camera.ProSettings
import com.mistral.procam.core.AspectRatio
import com.mistral.procam.core.CameraCapabilities
import com.mistral.procam.core.CameraPrefs
import com.mistral.procam.core.CreativeEffect
import com.mistral.procam.core.DeviceCapabilityProbe
import com.mistral.procam.core.FilmLook
import com.mistral.procam.core.HistogramStats
import com.mistral.procam.core.ImageFinisher
import com.mistral.procam.core.IspProfile
import com.mistral.procam.core.LevelSensor
import com.mistral.procam.core.MediaSink
import com.mistral.procam.core.OpticalLensInfo
import com.mistral.procam.core.PortraitEffect
import com.mistral.procam.core.ShotMetadata
import com.mistral.procam.core.VideoQualityOption
import com.mistral.procam.core.WatermarkStyle
import com.mistral.procam.core.WhiteBalanceMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt

enum class ActiveTray {
    NONE,
    LENS_PICKER,
    PORTRAIT,
    LOOKS_FX,
    PRO_DECK,
    TIMELAPSE_INTERVAL,
    QUICK_SETTINGS,
}

data class CameraUiState(
    val initialising: Boolean = true,
    val mode: CaptureMode = CaptureMode.PHOTO,
    val lensFacing: Int = CameraSelector.LENS_FACING_BACK,
    val frontLensExists: Boolean = true,
    val hasFlashUnit: Boolean = false,
    val flash: FlashMode = FlashMode.OFF,
    val grid: GridMode = GridMode.THIRDS,
    val showLevel: Boolean = true,
    val showHistogram: Boolean = false,
    val proEnabled: Boolean = false,
    val extension: CameraExtension = CameraExtension.NONE,
    val pro: ProSettings = ProSettings(),
    val evIndex: Int = 0,
    val evRange: IntRange = 0..0,
    val zoomRatio: Float = 1f,
    val zoomRange: ClosedFloatingPointRange<Float> = 1f..1f,
    val intrinsicZoom: Float = 1f,
    val recording: Boolean = false,
    val recordingPaused: Boolean = false,
    val recordedMillis: Long = 0L,
    val recordAudio: Boolean = true,
    val videoQuality: VideoQualityOption = VideoQualityOption.FHD,
    val timelapseActive: Boolean = false,
    val timelapseFrames: Int = 0,
    val timelapseIntervalMs: Long = 1_000L,
    val lastMedia: Uri? = null,
    val lastThumbnail: Bitmap? = null,
    val savingCapture: Boolean = false,
    val capabilities: CameraCapabilities? = null,
    val availableExtensions: Set<CameraExtension> = emptySet(),
    val histogramStats: HistogramStats = HistogramStats(),
    val levelRoll: Float = 0f,
    val levelAvailable: Boolean = false,
    val uiRotationDegrees: Float = 0f,
    val aspectRatio: AspectRatio = AspectRatio.RATIO_4_3,
    val filmLook: FilmLook = FilmLook.STANDARD,
    val ispProfile: IspProfile = IspProfile.NATURAL_HDR,
    val creativeEffect: CreativeEffect = CreativeEffect.NONE,
    val portraitFStop: Float = 2.0f,
    val portraitEffect: PortraitEffect = PortraitEffect.NATURAL,
    val focusNormX: Float = 0.5f,
    val focusNormY: Float = 0.46f,
    val opticalLenses: List<OpticalLensInfo> = emptyList(),
    val activeCameraId: String? = null,
    val activePhysicalLensId: String? = null,
    val manualLensLockId: String? = null,
    val isSwitchingOpticalLens: Boolean = false,
    val timerSeconds: Int = 0,
    val countdownRemaining: Int? = null,
    val watermarkStyle: WatermarkStyle = WatermarkStyle.GALLERY_DARK,
    val watermarkCustomTitle: String = "",
    val watermarkShowExif: Boolean = true,
    val watermarkShowTimestamp: Boolean = true,
    val mirrorFrontCamera: Boolean = true,
    val afAeLocked: Boolean = false,
    val activeTray: ActiveTray = ActiveTray.NONE,
    val flipCount: Int = 0,
    val isFlippingLens: Boolean = false,
    val captureFlashTick: Int = 0,
    val message: String? = null,
    val fatal: String? = null,
) {
    val zoomPresets: List<Float>
        get() = DeviceCapabilityProbe.buildZoomPresets(
            minZoom = zoomRange.start,
            intrinsicZoom = intrinsicZoom,
            maxZoom = zoomRange.endInclusive,
            opticalLenses = opticalLenses,
        )

    /** Physical sensors directly bindable for manual lens selection. */
    val manualSelectableLenses: List<OpticalLensInfo>
        get() = opticalLenses.filter { it.isStandaloneBindable && !it.isLogicalMultiCamera }

    val activeOpticalLensLabel: String
        get() {
            val locked = manualLensLockId?.let { id -> opticalLenses.firstOrNull { it.cameraId == id } }
            if (locked != null) {
                val ap = locked.aperture?.let { String.format(Locale.US, " f/%.1f", it) }.orEmpty()
                return "MANUAL · ${locked.focalLength35mm}mm$ap"
            }
            val active = opticalLenses.firstOrNull { it.cameraId == activePhysicalLensId }
                ?: opticalLenses.firstOrNull { !it.isLogicalMultiCamera && kotlin.math.abs(it.opticalZoomRatio - zoomRatio) < 0.25f }
                ?: opticalLenses.firstOrNull { it.cameraId == activeCameraId }
                ?: opticalLenses.firstOrNull()
            if (active != null) {
                val ap = active.aperture?.let { String.format(Locale.US, " f/%.1f", it) }.orEmpty()
                val prefix = if (active.isLogicalMultiCamera) "AUTO" else "AUTO · ${active.roleLabel}"
                return "$prefix · ${active.focalLength35mm}mm$ap"
            }
            val focal = capabilities?.focalLengthsMm?.firstOrNull()?.let { "${it.roundToInt()}mm" }
            return if (focal != null) "AUTO · $focal" else "AUTO · 1×"
        }

    val canRecordVideo: Boolean get() = extension == CameraExtension.NONE
}

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    private val camera = ProCamera(application)
    private val prefs = CameraPrefs(application)

    private val _state = MutableStateFlow(
        CameraUiState(
            grid = prefs.gridMode,
            showLevel = prefs.showLevel,
            showHistogram = prefs.showHistogram,
            aspectRatio = prefs.aspectRatio,
            filmLook = prefs.filmLook,
            ispProfile = prefs.ispProfile,
            creativeEffect = prefs.creativeEffect,
            portraitFStop = prefs.portraitFStop,
            portraitEffect = prefs.portraitEffect,
            timerSeconds = prefs.timerSeconds,
            watermarkStyle = prefs.watermarkStyle,
            watermarkCustomTitle = prefs.watermarkCustomTitle,
            watermarkShowExif = prefs.watermarkShowExif,
            watermarkShowTimestamp = prefs.watermarkShowTimestamp,
            mirrorFrontCamera = prefs.mirrorFrontCamera,
        )
    )
    val state: StateFlow<CameraUiState> = _state.asStateFlow()

    private var currentDeviceCardinal = 0
    private var currentUiCardinal = 0

    private val levelSensor = LevelSensor(application) { roll ->
        val nextDeviceCardinal = LevelSensor.snapCardinalOrientation(roll, currentDeviceCardinal)
        if (nextDeviceCardinal != currentDeviceCardinal) {
            currentDeviceCardinal = nextDeviceCardinal
            val surfaceRot = LevelSensor.surfaceRotationFromRoll(roll, currentDeviceCardinal)
            camera.updateTargetRotation(surfaceRot)
        }

        val displayRot = previewView?.display?.rotation ?: Surface.ROTATION_0
        val nextUiCardinal = LevelSensor.uiCounterRotation(roll, currentUiCardinal, displayRot)
        val nextAnimatedTarget = if (nextUiCardinal != currentUiCardinal) {
            currentUiCardinal = nextUiCardinal
            LevelSensor.shortestAnimatedAngle(_state.value.uiRotationDegrees, nextUiCardinal)
        } else {
            _state.value.uiRotationDegrees
        }

        _state.update {
            it.copy(
                levelRoll = roll,
                uiRotationDegrees = nextAnimatedTarget,
            )
        }
    }

    private var lifecycleOwner: LifecycleOwner? = null
    private var previewView: PreviewView? = null
    private var boundRequest: BindRequest? = null
    private var timelapseJob: Job? = null
    private var zoomJob: Job? = null
    private var timerJob: Job? = null
    private var timelapseDir: java.io.File? = null
    private var initialised = false

    val levelAvailable: Boolean get() = levelSensor.isAvailable

    // ------------------------------------------------------------- lifecycle

    fun attach(owner: LifecycleOwner, view: PreviewView) {
        lifecycleOwner = owner
        previewView = view
        if (!initialised) {
            initialised = true
            viewModelScope.launch {
                runCatching {
                    camera.initialize()
                    probeDevice()
                    rebind(force = true)
                }.onFailure { error ->
                    _state.update {
                        it.copy(
                            initialising = false,
                            fatal = error.message ?: "Could not open the camera",
                        )
                    }
                }
            }
        } else {
            rebind(force = true)
        }
    }

    fun startSensors() {
        levelSensor.start()
        _state.update { it.copy(levelAvailable = levelSensor.isAvailable) }
    }

    fun stopSensors() = levelSensor.stop()

    private fun probeDevice() {
        val manager = getApplication<Application>().packageManager
        val hasFront = manager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_FRONT)
        _state.update { it.copy(frontLensExists = hasFront) }
    }

    private fun probeCapabilities() {
        val info = camera.camera?.cameraInfo ?: return
        val lens = _state.value.lensFacing
        val available = camera.availableExtensions(lens)
        val caps = DeviceCapabilityProbe.probe(getApplication(), info, available.map { it.mode }.toSet())
        val catalog = DeviceCapabilityProbe.probeLensCatalog(
            context = getApplication(),
            availableInfos = camera.availableCameraInfos(),
            lensFacing = lens,
        )

        val exposureState = info.exposureState
        val evRange = if (exposureState.isExposureCompensationSupported) {
            exposureState.exposureCompensationRange.lower..exposureState.exposureCompensationRange.upper
        } else {
            0..0
        }

        _state.update { current ->
            val validQuality = if (caps.supportedVideoQualities.contains(current.videoQuality)) {
                current.videoQuality
            } else {
                caps.supportedVideoQualities.lastOrNull() ?: VideoQualityOption.FHD
            }
            val currentStandalone = catalog.firstOrNull {
                it.isStandaloneBindable && it.cameraId == current.activeCameraId
            }
            val baseRatio = currentStandalone?.opticalZoomRatio ?: 1f
            val rawSensorZoom = camera.zoomState?.zoomRatio ?: caps.intrinsicZoomRatio
            val globalMaxZoom = maxOf(
                caps.maxZoomRatio * baseRatio,
                catalog.maxOfOrNull { it.opticalZoomRatio } ?: 1f,
            )
            val globalMinZoom = minOf(
                caps.minZoomRatio,
                catalog.minOfOrNull { it.opticalZoomRatio } ?: 1f,
            )
            current.copy(
                capabilities = caps,
                opticalLenses = catalog,
                availableExtensions = available,
                hasFlashUnit = caps.hasFlash,
                intrinsicZoom = caps.intrinsicZoomRatio,
                zoomRange = globalMinZoom..max(globalMaxZoom, globalMinZoom),
                zoomRatio = (rawSensorZoom * baseRatio).coerceIn(globalMinZoom, max(globalMaxZoom, globalMinZoom)),
                evRange = evRange,
                evIndex = exposureState.exposureCompensationIndex.coerceIn(evRange),
                videoQuality = validQuality,
                proEnabled = current.proEnabled && caps.supportsProMode,
                pro = if (caps.supportsProMode) current.pro else ProSettings(),
                flash = if (caps.hasFlash) current.flash else FlashMode.OFF,
                extension = current.extension.takeIf { caps.availableExtensions.contains(it.mode) }
                    ?: CameraExtension.NONE,
            )
        }
    }

    // ---------------------------------------------------------------- binding

    private fun currentRequest(): BindRequest {
        val s = _state.value
        val pro = if (s.proEnabled) s.pro else ProSettings()
        val effectiveExtension = when {
            s.mode == CaptureMode.PORTRAIT &&
                s.manualLensLockId == null &&
                s.availableExtensions.contains(CameraExtension.BOKEH) -> CameraExtension.BOKEH
            s.mode == CaptureMode.PHOTO -> s.extension
            else -> CameraExtension.NONE
        }
        return BindRequest(
            mode = s.mode,
            lensFacing = s.lensFacing,
            specificCameraId = s.activeCameraId,
            flashMode = s.flash,
            pro = pro,
            extension = effectiveExtension,
            videoQuality = s.videoQuality,
            targetRotation = LevelSensor.surfaceRotationFromRoll(s.levelRoll, currentDeviceCardinal),
            wantHistogram = s.showHistogram && s.mode != CaptureMode.VIDEO,
        )
    }

    private fun rebind(force: Boolean = false, pendingSensorZoom: Float? = null) {
        val owner = lifecycleOwner ?: return
        val view = previewView ?: return
        if (camera.isRecording || _state.value.timelapseActive) return

        val request = currentRequest()
        if (!force && request == boundRequest) return

        _state.update { it.copy(initialising = true) }
        runCatching {
            camera.bind(
                lifecycleOwner = owner,
                previewView = view,
                request = request,
                onHistogram = { stats ->
                    _state.update { it.copy(histogramStats = stats) }
                },
                onActivePhysicalCameraChanged = { physId ->
                    _state.update { it.copy(activePhysicalLensId = physId) }
                },
            )
        }.onSuccess {
            boundRequest = request
            probeCapabilities()
            camera.applyFlash(request.flashMode)
            camera.setExposureCompensation(_state.value.evIndex)
            if (pendingSensorZoom != null) {
                camera.setZoomRatio(pendingSensorZoom)
            }
            _state.update {
                it.copy(
                    initialising = false,
                    isFlippingLens = false,
                    isSwitchingOpticalLens = false,
                    fatal = null,
                )
            }
        }.onFailure { error ->
            boundRequest = null
            _state.update {
                it.copy(
                    initialising = false,
                    isFlippingLens = false,
                    isSwitchingOpticalLens = false,
                    fatal = "This lens could not be opened: ${error.message}",
                )
            }
        }
    }

    // ----------------------------------------------------------- user actions

    fun setMode(mode: CaptureMode) {
        val s = _state.value
        if (s.mode == mode) return
        if (s.recording || s.timelapseActive) {
            _state.update { it.copy(message = "Stop the current capture first") }
            return
        }
        cancelCountdown()
        _state.update { it.copy(mode = mode, activeTray = ActiveTray.NONE) }
        rebind()
        if (mode == CaptureMode.PORTRAIT &&
            s.lensFacing == CameraSelector.LENS_FACING_BACK &&
            s.manualLensLockId == null &&
            s.zoomRatio < 1.35f &&
            s.zoomRange.endInclusive >= 1.5f
        ) {
            val portraitStop = if (s.zoomRange.endInclusive >= 2.0f) 2.0f else 1.5f
            zoomTo(portraitStop, animate = true)
        }
    }

    fun flipLens() {
        val s = _state.value
        if (s.recording || s.timelapseActive || !s.frontLensExists) return
        cancelCountdown()
        stopTimelapse()
        _state.update {
            it.copy(
                lensFacing = if (it.lensFacing == CameraSelector.LENS_FACING_BACK) {
                    CameraSelector.LENS_FACING_FRONT
                } else {
                    CameraSelector.LENS_FACING_BACK
                },
                activeCameraId = null,
                activePhysicalLensId = null,
                manualLensLockId = null,
                activeTray = ActiveTray.NONE,
                extension = CameraExtension.NONE,
                proEnabled = false,
                pro = ProSettings(),
                afAeLocked = false,
                flipCount = it.flipCount + 1,
                isFlippingLens = true,
            )
        }
        rebind(force = true)
    }

    /**
     * Manually lock to a specific physical rear/front camera ID, or pass null for AUTO multi-lens.
     */
    fun selectManualLens(cameraId: String?) {
        val s = _state.value
        if (s.recording || s.timelapseActive) return
        if (cameraId == null) {
            val logicalId = s.opticalLenses.firstOrNull { it.isLogicalMultiCamera }?.cameraId
            _state.update {
                it.copy(
                    manualLensLockId = null,
                    activeCameraId = logicalId,
                    zoomRatio = 1f,
                    isSwitchingOpticalLens = true,
                    activeTray = ActiveTray.NONE,
                )
            }
            rebind(force = true, pendingSensorZoom = 1f)
            return
        }

        val targetLens = s.opticalLenses.firstOrNull { it.cameraId == cameraId } ?: return
        _state.update {
            it.copy(
                manualLensLockId = cameraId,
                activeCameraId = cameraId,
                zoomRatio = targetLens.opticalZoomRatio,
                isSwitchingOpticalLens = true,
                activeTray = ActiveTray.NONE,
            )
        }
        rebind(force = true, pendingSensorZoom = 1f)
    }

    fun toggleTray(tray: ActiveTray) {
        _state.update {
            it.copy(activeTray = if (it.activeTray == tray) ActiveTray.NONE else tray)
        }
    }

    fun closeDrawers() {
        _state.update { it.copy(activeTray = ActiveTray.NONE) }
    }

    fun cycleFlash() {
        if (!_state.value.hasFlashUnit) {
            _state.update { it.copy(message = "This camera has no flash") }
            return
        }
        val next = when (_state.value.flash) {
            FlashMode.OFF -> FlashMode.AUTO
            FlashMode.AUTO -> FlashMode.ON
            FlashMode.ON -> FlashMode.TORCH
            FlashMode.TORCH -> FlashMode.OFF
        }
        _state.update { it.copy(flash = next) }
        camera.applyFlash(next)
    }

    fun cycleTimer() {
        val next = when (_state.value.timerSeconds) {
            0 -> 3
            3 -> 10
            else -> 0
        }
        prefs.timerSeconds = next
        _state.update { it.copy(timerSeconds = next) }
    }

    fun setAspectRatio(ratio: AspectRatio) {
        prefs.aspectRatio = ratio
        _state.update { it.copy(aspectRatio = ratio) }
    }

    fun cycleAspectRatio() {
        val entries = AspectRatio.entries
        val next = entries[(_state.value.aspectRatio.ordinal + 1) % entries.size]
        setAspectRatio(next)
    }

    fun setFilmLook(look: FilmLook) {
        prefs.filmLook = look
        _state.update { it.copy(filmLook = look) }
    }

    fun cycleIspProfile() {
        val entries = IspProfile.entries
        val next = entries[(_state.value.ispProfile.ordinal + 1) % entries.size]
        setIspProfile(next)
    }

    fun setIspProfile(profile: IspProfile) {
        prefs.ispProfile = profile
        _state.update { it.copy(ispProfile = profile) }
    }

    fun setCreativeEffect(effect: CreativeEffect) {
        prefs.creativeEffect = effect
        _state.update { it.copy(creativeEffect = effect) }
    }

    fun setPortraitFStop(fStop: Float) {
        prefs.portraitFStop = fStop
        _state.update { it.copy(portraitFStop = fStop) }
    }

    fun setPortraitEffect(effect: PortraitEffect) {
        prefs.portraitEffect = effect
        _state.update { it.copy(portraitEffect = effect) }
    }

    fun toggleLookStrip() = toggleTray(ActiveTray.LOOKS_FX)

    fun toggleQuickSettings() = toggleTray(ActiveTray.QUICK_SETTINGS)

    fun cycleVideoQuality() {
        val supported = _state.value.capabilities?.supportedVideoQualities.orEmpty()
        if (supported.size <= 1 || _state.value.recording) return
        val idx = supported.indexOf(_state.value.videoQuality).coerceAtLeast(0)
        setVideoQuality(supported[(idx + 1) % supported.size])
    }

    fun setGrid(grid: GridMode) {
        prefs.gridMode = grid
        _state.update { it.copy(grid = grid) }
    }

    fun toggleLevel() {
        val next = !_state.value.showLevel
        prefs.showLevel = next
        _state.update { it.copy(showLevel = next) }
    }

    fun toggleHistogram() {
        val next = !_state.value.showHistogram
        prefs.showHistogram = next
        _state.update { it.copy(showHistogram = next) }
        rebind()
    }

    fun setWatermarkStyle(style: WatermarkStyle) {
        prefs.watermarkStyle = style
        _state.update { it.copy(watermarkStyle = style) }
    }

    fun setWatermarkCustomTitle(title: String) {
        prefs.watermarkCustomTitle = title
        _state.update { it.copy(watermarkCustomTitle = title) }
    }

    fun toggleWatermarkExif() {
        val next = !_state.value.watermarkShowExif
        prefs.watermarkShowExif = next
        _state.update { it.copy(watermarkShowExif = next) }
    }

    fun toggleWatermarkTimestamp() {
        val next = !_state.value.watermarkShowTimestamp
        prefs.watermarkShowTimestamp = next
        _state.update { it.copy(watermarkShowTimestamp = next) }
    }

    fun toggleMirrorFrontCamera() {
        val next = !_state.value.mirrorFrontCamera
        prefs.mirrorFrontCamera = next
        _state.update { it.copy(mirrorFrontCamera = next) }
    }

    fun setVideoQuality(quality: VideoQualityOption) {
        if (_state.value.videoQuality == quality || _state.value.recording) return
        _state.update { it.copy(videoQuality = quality) }
        if (_state.value.mode == CaptureMode.VIDEO) {
            rebind(force = true)
        }
    }

    fun toggleRecordAudio() {
        if (_state.value.recording) return
        _state.update { it.copy(recordAudio = !it.recordAudio) }
    }

    fun setExtension(extension: CameraExtension) {
        val s = _state.value
        if (extension != CameraExtension.NONE && !s.availableExtensions.contains(extension)) {
            _state.update { it.copy(message = "${extension.label} is not available on this camera") }
            return
        }
        _state.update {
            it.copy(
                extension = extension,
                mode = if (extension != CameraExtension.NONE) CaptureMode.PHOTO else it.mode,
            )
        }
        rebind()
    }

    fun togglePro() {
        val s = _state.value
        if (s.capabilities?.supportsProMode != true) {
            _state.update { it.copy(message = "Pro controls are not supported by this camera") }
            return
        }
        val opening = s.activeTray != ActiveTray.PRO_DECK
        _state.update {
            it.copy(
                proEnabled = if (opening) true else it.proEnabled,
                activeTray = if (opening) ActiveTray.PRO_DECK else ActiveTray.NONE,
            )
        }
        rebind()
    }

    fun onIsoChanged(iso: Int) = _state.update { it.copy(pro = it.pro.copy(iso = iso)) }

    fun onShutterChanged(nanos: Long) = _state.update { it.copy(pro = it.pro.copy(exposureNs = nanos)) }

    fun onFocusChanged(dioptres: Float) =
        _state.update { it.copy(pro = it.pro.copy(focusDioptres = dioptres)) }

    fun setWhiteBalance(wb: WhiteBalanceMode) {
        _state.update { it.copy(pro = it.pro.copy(whiteBalance = wb)) }
        rebind()
    }

    fun commitProChanges() {
        val s = _state.value
        val caps = s.capabilities
        if (s.proEnabled && caps?.supportsProMode == true) {
            val iso = s.pro.iso ?: caps.isoRange?.let { (it.first + it.last) / 2 }
            val shutter = s.pro.exposureNs
                ?: caps.exposureRangeNs?.let { (it.first + it.last) / 2 }
            _state.update { it.copy(pro = it.pro.copy(iso = iso, exposureNs = shutter)) }
        }
        rebind()
    }

    fun resetPro() {
        _state.update { it.copy(pro = ProSettings(), proEnabled = false) }
        rebind()
    }

    fun setExposureCompensation(index: Int) {
        val clamped = index.coerceIn(_state.value.evRange.first, _state.value.evRange.last)
        _state.update { it.copy(evIndex = clamped) }
        camera.setExposureCompensation(clamped)
    }

    private fun resolveBestStandaloneCamera(targetGlobalZoom: Float): OpticalLensInfo? {
        val s = _state.value
        // If user manually locked a lens, or the phone has a fused logical multi-camera, don't override.
        if (s.manualLensLockId != null) return null
        if (s.opticalLenses.any { it.isLogicalMultiCamera }) return null

        val standalone = s.opticalLenses.filter { it.isStandaloneBindable }
        if (standalone.size <= 1) return null
        return if (targetGlobalZoom < 0.92f) {
            standalone.minByOrNull { it.opticalZoomRatio }
        } else {
            standalone.filter { it.opticalZoomRatio <= targetGlobalZoom + 0.06f }
                .maxByOrNull { it.opticalZoomRatio }
                ?: standalone.minByOrNull { kotlin.math.abs(it.opticalZoomRatio - targetGlobalZoom) }
        }
    }

    /**
     * Smooth logarithmic servo zoom when tapping lens presets (0.5× ↔ 1× ↔ 2× ↔ 5×).
     * Automatically switches standalone optical Camera IDs when crossing optical lens thresholds.
     */
    fun zoomTo(ratio: Float, animate: Boolean = true) {
        val s = _state.value
        val range = s.zoomRange
        val target = ratio.coerceIn(range.start, range.endInclusive)
        zoomJob?.cancel()

        val bestStandalone = if (!s.recording && !s.timelapseActive) {
            resolveBestStandaloneCamera(target)
        } else {
            null
        }
        val currentStandaloneId = s.activeCameraId ?: s.opticalLenses
            .firstOrNull { it.isStandaloneBindable && kotlin.math.abs(it.opticalZoomRatio - 1f) < 0.1f }
            ?.cameraId

        if (bestStandalone != null && bestStandalone.cameraId != currentStandaloneId) {
            val sensorZoom = (target / bestStandalone.opticalZoomRatio).coerceAtLeast(1f)
            _state.update {
                it.copy(
                    activeCameraId = bestStandalone.cameraId,
                    zoomRatio = target,
                    isSwitchingOpticalLens = true,
                )
            }
            rebind(force = true, pendingSensorZoom = sensorZoom)
            return
        }

        val activeLensBase = s.opticalLenses
            .firstOrNull { it.isStandaloneBindable && it.cameraId == s.activeCameraId }
            ?.opticalZoomRatio ?: 1f

        if (!animate) {
            camera.setZoomRatio((target / activeLensBase).coerceAtLeast(s.capabilities?.minZoomRatio ?: 1f))
            _state.update { it.copy(zoomRatio = target) }
            return
        }

        val start = s.zoomRatio.coerceIn(range.start, range.endInclusive)
        if (kotlin.math.abs(start - target) < 0.01f) return

        zoomJob = viewModelScope.launch {
            val steps = 15
            val lnStart = ln(start)
            val lnEnd = ln(target)
            for (i in 1..steps) {
                val t = i.toFloat() / steps
                val eased = 1f - (1f - t) * (1f - t) * (1f - t)
                val current = exp(lnStart + (lnEnd - lnStart) * eased)
                camera.setZoomRatio((current / activeLensBase).coerceAtLeast(s.capabilities?.minZoomRatio ?: 1f))
                _state.update { it.copy(zoomRatio = current) }
                if (i < steps) delay(16L)
            }
        }
    }

    fun pinchZoom(factor: Float) {
        val s = _state.value
        val target = (s.zoomRatio * factor).coerceIn(s.zoomRange.start, s.zoomRange.endInclusive)
        zoomTo(target, animate = false)
    }

    fun tapToFocus(x: Float, y: Float, lockAfAe: Boolean = false) {
        val view = previewView ?: return
        val normX = if (view.width > 0) (x / view.width.toFloat()).coerceIn(0.05f, 0.95f) else 0.5f
        val normY = if (view.height > 0) (y / view.height.toFloat()).coerceIn(0.05f, 0.95f) else 0.46f
        _state.update { it.copy(afAeLocked = lockAfAe, focusNormX = normX, focusNormY = normY) }
        camera.tapToFocus(view, x, y, lockAfAe = lockAfAe)
    }

    fun unlockAfAe() {
        _state.update { it.copy(afAeLocked = false) }
        camera.unlockFocusAndMetering()
    }

    // -------------------------------------------------------------- capturing

    fun shutter() {
        val s = _state.value
        when (s.mode) {
            CaptureMode.PHOTO, CaptureMode.PORTRAIT -> {
                if (s.countdownRemaining != null) {
                    cancelCountdown()
                } else if (s.timerSeconds > 0) {
                    startCountdown(s.timerSeconds)
                } else {
                    captureStill()
                }
            }
            CaptureMode.VIDEO -> if (s.recording) stopVideo() else startVideo()
            CaptureMode.TIMELAPSE -> if (s.timelapseActive) stopTimelapse() else startTimelapse()
        }
    }

    private fun startCountdown(seconds: Int) {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            for (sec in seconds downTo 1) {
                _state.update { it.copy(countdownRemaining = sec) }
                delay(1_000L)
            }
            _state.update { it.copy(countdownRemaining = null) }
            captureStill()
        }
    }

    private fun cancelCountdown() {
        timerJob?.cancel()
        timerJob = null
        _state.update { it.copy(countdownRemaining = null) }
    }

    private fun captureStill() {
        val s = _state.value
        _state.update { it.copy(captureFlashTick = it.captureFlashTick + 1, savingCapture = true) }

        val caps = s.capabilities
        val focalStr = caps?.focalLengthsMm?.firstOrNull()?.let { "${it.roundToInt()}mm" }
        val apertureStr = caps?.apertures?.firstOrNull()?.let {
            String.format(Locale.US, "f/%.1f", it)
        }
        val shutterStr = s.pro.exposureNs?.let { ns ->
            if (ns >= 1_000_000_000L) String.format(Locale.US, "%.1fs", ns / 1_000_000_000.0)
            else "1/${(1_000_000_000.0 / ns).roundToInt()}s"
        }
        val isoStr = s.pro.iso?.let { "ISO $it" }
        val timestamp = SimpleDateFormat("yyyy.MM.dd  HH:mm", Locale.US).format(Date())

        val oemBokehActive = camera.extensionInUse == CameraExtension.BOKEH
        val needSoftwarePortrait = s.mode == CaptureMode.PORTRAIT &&
            (!oemBokehActive || s.portraitEffect != PortraitEffect.NATURAL)

        val request = ImageFinisher.Request(
            mirrorHorizontally = s.lensFacing == CameraSelector.LENS_FACING_FRONT && s.mirrorFrontCamera,
            aspectRatio = s.aspectRatio,
            filmLook = s.filmLook,
            ispProfile = s.ispProfile,
            creativeEffect = s.creativeEffect,
            portraitMode = needSoftwarePortrait,
            portraitFStop = s.portraitFStop,
            portraitEffect = s.portraitEffect,
            focusNormX = s.focusNormX,
            focusNormY = s.focusNormY,
            isoValue = s.pro.iso,
            watermarkStyle = s.watermarkStyle,
            watermarkTitle = s.watermarkCustomTitle,
            showExif = s.watermarkShowExif,
            showTimestamp = s.watermarkShowTimestamp,
            fallbackMetadata = ShotMetadata(
                modelTitle = (Build.MODEL ?: "PROCAM").uppercase(),
                focalMm = focalStr,
                aperture = apertureStr,
                shutter = shutterStr,
                iso = isoStr,
                timestamp = timestamp,
            ),
        )

        camera.takePhoto(
            finisherRequest = request,
            onSaved = { uri, thumb ->
                _state.update {
                    it.copy(
                        savingCapture = false,
                        lastMedia = uri ?: it.lastMedia,
                        lastThumbnail = thumb ?: it.lastThumbnail,
                    )
                }
            },
            onError = { error ->
                _state.update { it.copy(savingCapture = false, message = error) }
            },
        )
    }

    private fun startVideo() {
        if (!_state.value.canRecordVideo) {
            _state.update {
                it.copy(message = "Video is unavailable while an extension is active")
            }
            return
        }
        val s = _state.value
        val started = camera.startRecording(
            withAudio = s.recordAudio && hasMicrophone() && hasAudioPermission(),
            onStarted = {
                _state.update {
                    it.copy(recording = true, recordingPaused = false, recordedMillis = 0L)
                }
            },
            onPausedChanged = { paused ->
                _state.update { it.copy(recordingPaused = paused) }
            },
            onFinalised = { uri, error ->
                _state.update {
                    it.copy(
                        recording = false,
                        recordingPaused = false,
                        lastMedia = uri ?: it.lastMedia,
                        message = error,
                    )
                }
            },
            onDuration = { millis -> _state.update { it.copy(recordedMillis = millis) } },
        )
        if (!started) _state.update { it.copy(message = "Recording could not start") }
    }

    fun togglePauseRecording() {
        if (!_state.value.recording) return
        if (_state.value.recordingPaused) {
            camera.resumeRecording()
        } else {
            camera.pauseRecording()
        }
    }

    private fun hasMicrophone(): Boolean =
        getApplication<Application>().packageManager
            .hasSystemFeature(android.content.pm.PackageManager.FEATURE_MICROPHONE)

    private fun hasAudioPermission(): Boolean =
        androidx.core.content.ContextCompat.checkSelfPermission(
            getApplication(),
            android.Manifest.permission.RECORD_AUDIO,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun stopVideo() = camera.stopRecording()

    private fun startTimelapse() {
        val s = _state.value
        if (s.timelapseActive) return
        val sink = MediaSink(getApplication())
        val dir = sink.timelapseDir()
        timelapseDir = dir
        _state.update { it.copy(timelapseActive = true, timelapseFrames = 0) }

        timelapseJob = viewModelScope.launch {
            while (true) {
                camera.captureTimelapseFrame(
                    target = java.io.File(dir, "frame_%05d.jpg".format(_state.value.timelapseFrames)),
                    onSaved = {
                        _state.update { it.copy(timelapseFrames = it.timelapseFrames + 1) }
                    },
                    onError = { error -> _state.update { it.copy(message = error) } },
                )
                delay(_state.value.timelapseIntervalMs)
            }
        }
    }

    fun stopTimelapse() {
        timelapseJob?.cancel()
        timelapseJob = null
        val frames = _state.value.timelapseFrames
        val dir = timelapseDir
        _state.update {
            it.copy(
                timelapseActive = false,
                message = if (frames > 0 && dir != null) {
                    "$frames frames saved to ${dir.absolutePath}"
                } else {
                    null
                },
            )
        }
        timelapseDir = null
    }

    fun setTimelapseInterval(millis: Long) =
        _state.update { it.copy(timelapseIntervalMs = millis.coerceIn(250L, 60_000L)) }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    override fun onCleared() {
        timelapseJob?.cancel()
        zoomJob?.cancel()
        timerJob?.cancel()
        levelSensor.stop()
        camera.release()
        super.onCleared()
    }
}
