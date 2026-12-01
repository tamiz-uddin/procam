package com.mistral.procam.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mistral.procam.camera.CaptureMode
import com.mistral.procam.core.FilmLook
import com.mistral.procam.core.PortraitEffect
import com.mistral.procam.ui.components.AspectRatioMatteOverlay
import com.mistral.procam.ui.components.CountdownOverlay
import com.mistral.procam.ui.components.CreativeEffectLiveOverlay
import com.mistral.procam.ui.components.FilmLookStrip
import com.mistral.procam.ui.components.FocusReticleOverlay
import com.mistral.procam.ui.components.GlassHistogramCard
import com.mistral.procam.ui.components.GridOverlay
import com.mistral.procam.ui.components.LensFlipButton
import com.mistral.procam.ui.components.LevelIndicator
import com.mistral.procam.ui.components.ManualLensDeck
import com.mistral.procam.ui.components.MessageBar
import com.mistral.procam.ui.components.ModeRow
import com.mistral.procam.ui.components.OpticalLensBadge
import com.mistral.procam.ui.components.PauseRecordingButton
import com.mistral.procam.ui.components.PortraitLivePreviewOverlay
import com.mistral.procam.ui.components.PortraitStudioDeck
import com.mistral.procam.ui.components.ProPanel
import com.mistral.procam.ui.components.QuickSettingsDeck
import com.mistral.procam.ui.components.RecordingPill
import com.mistral.procam.ui.components.ShutterButton
import com.mistral.procam.ui.components.ShutterFlashOverlay
import com.mistral.procam.ui.components.StudioSheet
import com.mistral.procam.ui.components.TimelapseIntervalDeck
import com.mistral.procam.ui.components.TopControls
import com.mistral.procam.ui.components.ZoomStrip
import com.mistral.procam.ui.theme.Accent
import com.mistral.procam.ui.theme.Glass
import com.mistral.procam.ui.theme.GlassPill
import com.mistral.procam.ui.theme.LocalGlassBackdrop
import com.mistral.procam.ui.theme.Motion
import com.mistral.procam.ui.theme.RememberLiveGlassBackdrop
import com.mistral.procam.ui.theme.glassClickable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun CameraScreen(viewModel: CameraViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var permissionsGranted by remember { mutableStateOf(hasCameraPermission(context)) }
    var showStudioSheet by remember { mutableStateOf(false) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var draggingEv by remember { mutableStateOf(false) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var flipSnapshot by remember { mutableStateOf<Bitmap?>(null) }
    var opticalSwitchSnapshot by remember { mutableStateOf<Bitmap?>(null) }
    var isStreaming by remember { mutableStateOf(true) }

    val glassBackdrop = RememberLiveGlassBackdrop(
        previewView = previewViewRef,
        active = permissionsGranted && isStreaming,
    )

    LaunchedEffect(state.isSwitchingOpticalLens) {
        if (state.isSwitchingOpticalLens) {
            val snap = runCatching {
                previewViewRef?.bitmap?.let { raw ->
                    val w = (raw.width / 4).coerceAtLeast(1)
                    val h = (raw.height / 4).coerceAtLeast(1)
                    Bitmap.createScaledBitmap(raw, w, h, true).also {
                        if (it !== raw) raw.recycle()
                    }
                }
            }.getOrNull()
            opticalSwitchSnapshot = snap
            delay(320L)
            opticalSwitchSnapshot = null
        }
    }

    val animatedUiRotation by animateFloatAsState(
        targetValue = state.uiRotationDegrees,
        animationSpec = Motion.gentle(),
        label = "uiRotation",
    )

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        permissionsGranted = result[Manifest.permission.CAMERA] == true
    }

    LaunchedEffect(Unit) {
        if (!permissionsGranted) permissionLauncher.launch(requiredPermissions())
    }

    fun triggerSmoothLensFlip() {
        if (!state.frontLensExists || state.recording || state.timelapseActive) return
        val pv = previewViewRef
        val snap = runCatching {
            pv?.bitmap?.let { raw ->
                val w = (raw.width / 4).coerceAtLeast(1)
                val h = (raw.height / 4).coerceAtLeast(1)
                Bitmap.createScaledBitmap(raw, w, h, true).also {
                    if (it !== raw) raw.recycle()
                }
            }
        }.getOrNull()
        flipSnapshot = snap
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        viewModel.flipLens()
        if (snap != null) {
            scope.launch {
                delay(480L)
                flipSnapshot = null
            }
        }
    }

    CompositionLocalProvider(LocalGlassBackdrop provides glassBackdrop) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onGloballyPositioned { glassBackdrop.rootSize = it.size },
    ) {
        if (!permissionsGranted) {
            PermissionGate(
                onRequest = { permissionLauncher.launch(requiredPermissions()) },
                onOpenSettings = {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null),
                        )
                    )
                },
            )
            return@Box
        }

        val liveLook = if (state.mode == CaptureMode.PORTRAIT && state.portraitEffect == PortraitEffect.STAGE_MONO) {
            FilmLook.MONO_NOIR
        } else {
            state.filmLook
        }

        CameraPreview(
            viewModel = viewModel,
            filmLook = liveLook,
            onPreviewViewReady = { previewViewRef = it },
            onStreamStateChanged = { streaming -> isStreaming = streaming },
            modifier = Modifier.fillMaxSize(),
        )

        // Smooth 3D blurred flip transition overlay when switching front/rear lenses
        flipSnapshot?.let { bmp ->
            LensFlipTransitionOverlay(
                snapshot = bmp,
                streamReady = isStreaming && !state.isFlippingLens,
                onFinished = { flipSnapshot = null },
            )
        }

        // Smooth frosted crossfade when dynamically switching standalone rear optical lenses (1x <-> 2x)
        opticalSwitchSnapshot?.let { bmp ->
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(14.dp),
            )
        }

        // Live Portrait depth falloff & Creative FX preview
        PortraitLivePreviewOverlay(
            visible = state.mode == CaptureMode.PORTRAIT,
            fStop = state.portraitFStop,
            effect = state.portraitEffect,
            focusNormX = state.focusNormX,
            focusNormY = state.focusNormY,
        )
        CreativeEffectLiveOverlay(effect = state.creativeEffect)

        // Aspect ratio framing matte
        AspectRatioMatteOverlay(aspectRatio = state.aspectRatio)

        // Gesture layer sits directly above the preview so tapped/pinched coordinates map 1:1 onto it.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoom, _ ->
                        if (zoom != 1f) viewModel.pinchZoom(zoom)
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { offset ->
                            viewModel.closeDrawers()
                            focusPoint = offset
                            viewModel.tapToFocus(offset.x, offset.y, lockAfAe = false)
                        },
                        onDoubleTap = {
                            triggerSmoothLensFlip()
                        },
                        onLongPress = { offset ->
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            focusPoint = offset
                            viewModel.tapToFocus(offset.x, offset.y, lockAfAe = true)
                        },
                    )
                },
        )

        LaunchedEffect(focusPoint, draggingEv, state.afAeLocked) {
            if (focusPoint != null && !draggingEv && !state.afAeLocked) {
                delay(2_200L)
                focusPoint = null
            }
        }
        focusPoint?.let { pt ->
            FocusReticleOverlay(
                offset = pt,
                locked = state.afAeLocked,
                evIndex = state.evIndex,
                evRange = state.evRange,
                onEvChange = viewModel::setExposureCompensation,
                onDragStateChanged = { draggingEv = it },
            )
        }

        GridOverlay(state.grid)

        LevelIndicator(
            rollDegrees = state.levelRoll,
            available = state.showLevel && state.levelAvailable,
            modifier = Modifier.align(Alignment.Center),
        )

        CountdownOverlay(
            secondsRemaining = state.countdownRemaining,
            modifier = Modifier.align(Alignment.Center),
        )

        ShutterFlashOverlay(flashTick = state.captureFlashTick)

        if (state.showHistogram) {
            GlassHistogramCard(
                stats = state.histogramStats,
                uiRotation = animatedUiRotation,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .safeDrawingPadding()
                    .padding(top = 66.dp, end = 14.dp),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding(),
        ) {
            TopControls(
                state = state,
                uiRotation = animatedUiRotation,
                onFlash = viewModel::cycleFlash,
                onIsp = viewModel::cycleIspProfile,
                onVideoQualityCycle = viewModel::cycleVideoQuality,
                onPortraitToggle = { viewModel.toggleTray(ActiveTray.PORTRAIT) },
                onTimelapseIntervalToggle = { viewModel.toggleTray(ActiveTray.TIMELAPSE_INTERVAL) },
                onLookToggle = viewModel::toggleLookStrip,
                onPro = viewModel::togglePro,
                onQuickDrawer = viewModel::toggleQuickSettings,
                onUnlockAfAe = {
                    viewModel.unlockAfAe()
                    focusPoint = null
                },
            )

            AnimatedVisibility(
                visible = state.activeTray == ActiveTray.QUICK_SETTINGS,
                enter = fadeIn() + expandVertically(animationSpec = Motion.gentle()),
                exit = fadeOut() + shrinkVertically(animationSpec = Motion.gentle()),
            ) {
                QuickSettingsDeck(
                    state = state,
                    onAspectRatio = viewModel::setAspectRatio,
                    onTimer = viewModel::cycleTimer,
                    onGrid = viewModel::setGrid,
                    onToggleLevel = viewModel::toggleLevel,
                    onToggleHistogram = viewModel::toggleHistogram,
                    onToggleAudio = viewModel::toggleRecordAudio,
                    onVideoQuality = viewModel::setVideoQuality,
                    onWatermarkStyle = viewModel::setWatermarkStyle,
                    onExtension = viewModel::setExtension,
                    onOpenStudio = {
                        viewModel.closeDrawers()
                        showStudioSheet = true
                    },
                )
            }

            AnimatedVisibility(
                visible = state.activeTray == ActiveTray.LOOKS_FX,
                enter = fadeIn() + expandVertically(animationSpec = Motion.gentle()),
                exit = fadeOut() + shrinkVertically(animationSpec = Motion.gentle()),
            ) {
                FilmLookStrip(
                    selectedLook = state.filmLook,
                    selectedEffect = state.creativeEffect,
                    onSelectLook = viewModel::setFilmLook,
                    onSelectEffect = viewModel::setCreativeEffect,
                )
            }

            Spacer(Modifier.weight(1f))

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (state.recording) {
                    RecordingPill(state.recordedMillis, paused = state.recordingPaused)
                    Spacer(Modifier.height(8.dp))
                }
                if (state.timelapseActive) {
                    TimelapsePill(state.timelapseFrames, state.timelapseIntervalMs)
                    Spacer(Modifier.height(8.dp))
                }

                // Strict single contextual bottom tray (never stacks multiple panels!)
                AnimatedVisibility(
                    visible = state.activeTray == ActiveTray.PRO_DECK,
                    enter = fadeIn() + expandVertically(animationSpec = Motion.gentle()),
                    exit = fadeOut() + shrinkVertically(animationSpec = Motion.gentle()),
                ) {
                    ProPanel(
                        state = state,
                        onIso = viewModel::onIsoChanged,
                        onShutter = viewModel::onShutterChanged,
                        onFocus = viewModel::onFocusChanged,
                        onEv = viewModel::setExposureCompensation,
                        onWhiteBalance = viewModel::setWhiteBalance,
                        onCommit = viewModel::commitProChanges,
                        onReset = viewModel::resetPro,
                    )
                }

                AnimatedVisibility(
                    visible = state.activeTray == ActiveTray.LENS_PICKER,
                    enter = fadeIn() + expandVertically(animationSpec = Motion.snappy()),
                    exit = fadeOut() + shrinkVertically(animationSpec = Motion.snappy()),
                ) {
                    ManualLensDeck(
                        lenses = state.manualSelectableLenses,
                        manualLockId = state.manualLensLockId,
                        onSelectLens = viewModel::selectManualLens,
                    )
                }

                AnimatedVisibility(
                    visible = state.activeTray == ActiveTray.PORTRAIT,
                    enter = fadeIn() + expandVertically(animationSpec = Motion.snappy()),
                    exit = fadeOut() + shrinkVertically(animationSpec = Motion.snappy()),
                ) {
                    PortraitStudioDeck(
                        fStop = state.portraitFStop,
                        effect = state.portraitEffect,
                        onFStop = viewModel::setPortraitFStop,
                        onEffect = viewModel::setPortraitEffect,
                    )
                }

                AnimatedVisibility(
                    visible = state.activeTray == ActiveTray.TIMELAPSE_INTERVAL,
                    enter = fadeIn() + expandVertically(animationSpec = Motion.snappy()),
                    exit = fadeOut() + shrinkVertically(animationSpec = Motion.snappy()),
                ) {
                    TimelapseIntervalDeck(
                        intervalMs = state.timelapseIntervalMs,
                        onSelect = viewModel::setTimelapseInterval,
                    )
                }

                if (state.proEnabled && state.activeTray != ActiveTray.PRO_DECK) {
                    ProBadge(
                        iso = state.pro.iso,
                        shutterNanos = state.pro.exposureNs,
                        focusDioptres = state.pro.focusDioptres,
                    )
                    Spacer(Modifier.height(6.dp))
                }

                state.message?.let { message ->
                    MessageBar(message = message, onDismiss = viewModel::consumeMessage)
                    Spacer(Modifier.height(8.dp))
                }

                // Compact dynamic context pill row: Manual Lens Switcher + Portrait trigger
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OpticalLensBadge(
                        label = state.activeOpticalLensLabel,
                        isManualLocked = state.manualLensLockId != null,
                        onClick = { viewModel.toggleTray(ActiveTray.LENS_PICKER) },
                    )
                    if (state.mode == CaptureMode.PORTRAIT) {
                        GlassPill(
                            tint = if (state.activeTray == ActiveTray.PORTRAIT) Accent.copy(alpha = 0.22f) else Color.Transparent,
                            borderTint = if (state.activeTray == ActiveTray.PORTRAIT) Accent else Color.White,
                            contentPadding = PaddingValues(horizontal = 11.dp, vertical = 5.dp),
                            modifier = Modifier.glassClickable { viewModel.toggleTray(ActiveTray.PORTRAIT) },
                        ) {
                            Text(
                                text = "f/${state.portraitFStop} · ${state.portraitEffect.label}",
                                color = Accent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.6.sp,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))

                ZoomStrip(
                    presets = state.zoomPresets,
                    zoomRange = state.zoomRange,
                    intrinsicZoom = state.intrinsicZoom,
                    activeZoom = state.zoomRatio,
                    uiRotation = animatedUiRotation,
                    onSelect = { ratio, animate -> viewModel.zoomTo(ratio, animate) },
                )

                Spacer(Modifier.height(10.dp))

                ModeRow(
                    current = state.mode,
                    canRecordVideo = state.canRecordVideo,
                    enabled = !state.recording && !state.timelapseActive,
                    onSelect = viewModel::setMode,
                )

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 30.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    LastMediaButton(
                        uri = state.lastMedia,
                        thumbnail = state.lastThumbnail,
                        saving = state.savingCapture,
                        uiRotation = animatedUiRotation,
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        ShutterButton(
                            mode = state.mode,
                            recording = state.recording,
                            timelapseActive = state.timelapseActive,
                            enabled = !state.initialising || state.recording,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                viewModel.shutter()
                            },
                        )
                        AnimatedVisibility(visible = state.recording) {
                            PauseRecordingButton(
                                paused = state.recordingPaused,
                                uiRotation = animatedUiRotation,
                                onClick = viewModel::togglePauseRecording,
                            )
                        }
                    }

                    if (state.frontLensExists) {
                        LensFlipButton(
                            flipCount = state.flipCount,
                            uiRotation = animatedUiRotation,
                            enabled = !state.recording && !state.timelapseActive,
                            onClick = { triggerSmoothLensFlip() },
                        )
                    } else {
                        Spacer(Modifier.width(52.dp))
                    }
                }

                Spacer(Modifier.height(14.dp))
            }
        }

        state.fatal?.let { message ->
            Text(
                text = message,
                color = MaterialTheme.colorScheme.error,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(32.dp),
            )
        }
    }

    DisposableEffect(Unit) {
        viewModel.startSensors()
        onDispose { viewModel.stopSensors() }
    }

    if (showStudioSheet) {
        StudioSheet(
            state = state,
            onDismiss = { showStudioSheet = false },
            onIspProfile = viewModel::setIspProfile,
            onWatermarkStyle = viewModel::setWatermarkStyle,
            onWatermarkTitle = viewModel::setWatermarkCustomTitle,
            onToggleWatermarkExif = viewModel::toggleWatermarkExif,
            onToggleWatermarkTime = viewModel::toggleWatermarkTimestamp,
            onToggleMirrorFront = viewModel::toggleMirrorFrontCamera,
        )
    }
    }
}

