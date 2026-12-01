package com.mistral.procam.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Camera
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mistral.procam.camera.CameraExtension
import com.mistral.procam.camera.CaptureMode
import com.mistral.procam.camera.FlashMode
import com.mistral.procam.camera.GridMode
import com.mistral.procam.core.AspectRatio
import com.mistral.procam.core.CreativeEffect
import com.mistral.procam.core.DeviceCapabilityProbe
import com.mistral.procam.core.FilmLook
import com.mistral.procam.core.IspProfile
import com.mistral.procam.core.OpticalLensInfo
import com.mistral.procam.core.PortraitEffect
import com.mistral.procam.core.PortraitProcessor
import com.mistral.procam.core.VideoQualityOption
import com.mistral.procam.core.WatermarkStyle
import com.mistral.procam.core.WhiteBalanceMode
import com.mistral.procam.ui.ActiveTray
import com.mistral.procam.ui.CameraUiState
import com.mistral.procam.ui.theme.Accent
import com.mistral.procam.ui.theme.Glass
import com.mistral.procam.ui.theme.GlassChip
import com.mistral.procam.ui.theme.GlassIconButton
import com.mistral.procam.ui.theme.GlassPill
import com.mistral.procam.ui.theme.GlassSurface
import com.mistral.procam.ui.theme.GlassTextShadow
import com.mistral.procam.ui.theme.Motion
import com.mistral.procam.ui.theme.RecordingRed
import com.mistral.procam.ui.theme.glassClickable
import com.mistral.procam.ui.theme.pureLiquidGlass
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

@Composable
fun TopControls(
    state: CameraUiState,
    uiRotation: Float,
    onFlash: () -> Unit,
    onIsp: () -> Unit,
    onVideoQualityCycle: () -> Unit,
    onPortraitToggle: () -> Unit,
    onTimelapseIntervalToggle: () -> Unit,
    onLookToggle: () -> Unit,
    onPro: () -> Unit,
    onQuickDrawer: () -> Unit,
    onUnlockAfAe: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GlassPill(
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.hasFlashUnit) {
                    val (icon, label) = when (state.flash) {
                        FlashMode.OFF -> Icons.Filled.FlashOff to "Flash off"
                        FlashMode.AUTO -> Icons.Filled.FlashAuto to "Flash auto"
                        FlashMode.ON -> Icons.Filled.FlashOn to "Flash on"
                        FlashMode.TORCH -> Icons.Filled.Highlight to "Torch"
                    }
                    GlassIconButton(
                        icon = icon,
                        contentDescription = label,
                        active = state.flash != FlashMode.OFF,
                        uiRotation = uiRotation,
                        size = 38.dp,
                        onClick = onFlash,
                    )
                }

                // Dynamic mode-aware primary action pill
                when (state.mode) {
                    CaptureMode.PHOTO -> {
                        GlassIconButton(
                            icon = Icons.Filled.AutoAwesome,
                            contentDescription = "ISP Engine",
                            active = state.ispProfile != IspProfile.OFF,
                            badgeText = state.ispProfile.badge,
                            uiRotation = uiRotation,
                            size = 38.dp,
                            onClick = onIsp,
                        )
                    }
                    CaptureMode.PORTRAIT -> {
                        GlassIconButton(
                            icon = Icons.Filled.Camera,
                            contentDescription = "Portrait aperture",
                            active = state.activeTray == ActiveTray.PORTRAIT,
                            badgeText = "f/${state.portraitFStop}",
                            uiRotation = uiRotation,
                            size = 38.dp,
                            onClick = onPortraitToggle,
                        )
                    }
                    CaptureMode.VIDEO -> {
                        GlassIconButton(
                            icon = Icons.Filled.AspectRatio,
                            contentDescription = "Video quality",
                            active = state.videoQuality == VideoQualityOption.UHD,
                            badgeText = state.videoQuality.badge,
                            uiRotation = uiRotation,
                            size = 38.dp,
                            onClick = onVideoQualityCycle,
                        )
                    }
                    CaptureMode.TIMELAPSE -> {
                        val secs = state.timelapseIntervalMs / 1000f
                        val label = if (secs < 1f) "${state.timelapseIntervalMs}ms" else "${secs.roundToInt()}s"
                        GlassIconButton(
                            icon = Icons.Filled.Timer,
                            contentDescription = "Timelapse interval",
                            active = state.activeTray == ActiveTray.TIMELAPSE_INTERVAL,
                            badgeText = label,
                            uiRotation = uiRotation,
                            size = 38.dp,
                            onClick = onTimelapseIntervalToggle,
                        )
                    }
                }

                if (state.mode != CaptureMode.VIDEO) {
                    GlassIconButton(
                        icon = Icons.Filled.AutoAwesome,
                        contentDescription = "Film look & effects",
                        active = state.filmLook != FilmLook.STANDARD ||
                            state.creativeEffect != CreativeEffect.NONE ||
                            state.activeTray == ActiveTray.LOOKS_FX,
                        badgeText = if (state.filmLook != FilmLook.STANDARD) state.filmLook.shortCode else null,
                        uiRotation = uiRotation,
                        size = 38.dp,
                        onClick = onLookToggle,
                    )
                }

                if (state.capabilities?.supportsProMode == true && state.mode != CaptureMode.VIDEO) {
                    GlassIconButton(
                        icon = Icons.Filled.Tune,
                        contentDescription = "Pro controls",
                        active = state.proEnabled || state.activeTray == ActiveTray.PRO_DECK,
                        badgeText = "PRO",
                        uiRotation = uiRotation,
                        size = 38.dp,
                        onClick = onPro,
                    )
                }

                GlassIconButton(
                    icon = Icons.Filled.ExpandMore,
                    contentDescription = "Quick settings",
                    active = state.activeTray == ActiveTray.QUICK_SETTINGS,
                    uiRotation = uiRotation + if (state.activeTray == ActiveTray.QUICK_SETTINGS) 180f else 0f,
                    size = 38.dp,
                    onClick = onQuickDrawer,
                )
            }
        }

        AnimatedVisibility(
            visible = state.afAeLocked,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            GlassPill(
                tint = Accent.copy(alpha = 0.22f),
                borderTint = Accent,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                modifier = Modifier
                    .padding(top = 8.dp)
                    .glassClickable(onClick = onUnlockAfAe),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = Accent,
                        modifier = Modifier.size(12.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "AE / AF LOCKED · TAP TO UNLOCK",
                        color = Accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                    )
                }
            }
        }
    }
}

