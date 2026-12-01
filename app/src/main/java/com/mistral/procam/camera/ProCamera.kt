package com.mistral.procam.camera

import android.content.Context
import android.graphics.Bitmap
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.net.Uri
import android.os.Build
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.ZoomState
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.concurrent.futures.await
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.mistral.procam.core.HistogramStats
import com.mistral.procam.core.ImageFinisher
import com.mistral.procam.core.LumaAnalyzer
import com.mistral.procam.core.MediaSink
import com.mistral.procam.core.VideoQualityOption
import com.mistral.procam.core.WhiteBalanceMode
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

enum class CaptureMode { PHOTO, PORTRAIT, VIDEO, TIMELAPSE }

enum class FlashMode { OFF, AUTO, ON, TORCH }

enum class GridMode(val label: String) {
    OFF("Off"),
    THIRDS("3×3"),
    GOLDEN("Golden"),
    SQUARE("Square"),
    CROSSHAIR("Crosshair"),
}

/**
 * CameraX extensions the OEM may or may not implement. `mode` values are CameraX [ExtensionMode]
 * constants, kept here so the UI never imports CameraX directly.
 */
enum class CameraExtension(val mode: Int, val label: String) {
    NONE(ExtensionMode.NONE, "Standard"),
    AUTO(ExtensionMode.AUTO, "Auto"),
    HDR(ExtensionMode.HDR, "HDR"),
    NIGHT(ExtensionMode.NIGHT, "Night"),
    BOKEH(ExtensionMode.BOKEH, "Portrait"),
    ;

    companion object {
        fun fromMode(mode: Int): CameraExtension? = entries.firstOrNull { it.mode == mode && it != NONE }
    }
}

data class ProSettings(
    val iso: Int? = null,
    val exposureNs: Long? = null,
    val focusDioptres: Float? = null,
    val whiteBalance: WhiteBalanceMode = WhiteBalanceMode.AUTO,
) {
    /** Manual exposure needs both halves; a lone ISO would leave the shutter to AE and over/under-expose. */
    val isManualExposure: Boolean get() = iso != null && exposureNs != null
}

data class BindRequest(
    val mode: CaptureMode,
    val lensFacing: Int,
    val specificCameraId: String? = null,
    val flashMode: FlashMode,
    val pro: ProSettings,
    val extension: CameraExtension,
    val videoQuality: VideoQualityOption,
    val targetRotation: Int,
    val wantHistogram: Boolean,
)

/**
 * Thin, opinionated wrapper over CameraX.
 *
 * The guiding rule: every capture setting is applied through a use case that is rebuilt from
 * [BindRequest]. CameraX bakes Camera2 interop options into the use case builder, so changing manual
 * ISO/shutter/focus means rebinding — the UI is responsible for only firing that on slider release.
 */
class ProCamera(private val context: Context) {

    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val ioExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val sink = MediaSink(context)

    private var provider: ProcessCameraProvider? = null
    private var extensions: ExtensionsManager? = null

    private var preview: Preview? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var imageAnalysis: ImageAnalysis? = null
    private var recorder: Recorder? = null

    private var activeRecording: Recording? = null
    private var boundRequest: BindRequest? = null

    var camera: Camera? = null
        private set

    /** Lens facing actually bound after the extension selector was applied, if any. */
    var extensionInUse: CameraExtension = CameraExtension.NONE
        private set

    val zoomState: ZoomState? get() = camera?.cameraInfo?.zoomState?.value

    suspend fun initialize() {
        val cameraProvider = ProcessCameraProvider.getInstance(context).await()
        provider = cameraProvider
        // Extensions availability is queried per selector, but the manager itself is process-wide.
        extensions = runCatching {
            ExtensionsManager.getInstanceAsync(context, cameraProvider).await()
        }.getOrNull()
    }

    /**
     * Extensions are OEM-provided. Absence is the normal case on budget hardware, not an error:
     * an empty set simply hides the extension chips in the UI.
     */
    fun availableCameraInfos(): List<CameraInfo> = provider?.availableCameraInfos.orEmpty()

    private fun baseSelector(lensFacing: Int, specificCameraId: String? = null): CameraSelector {
        val builder = CameraSelector.Builder().requireLensFacing(lensFacing)
        if (specificCameraId != null) {
            builder.addCameraFilter { infos ->
                infos.filter { Camera2CameraInfo.from(it).cameraId == specificCameraId }
                    .ifEmpty { infos }
            }
        }
        return builder.build()
    }