@Composable
private fun CameraPreview(
    viewModel: CameraViewModel,
    filmLook: FilmLook,
    onPreviewViewReady: (PreviewView) -> Unit,
    onStreamStateChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(previewView, lifecycleOwner) {
        onPreviewViewReady(previewView)
        val observer = androidx.lifecycle.Observer<PreviewView.StreamState> { s ->
            onStreamStateChanged(s == PreviewView.StreamState.STREAMING)
        }
        previewView.previewStreamState.observe(lifecycleOwner, observer)
        onDispose { previewView.previewStreamState.removeObserver(observer) }
    }

    val previewModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && filmLook != FilmLook.STANDARD) {
        modifier.graphicsLayer {
            renderEffect = RenderEffect.createColorFilterEffect(
                ColorMatrixColorFilter(filmLook.toAndroidColorMatrix())
            ).asComposeRenderEffect()
        }
    } else {
        modifier
    }

    AndroidView(factory = { previewView }, modifier = previewModifier)

    LaunchedEffect(previewView, lifecycleOwner) {
        viewModel.attach(lifecycleOwner, previewView)
    }
}

@Composable
private fun LensFlipTransitionOverlay(
    snapshot: Bitmap,
    streamReady: Boolean,
    onFinished: () -> Unit,
) {
    val rotation = remember { Animatable(0f) }
    val alpha = remember { Animatable(1f) }
    val density = LocalDensity.current.density

    LaunchedEffect(snapshot) {
        rotation.animateTo(180f, animationSpec = tween(durationMillis = 320))
    }
    LaunchedEffect(streamReady) {
        if (streamReady && rotation.value > 90f) {
            alpha.animateTo(0f, animationSpec = tween(durationMillis = 160))
            onFinished()
        }
    }

    Image(
        bitmap = snapshot.asImageBitmap(),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .fillMaxSize()
            .blur(20.dp)
            .graphicsLayer {
                rotationY = rotation.value
                cameraDistance = 14f * density
                this.alpha = alpha.value
            },
    )
}