@Composable
fun QuickSettingsDeck(
    state: CameraUiState,
    onAspectRatio: (AspectRatio) -> Unit,
    onTimer: () -> Unit,
    onGrid: (GridMode) -> Unit,
    onToggleLevel: () -> Unit,
    onToggleHistogram: () -> Unit,
    onToggleAudio: () -> Unit,
    onVideoQuality: (VideoQualityOption) -> Unit,
    onWatermarkStyle: (WatermarkStyle) -> Unit,
    onExtension: (CameraExtension) -> Unit,
    onOpenStudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        shape = Glass.shapeLarge,
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Quick toggles row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GlassChip(
                    label = if (state.timerSeconds > 0) "Timer ${state.timerSeconds}s" else "Timer Off",
                    selected = state.timerSeconds > 0,
                    onClick = onTimer,
                )
                if (state.levelAvailable) {
                    GlassChip(
                        label = "Level",
                        selected = state.showLevel,
                        onClick = onToggleLevel,
                    )
                }
                GlassChip(
                    label = "Histogram",
                    selected = state.showHistogram,
                    onClick = onToggleHistogram,
                )
                GlassChip(
                    label = if (state.recordAudio) "Mic On" else "Mic Muted",
                    selected = state.recordAudio,
                    onClick = onToggleAudio,
                )
            }

            // Aspect Ratio row
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "ASPECT RATIO",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.3.sp,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AspectRatio.entries.forEach { ratio ->
                        GlassChip(
                            label = ratio.label,
                            selected = state.aspectRatio == ratio,
                            onClick = { onAspectRatio(ratio) },
                        )
                    }
                }
            }

            // Composition Grids
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "COMPOSITION GRID",
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.3.sp,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GridMode.entries.forEach { grid ->
                        GlassChip(
                            label = grid.label,
                            selected = state.grid == grid,
                            onClick = { onGrid(grid) },
                        )
                    }
                }
            }

            // Video quality (if supported)
            val qualities = state.capabilities?.supportedVideoQualities.orEmpty()
            if (qualities.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "VIDEO RESOLUTION",
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.3.sp,
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        qualities.forEach { q ->
                            GlassChip(
                                label = q.badge,
                                selected = state.videoQuality == q,
                                onClick = { onVideoQuality(q) },
                            )
                        }
                    }
                }
            }

            // Watermark quick select + Studio link
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "WATERMARK",
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.3.sp,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(Glass.shapePill)
                            .glassClickable(onClick = onOpenStudio)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.WaterDrop,
                            contentDescription = null,
                            tint = Accent,
                            modifier = Modifier.size(12.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "Studio & Specs →",
                            color = Accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WatermarkStyle.entries.forEach { style ->
                        GlassChip(
                            label = style.label,
                            selected = state.watermarkStyle == style,
                            onClick = { onWatermarkStyle(style) },
                        )
                    }
                }
            }

            // OEM Extensions
            if (state.availableExtensions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "OEM COMPUTATIONAL",
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.3.sp,
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        GlassChip(
                            label = CameraExtension.NONE.label,
                            selected = state.extension == CameraExtension.NONE,
                            onClick = { onExtension(CameraExtension.NONE) },
                        )
                        state.availableExtensions.forEach { ext ->
                            GlassChip(
                                label = ext.label,
                                selected = state.extension == ext,
                                onClick = { onExtension(ext) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FilmLookStrip(
    selectedLook: FilmLook,
    selectedEffect: CreativeEffect,
    onSelectLook: (FilmLook) -> Unit,
    onSelectEffect: (CreativeEffect) -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        shape = Glass.shapeLarge,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilmLook.entries.forEach { look ->
                    val isSelected = look == selectedLook
                    val borderColor by animateColorAsState(
                        targetValue = if (isSelected) Accent else Color.White.copy(alpha = 0.28f),
                        animationSpec = Motion.snappy(),
                        label = "lookBorder",
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .glassClickable { onSelectLook(look) }
                            .clip(Glass.shapePill)
                            .background(
                                if (isSelected) Accent.copy(alpha = 0.24f)
                                else Color.White.copy(alpha = 0.12f)
                            )
                            .border(1.dp, borderColor, Glass.shapePill)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Box(
                            Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(Color(look.accentHex)),
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = look.label,
                            color = if (isSelected) Accent else Color.White,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "OPTICAL FX",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                )
                CreativeEffect.entries.forEach { fx ->
                    GlassChip(
                        label = fx.label,
                        selected = fx == selectedEffect,
                        onClick = { onSelectEffect(fx) },
                    )
                }
            }
        }
    }
}

@Composable
fun PortraitStudioDeck(
    fStop: Float,
    effect: PortraitEffect,
    onFStop: (Float) -> Unit,
    onEffect: (PortraitEffect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        shape = Glass.shapeLarge,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PortraitEffect.entries.forEach { item ->
                    GlassChip(
                        label = item.label,
                        selected = effect == item,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onEffect(item)
                        },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "APERTURE",
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    PortraitProcessor.F_STOPS.forEach { stop ->
                        val selected = abs(stop - fStop) < 0.05f
                        Text(
                            text = "f/$stop",
                            color = if (selected) Color(0xFF1A1400) else Color.White,
                            fontSize = 10.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier
                                .glassClickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onFStop(stop)
                                }
                                .clip(Glass.shapePill)
                                .background(if (selected) Accent else Color.White.copy(alpha = 0.12f))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun OpticalLensBadge(
    label: String,
    isManualLocked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassPill(
        tint = if (isManualLocked) Accent.copy(alpha = 0.20f) else Color.Transparent,
        borderTint = if (isManualLocked) Accent else Color.White,
        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 5.dp),
        modifier = modifier.glassClickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (isManualLocked) Accent else Color(0xFF5EEAD4)),
            )
            AnimatedContent(targetState = label, label = "opticalLensLabel") { current ->
                Text(
                    text = current,
                    color = if (isManualLocked) Accent else Color.White.copy(alpha = 0.95f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.9.sp,
                    style = androidx.compose.ui.text.TextStyle(shadow = GlassTextShadow),
                )
            }
        }
    }
}

@Composable
fun ManualLensDeck(
    lenses: List<OpticalLensInfo>,
    manualLockId: String?,
    onSelectLens: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    GlassSurface(
        modifier = modifier.padding(horizontal = 14.dp, vertical = 4.dp),
        shape = Glass.shapeLarge,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "MANUAL OPTICAL LENS",
                color = Accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
                style = androidx.compose.ui.text.TextStyle(shadow = GlassTextShadow),
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GlassChip(
                    label = "AUTO",
                    selected = manualLockId == null,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectLens(null)
                    },
                )
                lenses.forEach { lens ->
                    val ratioStr = if (lens.opticalZoomRatio < 1f) {
                        "${lens.opticalZoomRatio}×"
                    } else {
                        "${lens.opticalZoomRatio.roundToInt()}×"
                    }
                    val ap = lens.aperture?.let { String.format(java.util.Locale.US, " f/%.1f", it) }.orEmpty()
                    GlassChip(
                        label = "$ratioStr · ${lens.focalLength35mm}mm$ap",
                        selected = manualLockId == lens.cameraId,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectLens(lens.cameraId)
                        },
                    )
                }
            }
            if (lenses.isEmpty()) {
                Text(
                    text = "Single logical lens reported by HAL",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 11.sp,
                )
            }
        }
    }
}