    fun availableExtensions(lensFacing: Int): Set<CameraExtension> {
        val manager = extensions ?: return emptySet()
        val selector = baseSelector(lensFacing)
        return CameraExtension.entries
            .filter { it != CameraExtension.NONE }
            .filter { extension ->
                runCatching { manager.isExtensionAvailable(selector, extension.mode) }.getOrDefault(false)
            }
            .toSet()
    }

    fun selectorFor(request: BindRequest): CameraSelector {
        val base = baseSelector(request.lensFacing, request.specificCameraId)
        val manager = extensions ?: return base
        if (request.extension == CameraExtension.NONE) return base
        val available = runCatching {
            manager.isExtensionAvailable(base, request.extension.mode)
        }.getOrDefault(false)
        if (!available) return base
        return runCatching {
            manager.getExtensionEnabledCameraSelector(base, request.extension.mode)
        }.getOrDefault(base)
    }

    fun bind(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        request: BindRequest,
        onHistogram: (HistogramStats) -> Unit,
        onActivePhysicalCameraChanged: (String?) -> Unit = {},
    ): Camera {
        val cameraProvider = provider ?: error("initialize() must complete before bind()")
        val selector = selectorFor(request)
        extensionInUse = if (request.extension != CameraExtension.NONE &&
            runCatching { extensions?.isExtensionAvailable(baseSelector(request.lensFacing), request.extension.mode) == true }
                .getOrDefault(false)
        ) {
            request.extension
        } else {
            CameraExtension.NONE
        }

        val previewBuilder = Preview.Builder()
            .setTargetRotation(request.targetRotation)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            var lastPhysicalId: String? = null
            Camera2Interop.Extender(previewBuilder).setSessionCaptureCallback(
                object : CameraCaptureSession.CaptureCallback() {
                    override fun onCaptureCompleted(
                        session: CameraCaptureSession,
                        req: CaptureRequest,
                        result: TotalCaptureResult,
                    ) {
                        val activeId = result.get(CaptureResult.LOGICAL_MULTI_CAMERA_ACTIVE_PHYSICAL_ID)
                        if (activeId != null && activeId != lastPhysicalId) {
                            lastPhysicalId = activeId
                            mainExecutor.execute { onActivePhysicalCameraChanged(activeId) }
                        }
                    }
                }
            )
        }
        if (request.pro.isManualExposure) {
            // Manual values must be applied to the preview as well, otherwise the viewfinder shows
            // what AE would have chosen while the capture uses something else entirely.
            Camera2Interop.Extender(previewBuilder)
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, true)
                .setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, request.pro.iso!!)
                .setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, request.pro.exposureNs!!)
        }
        if (request.pro.focusDioptres != null) {
            Camera2Interop.Extender(previewBuilder)
                .setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                .setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, request.pro.focusDioptres)
        }
        if (request.pro.whiteBalance != WhiteBalanceMode.AUTO) {
            Camera2Interop.Extender(previewBuilder)
                .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, request.pro.whiteBalance.awbMode)
        }

        val newPreview = previewBuilder.build().also {
            it.setSurfaceProvider(previewView.surfaceProvider)
        }

        val newImageCapture = buildImageCapture(request)

        val quality = request.videoQuality.toCameraXQuality()
        recorder = Recorder.Builder()
            .setQualitySelector(
                QualitySelector.from(
                    quality,
                    FallbackStrategy.lowerQualityOrHigherThan(quality),
                )
            )
            .build()

        val newVideoCapture = VideoCapture.withOutput(recorder!!)
        newVideoCapture.targetRotation = request.targetRotation

        val newAnalysis = if (request.wantHistogram) {
            ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                .build()
                .also { analysis ->
                    analysis.setAnalyzer(analysisExecutor, LumaAnalyzer { onHistogram(it) })
                }
        } else {
            null
        }

        // Extensions only implement the still-image pipeline; combining them with VideoCapture
        // makes bindToLifecycle fail on every device tested.
        val useCaseGroup = UseCaseGroup.Builder()
            .addUseCase(newPreview)
            .apply {
                if (request.mode == CaptureMode.VIDEO && extensionInUse == CameraExtension.NONE) {
                    addUseCase(newVideoCapture)
                }
                if (request.mode != CaptureMode.VIDEO) {
                    addUseCase(newImageCapture)
                }
                newAnalysis?.let { addUseCase(it) }
            }
            .build()

        cameraProvider.unbindAll()
        val boundCamera = cameraProvider.bindToLifecycle(lifecycleOwner, selector, useCaseGroup)

        preview = newPreview
        imageCapture = newImageCapture
        videoCapture = newVideoCapture
        imageAnalysis = newAnalysis
        camera = boundCamera
        boundRequest = request

        applyFlash(request.flashMode, newImageCapture)
        return boundCamera
    }

    private fun buildImageCapture(request: BindRequest): ImageCapture {
        // JPEG only: CameraX 1.4 exposes no raw/DNG output format (ImageCapture advertises just
        // OUTPUT_FORMAT_JPEG and OUTPUT_FORMAT_JPEG_ULTRA_HDR). RAW needs a separate Camera2
        // ImageReader + DngCreator pipeline, which cannot share the camera with CameraX.
        val builder = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setTargetRotation(request.targetRotation)
        if (request.pro.isManualExposure) {
            Camera2Interop.Extender(builder)
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, true)
                .setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, request.pro.iso!!)
                .setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, request.pro.exposureNs!!)
        }
        if (request.pro.focusDioptres != null) {
            Camera2Interop.Extender(builder)
                .setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                .setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, request.pro.focusDioptres)
        }
        if (request.pro.whiteBalance != WhiteBalanceMode.AUTO) {
            Camera2Interop.Extender(builder)
                .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, request.pro.whiteBalance.awbMode)
        }
        return builder.build()
    }

    fun updateTargetRotation(rotation: Int) {
        imageCapture?.targetRotation = rotation
        videoCapture?.targetRotation = rotation
    }

    fun applyFlash(flashMode: FlashMode, target: ImageCapture? = imageCapture) {
        when (flashMode) {
            FlashMode.OFF -> {
                target?.flashMode = ImageCapture.FLASH_MODE_OFF
                camera?.cameraControl?.enableTorch(false)
            }
            FlashMode.AUTO -> {
                target?.flashMode = ImageCapture.FLASH_MODE_AUTO
                camera?.cameraControl?.enableTorch(false)
            }
            FlashMode.ON -> {
                target?.flashMode = ImageCapture.FLASH_MODE_ON
                camera?.cameraControl?.enableTorch(false)
            }
            FlashMode.TORCH -> {
                target?.flashMode = ImageCapture.FLASH_MODE_OFF
                camera?.cameraControl?.enableTorch(true)
            }
        }
    }

    fun setZoomRatio(ratio: Float) {
        val control = camera?.cameraControl ?: return
        val state = zoomState ?: return
        control.setZoomRatio(ratio.coerceIn(state.minZoomRatio, state.maxZoomRatio))
    }

    /** Tap-to-focus and tap-to-meter in one gesture, optionally locking AE/AF until unlocked. */
    fun tapToFocus(previewView: PreviewView, x: Float, y: Float, lockAfAe: Boolean = false) {
        val control = camera?.cameraControl ?: return
        boundRequest ?: return
        val factory = SurfaceOrientedMeteringPointFactory(
            previewView.width.toFloat(),
            previewView.height.toFloat(),
        )
        val point = factory.createPoint(x, y)
        val builder = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE,
        )
        if (lockAfAe) {
            builder.disableAutoCancel()
        } else {
            builder.setAutoCancelDuration(3, java.util.concurrent.TimeUnit.SECONDS)
        }
        runCatching { control.startFocusAndMetering(builder.build()) }
    }

    fun unlockFocusAndMetering() {
        runCatching { camera?.cameraControl?.cancelFocusAndMetering() }
    }

    fun setExposureCompensation(index: Int) {
        val camera = camera ?: return
        val state = camera.cameraInfo.exposureState
        if (!state.isExposureCompensationSupported) return
        camera.cameraControl.setExposureCompensationIndex(
            index.coerceIn(state.exposureCompensationRange.lower, state.exposureCompensationRange.upper)
        )
    }

    // ---------------------------------------------------------------- stills

    fun takePhoto(
        finisherRequest: ImageFinisher.Request,
        onSaved: (Uri?, Bitmap?) -> Unit,
        onError: (String) -> Unit,
    ) {
        val capture = imageCapture ?: run { onError("Camera is not ready"); return }
        val name = sink.timestampedName("IMG", "jpg")
        val legacyFile: File? = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            sink.legacyOutputFile("IMG_${System.currentTimeMillis()}", "jpg")
        } else {
            null
        }

        val options = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ImageCapture.OutputFileOptions.Builder(
                context.contentResolver,
                sink.imageCollection(),
                sink.imageContentValues(name, "image/jpeg"),
            ).build()
        } else {
            // Pre-scoped storage: CameraX writes to a real file, then we hand it to the media scanner.
            ImageCapture.OutputFileOptions.Builder(legacyFile!!).build()
        }

        capture.takePicture(options, mainExecutor, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                val finalUri = output.savedUri ?: legacyFile?.let { Uri.fromFile(it) }
                if (finalUri == null) {
                    onSaved(null, null)
                    return
                }
                ioExecutor.execute {
                    val result = ImageFinisher.finish(context, finalUri, finisherRequest)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        sink.clearPending(finalUri)
                    } else {
                        legacyFile?.let { sink.publishLegacyFile(it, "image/jpeg") }
                    }
                    mainExecutor.execute { onSaved(finalUri, result.thumbnail) }
                }
            }

            override fun onError(exception: ImageCaptureException) {
                onError(exception.message ?: "Capture failed")
            }
        })
    }

    /** One frame into an explicit file, used by the timelapse loop (no gallery entry per frame). */
    fun captureTimelapseFrame(
        target: File,
        onSaved: (File) -> Unit,
        onError: (String) -> Unit,
    ) {
        val capture = imageCapture ?: run { onError("Camera is not ready"); return }
        val options = ImageCapture.OutputFileOptions.Builder(target).build()
        capture.takePicture(options, mainExecutor, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(output: ImageCapture.OutputFileResults) = onSaved(target)
            override fun onError(exception: ImageCaptureException) {
                onError(exception.message ?: "Timelapse frame failed")
            }
        })
    }

    // ---------------------------------------------------------------- video

    fun startRecording(
        withAudio: Boolean,
        onStarted: () -> Unit,
        onPausedChanged: (Boolean) -> Unit,
        onFinalised: (Uri?, String?) -> Unit,
        onDuration: (Long) -> Unit,
    ): Boolean {
        val video = videoCapture ?: return false
        if (activeRecording != null) return false

        val name = sink.timestampedName("VID", "mp4")
        val options = MediaStoreOutputOptions.Builder(
            context.contentResolver,
            sink.videoCollection(),
        ).setContentValues(
            android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                        "DCIM/${MediaSink.ALBUM}",
                    )
                }
            }
        ).build()

        val pending = recorder?.prepareRecording(context, options) ?: return false
        val prepared = if (withAudio) pending.withAudioEnabled() else pending

        activeRecording = prepared.start(mainExecutor) { event ->
            when (event) {
                is VideoRecordEvent.Start -> onStarted()
                is VideoRecordEvent.Pause -> onPausedChanged(true)
                is VideoRecordEvent.Resume -> onPausedChanged(false)
                is VideoRecordEvent.Status ->
                    onDuration(event.recordingStats.recordedDurationNanos / 1_000_000L)
                is VideoRecordEvent.Finalize -> {
                    val error = if (event.hasError()) {
                        "Recording stopped with error ${event.error}"
                    } else {
                        null
                    }
                    onFinalised(event.outputResults.outputUri, error)
                    activeRecording = null
                }
            }
        }
        return true
    }

    fun pauseRecording() {
        runCatching { activeRecording?.pause() }
    }

    fun resumeRecording() {
        runCatching { activeRecording?.resume() }
    }

    fun stopRecording() {
        runCatching { activeRecording?.stop() }
        activeRecording = null
    }

    val isRecording: Boolean get() = activeRecording != null

    fun unbind() {
        stopRecording()
        imageAnalysis?.clearAnalyzer()
        provider?.unbindAll()
        preview = null
        imageCapture = null
        videoCapture = null
        imageAnalysis = null
        camera = null
    }

    fun release() {
        unbind()
        analysisExecutor.shutdown()
        ioExecutor.shutdown()
    }
}