@Composable
private fun ProBadge(iso: Int?, shutterNanos: Long?, focusDioptres: Float?) {
    val isoText = iso?.toString() ?: "AUTO"
    val shutterText = when {
        shutterNanos == null -> "AUTO"
        shutterNanos >= 1_000_000_000L ->
            String.format(java.util.Locale.US, "%.1fs", shutterNanos / 1_000_000_000.0)
        else -> "1/${(1_000_000_000.0 / shutterNanos).toInt()}"
    }
    val focusText = when {
        focusDioptres == null -> "AF"
        focusDioptres <= 0.001f -> "∞"
        else -> String.format(java.util.Locale.US, "%.2fdpt", focusDioptres)
    }
    GlassPill(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
    ) {
        Text(
            text = "ISO $isoText · $shutterText · $focusText",
            color = Accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun TimelapsePill(frames: Int, intervalMs: Long) {
    GlassPill(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(Accent)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "$frames frames · every ${intervalMs / 1000}s",
                color = Color.White,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun LastMediaButton(
    uri: Uri?,
    thumbnail: Bitmap?,
    saving: Boolean,
    uiRotation: Float,
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(14.dp)
    val borderBrush = if (saving) Glass.edge(1.2f, Accent) else Glass.edge(1f)
    Box(
        modifier = Modifier
            .size(52.dp)
            .glassClickable(enabled = uri != null) {
                if (uri != null) {
                    val mime = context.contentResolver.getType(uri) ?: "image/*"
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(uri, mime)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                        )
                    }
                }
            }
            .clip(shape)
            .background(Glass.scrim)
            .border(if (saving) 2.dp else 1.2.dp, borderBrush, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (thumbnail != null) {
            Image(
                bitmap = thumbnail.asImageBitmap(),
                contentDescription = "Open last capture",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationZ = uiRotation },
            )
        } else {
            Icon(
                imageVector = Icons.Filled.PhotoLibrary,
                contentDescription = if (uri == null) "No recent capture" else "Open last capture",
                tint = if (uri == null) Color(0x55FFFFFF) else Color.White,
                modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer { rotationZ = uiRotation },
            )
        }
    }
}

@Composable
private fun PermissionGate(onRequest: () -> Unit, onOpenSettings: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Camera access required",
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "ProCam needs the camera to show a preview and the microphone to record sound. Captures stay on this device.",
            color = Color(0xAAFFFFFF),
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onRequest) { Text("Grant access") }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Already denied twice? Open settings",
            color = Color(0x99FFFFFF),
            fontSize = 12.sp,
            modifier = Modifier
                .clickable(onClick = onOpenSettings)
                .padding(8.dp),
        )
    }
}

private fun hasCameraPermission(context: android.content.Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED

private fun requiredPermissions(): Array<String> {
    val permissions = mutableListOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
        permissions.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }
    return permissions.toTypedArray()
}