@Composable
fun TimelapseIntervalDeck(
    intervalMs: Long,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = listOf(500L to "0.5s", 1_000L to "1s", 2_000L to "2s", 5_000L to "5s", 10_000L to "10s")
    GlassPill(
        modifier = modifier.padding(vertical = 4.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { (ms, label) ->
                GlassChip(
                    label = label,
                    selected = intervalMs == ms,
                    onClick = { onSelect(ms) },
                )
            }
        }
    }
}

@Composable
fun ZoomStrip(
    presets: List<Float>,
    zoomRange: ClosedFloatingPointRange<Float>,
    intrinsicZoom: Float,
    activeZoom: Float,
    uiRotation: Float,
    onSelect: (Float, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (presets.size <= 1 && zoomRange.endInclusive <= zoomRange.start + 0.1f) return
    val haptic = LocalHapticFeedback.current
    var dialExpanded by remember { mutableStateOf(false) }
    var dialInteractTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(dialExpanded, dialInteractTick) {
        if (dialExpanded) {
            kotlinx.coroutines.delay(2_200L)
            dialExpanded = false
        }
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AnimatedVisibility(
            visible = dialExpanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            GlassPill(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                modifier = Modifier
                    .padding(bottom = 8.dp)
                    .width(240.dp)
                    .pointerInput(zoomRange) {
                        detectHorizontalDragGestures(
                            onHorizontalDrag = { _, dragAmount ->
                                dialInteractTick++
                                val lnMin = ln(zoomRange.start.coerceAtLeast(0.1f))
                                val lnMax = ln(zoomRange.endInclusive.coerceAtLeast(0.2f))
                                val currentLn = ln(activeZoom.coerceIn(zoomRange.start, zoomRange.endInclusive))
                                val deltaLn = (dragAmount / size.width) * (lnMax - lnMin) * 1.4f
                                val next = exp((currentLn + deltaLn).coerceIn(lnMin, lnMax))
                                onSelect(next, false)
                            },
                        )
                    },
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = formatZoom(activeZoom, intrinsicZoom, precise = true),
                        color = Accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Canvas(
                        Modifier
                            .fillMaxWidth()
                            .height(14.dp),
                    ) {
                        val ticks = 21
                        val spacing = size.width / (ticks - 1)
                        val progress = ((ln(activeZoom.coerceAtLeast(0.1f)) - ln(zoomRange.start.coerceAtLeast(0.1f))) /
                            (ln(zoomRange.endInclusive.coerceAtLeast(0.2f)) - ln(zoomRange.start.coerceAtLeast(0.1f)))
                                .coerceAtLeast(0.01f)).coerceIn(0f, 1f)
                        for (i in 0 until ticks) {
                            val x = i * spacing
                            val tall = i % 5 == 0
                            drawLine(
                                color = Color.White.copy(alpha = if (tall) 0.7f else 0.35f),
                                start = Offset(x, if (tall) 2f else 5f),
                                end = Offset(x, size.height - 2f),
                                strokeWidth = 1.2.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                        val thumbX = progress * size.width
                        drawLine(
                            color = Accent,
                            start = Offset(thumbX, 0f),
                            end = Offset(thumbX, size.height),
                            strokeWidth = 2.4.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
        }

        GlassPill(
            contentPadding = PaddingValues(horizontal = 5.dp, vertical = 4.dp),
            modifier = Modifier.pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = {
                        dialExpanded = true
                        dialInteractTick++
                    },
                    onHorizontalDrag = { _, dragAmount ->
                        dialInteractTick++
                        val lnMin = ln(zoomRange.start.coerceAtLeast(0.1f))
                        val lnMax = ln(zoomRange.endInclusive.coerceAtLeast(0.2f))
                        val currentLn = ln(activeZoom.coerceIn(zoomRange.start, zoomRange.endInclusive))
                        val deltaLn = (dragAmount / 480f) * (lnMax - lnMin)
                        val next = exp((currentLn + deltaLn).coerceIn(lnMin, lnMax))
                        onSelect(next, false)
                    },
                )
            },
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                presets.forEach { preset ->
                    val selected = abs(preset - activeZoom) < 0.08f
                    val bg by animateColorAsState(
                        targetValue = if (selected) Accent else Color.Transparent,
                        animationSpec = Motion.snappy(),
                        label = "zoomChipBg",
                    )
                    val textColor = if (selected) Color(0xFF1A1400) else Color.White
                    Text(
                        text = formatZoom(preset, intrinsicZoom, precise = false),
                        color = textColor,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier
                            .glassClickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (selected) dialExpanded = !dialExpanded
                                else onSelect(preset, true)
                            }
                            .clip(Glass.shapePill)
                            .background(bg)
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                            .graphicsLayer { rotationZ = uiRotation },
                    )
                }
            }
        }
    }
}

private fun formatZoom(ratio: Float, intrinsic: Float, precise: Boolean): String {
    val relative = ratio / intrinsic.coerceAtLeast(0.1f)
    val text = when {
        precise -> String.format(java.util.Locale.US, "%.1f", relative)
        relative < 0.95f -> String.format(java.util.Locale.US, "%.1f", relative).removePrefix("0")
        abs(relative - relative.roundToInt()) < 0.08f -> relative.roundToInt().toString()
        else -> String.format(java.util.Locale.US, "%.1f", relative)
    }
    return "${text}×"
}

@Composable
fun ModeRow(
    current: CaptureMode,
    canRecordVideo: Boolean,
    enabled: Boolean,
    onSelect: (CaptureMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    var swipeAccum by remember { mutableFloatStateOf(0f) }

    GlassPill(
        modifier = modifier.pointerInput(current, enabled, canRecordVideo) {
            detectHorizontalDragGestures(
                onDragEnd = { swipeAccum = 0f },
                onHorizontalDrag = { _, dragAmount ->
                    if (!enabled) return@detectHorizontalDragGestures
                    swipeAccum += dragAmount
                    if (abs(swipeAccum) > 64f) {
                        val modes = CaptureMode.entries.filter { it != CaptureMode.VIDEO || canRecordVideo }
                        val idx = modes.indexOf(current).coerceAtLeast(0)
                        val nextIdx = (idx + if (swipeAccum < 0) 1 else -1).coerceIn(modes.indices)
                        if (nextIdx != idx) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(modes[nextIdx])
                        }
                        swipeAccum = 0f
                    }
                },
            )
        },
        contentPadding = PaddingValues(horizontal = 5.dp, vertical = 4.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CaptureMode.entries.forEach { mode ->
                val available = enabled && (mode != CaptureMode.VIDEO || canRecordVideo)
                val selected = mode == current
                val bg by animateColorAsState(
                    targetValue = if (selected) Accent else Color.Transparent,
                    animationSpec = Motion.snappy(),
                    label = "modeBg",
                )
                val color = when {
                    selected -> Color(0xFF1A1400)
                    !available -> Color(0x55FFFFFF)
                    else -> Color.White.copy(alpha = 0.88f)
                }
                Text(
                    text = when (mode) {
                        CaptureMode.PHOTO -> "PHOTO"
                        CaptureMode.PORTRAIT -> "PORTRAIT"
                        CaptureMode.VIDEO -> "VIDEO"
                        CaptureMode.TIMELAPSE -> "TIMELAPSE"
                    },
                    color = color,
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    letterSpacing = 1.0.sp,
                    modifier = Modifier
                        .glassClickable(enabled = available) { onSelect(mode) }
                        .clip(Glass.shapePill)
                        .background(bg)
                        .padding(horizontal = 11.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
fun ShutterButton(
    mode: CaptureMode,
    recording: Boolean,
    timelapseActive: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val busy = recording || timelapseActive
    val innerSize by animateDpAsState(
        targetValue = if (busy) 28.dp else 58.dp,
        animationSpec = Motion.snappy(),
        label = "shutterCoreSize",
    )
    val innerRadius by animateDpAsState(
        targetValue = if (busy) 8.dp else 29.dp,
        animationSpec = Motion.snappy(),
        label = "shutterCoreRadius",
    )
    val coreColor by animateColorAsState(
        targetValue = when {
            busy -> RecordingRed
            mode == CaptureMode.VIDEO -> RecordingRed
            else -> Color.White
        },
        animationSpec = Motion.snappy(),
        label = "shutterCoreColor",
    )
    val ringColor = if (enabled) Color.White else Color(0x55FFFFFF)

    Box(
        modifier = modifier
            .size(76.dp)
            .glassClickable(enabled = enabled, pressedScale = 0.90f, onClick = onClick)
            .pureLiquidGlass(
                shape = CircleShape,
                borderTint = ringColor,
                strength = 1.1f,
                elevation = 12.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(innerSize)
                .clip(RoundedCornerShape(innerRadius))
                .background(coreColor),
        )
    }
}

@Composable
fun PauseRecordingButton(
    paused: Boolean,
    uiRotation: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassIconButton(
        icon = if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
        contentDescription = if (paused) "Resume recording" else "Pause recording",
        active = paused,
        uiRotation = uiRotation,
        size = 50.dp,
        onClick = onClick,
        modifier = modifier,
    )
}

@Composable
fun LensFlipButton(
    flipCount: Int,
    uiRotation: Float,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spin by animateFloatAsState(
        targetValue = flipCount * 180f,
        animationSpec = Motion.snappy(),
        label = "lensFlipSpin",
    )
    GlassIconButton(
        icon = Icons.Filled.Cameraswitch,
        contentDescription = "Switch camera",
        uiRotation = uiRotation + spin,
        size = 52.dp,
        enabled = enabled,
        onClick = onClick,
        modifier = modifier,
    )
}

@Composable
fun RecordingPill(millis: Long, paused: Boolean, modifier: Modifier = Modifier) {
    GlassPill(
        tint = RecordingRed.copy(alpha = 0.55f),
        borderTint = RecordingRed,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
        modifier = modifier,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (paused) Accent else Color.White),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (paused) "${formatElapsed(millis)} · PAUSED" else formatElapsed(millis),
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp,
            )
        }
    }
}

fun formatElapsed(millis: Long): String {
    val totalSeconds = millis / 1000
    return "%02d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

@Composable
fun ProPanel(
    state: CameraUiState,
    onIso: (Int) -> Unit,
    onShutter: (Long) -> Unit,
    onFocus: (Float) -> Unit,
    onEv: (Int) -> Unit,
    onWhiteBalance: (WhiteBalanceMode) -> Unit,
    onCommit: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val caps = state.capabilities ?: return
    val isoTiers = remember(caps.isoRange) {
        caps.isoRange?.let { DeviceCapabilityProbe.isoTiers(it) }.orEmpty()
    }
    val shutterSteps = remember(caps.exposureRangeNs) {
        caps.exposureRangeNs?.let { DeviceCapabilityProbe.shutterSteps(it) }.orEmpty()
    }
    val maxDioptres = caps.focusRangeDioptres?.endInclusive ?: 0f

    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        shape = Glass.shapeLarge,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "PRO DECK · ${caps.hardwareTier.label.uppercase()}",
                    color = Accent,
                    fontSize = 10.sp,
                    letterSpacing = 1.5.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "AUTO ALL",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .glassClickable(onClick = onReset)
                        .clip(Glass.shapePill)
                        .background(Color.White.copy(alpha = 0.14f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            Spacer(Modifier.height(6.dp))

            if (isoTiers.isNotEmpty()) {
                val current = state.pro.iso ?: isoTiers[isoTiers.size / 2]
                val index = isoTiers.indexOfClosest(current)
                SliderRow(
                    label = "ISO",
                    valueText = if (state.pro.iso == null) "AUTO" else current.toString(),
                    value = index.toFloat(),
                    range = 0f..(isoTiers.size - 1).toFloat(),
                    steps = (isoTiers.size - 2).coerceAtLeast(0),
                    onChange = { onIso(isoTiers[it.roundToInt().coerceIn(isoTiers.indices)]) },
                    onFinished = onCommit,
                )
            }

            if (shutterSteps.isNotEmpty()) {
                val current = state.pro.exposureNs ?: shutterSteps[shutterSteps.size / 2]
                val index = shutterSteps.indexOfClosest(current)
                SliderRow(
                    label = "Shutter",
                    valueText = if (state.pro.exposureNs == null) "AUTO" else formatShutter(shutterSteps[index]),
                    value = index.toFloat(),
                    range = 0f..(shutterSteps.size - 1).toFloat(),
                    steps = (shutterSteps.size - 2).coerceAtLeast(0),
                    onChange = { onShutter(shutterSteps[it.roundToInt().coerceIn(shutterSteps.indices)]) },
                    onFinished = onCommit,
                )
            }

            if (caps.supportsManualFocus && maxDioptres > 0f) {
                val focus = state.pro.focusDioptres ?: 0f
                SliderRow(
                    label = "Focus",
                    valueText = if (state.pro.focusDioptres == null) "AF" else formatFocus(focus),
                    value = focus,
                    range = 0f..maxDioptres,
                    steps = 0,
                    onChange = onFocus,
                    onFinished = onCommit,
                )
            }

            if (state.evRange.first != state.evRange.last) {
                SliderRow(
                    label = "Exposure ±",
                    valueText = when {
                        state.evIndex > 0 -> "+${state.evIndex}"
                        state.evIndex < 0 -> state.evIndex.toString()
                        else -> "0 EV"
                    },
                    value = state.evIndex.toFloat(),
                    range = state.evRange.first.toFloat()..state.evRange.last.toFloat(),
                    steps = (state.evRange.last - state.evRange.first - 1).coerceAtLeast(0),
                    onChange = { onEv(it.roundToInt()) },
                    onFinished = {},
                )
            }

            if (caps.supportedWhiteBalances.size > 1) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "WHITE BALANCE",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 10.sp,
                    letterSpacing = 1.sp,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    caps.supportedWhiteBalances.forEach { wb ->
                        GlassChip(
                            label = wb.label,
                            selected = state.pro.whiteBalance == wb,
                            onClick = { onWhiteBalance(wb) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Float) -> Unit,
    onFinished: () -> Unit,
) {
    Column(Modifier.padding(vertical = 2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label.uppercase(), color = Color.White.copy(alpha = 0.72f), fontSize = 10.sp, letterSpacing = 1.sp)
            Text(valueText, color = Accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
            onValueChangeFinished = onFinished,
            colors = SliderDefaults.colors(
                thumbColor = Accent,
                activeTrackColor = Accent,
                inactiveTrackColor = Color.White.copy(alpha = 0.22f),
            ),
        )
    }
}

private fun formatShutter(nanos: Long): String = when {
    nanos >= 1_000_000_000L -> String.format(java.util.Locale.US, "%.1fs", nanos / 1_000_000_000.0)
    else -> "1/${(1_000_000_000.0 / nanos).roundToInt()}"
}

private fun formatFocus(dioptres: Float): String =
    if (dioptres <= 0.001f) "∞" else String.format(java.util.Locale.US, "%.2f dpt", dioptres)

private fun <T> List<T>.indexOfClosest(target: T): Int where T : Number {
    var bestIndex = 0
    var bestDelta = Double.MAX_VALUE
    forEachIndexed { index, value ->
        val delta = abs(value.toDouble() - target.toDouble())
        if (delta < bestDelta) {
            bestDelta = delta
            bestIndex = index
        }
    }
    return bestIndex
}

@Composable
fun MessageBar(message: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    GlassPill(
        modifier = modifier.glassClickable(onClick = onDismiss),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp),
    ) {
        Text(message, color = Color.White, fontSize = 12.sp)
    }
}
