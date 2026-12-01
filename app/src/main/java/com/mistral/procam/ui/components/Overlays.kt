package com.mistral.procam.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mistral.procam.camera.GridMode
import com.mistral.procam.core.AspectRatio
import com.mistral.procam.core.CreativeEffect
import com.mistral.procam.core.HistogramStats
import com.mistral.procam.core.LevelSensor
import com.mistral.procam.core.PortraitEffect
import com.mistral.procam.ui.theme.Accent
import com.mistral.procam.ui.theme.Glass
import com.mistral.procam.ui.theme.GlassPill
import com.mistral.procam.ui.theme.GlassSurface
import com.mistral.procam.ui.theme.LevelGreen
import com.mistral.procam.ui.theme.Motion
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val GridStroke = Color(0x55FFFFFF)

@Composable
fun GridOverlay(mode: GridMode, modifier: Modifier = Modifier) {
    if (mode == GridMode.OFF) return
    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val stroke = 1.dp.toPx()

        when (mode) {
            GridMode.THIRDS -> {
                listOf(1f / 3f, 2f / 3f).forEach { fraction ->
                    drawLine(GridStroke, Offset(w * fraction, 0f), Offset(w * fraction, h), stroke)
                    drawLine(GridStroke, Offset(0f, h * fraction), Offset(w, h * fraction), stroke)
                }
            }

            GridMode.GOLDEN -> {
                listOf(0.382f, 0.618f).forEach { fraction ->
                    drawLine(GridStroke, Offset(w * fraction, 0f), Offset(w * fraction, h), stroke)
                    drawLine(GridStroke, Offset(0f, h * fraction), Offset(w, h * fraction), stroke)
                }
                drawLine(GridStroke, Offset(w * 0.382f, 0f), Offset(0f, h * 0.618f), stroke)
                drawLine(GridStroke, Offset(w * 0.618f, 0f), Offset(w, h * 0.618f), stroke)
                drawLine(GridStroke, Offset(w * 0.382f, h), Offset(0f, h * 0.382f), stroke)
                drawLine(GridStroke, Offset(w * 0.618f, h), Offset(w, h * 0.382f), stroke)
            }

            GridMode.SQUARE -> {
                val side = minOf(w, h) * 0.80f
                val left = (w - side) / 2f
                val top = (h - side) / 2f
                drawRect(
                    color = GridStroke,
                    topLeft = Offset(left, top),
                    size = Size(side, side),
                    style = Stroke(width = stroke),
                )
            }

            GridMode.CROSSHAIR -> {
                val cx = w / 2f
                val cy = h / 2f
                val arm = 18.dp.toPx()
                drawLine(GridStroke, Offset(cx - arm, cy), Offset(cx + arm, cy), stroke * 1.4f, StrokeCap.Round)
                drawLine(GridStroke, Offset(cx, cy - arm), Offset(cx, cy + arm), stroke * 1.4f, StrokeCap.Round)
                drawCircle(
                    color = GridStroke,
                    radius = 28.dp.toPx(),
                    center = Offset(cx, cy),
                    style = Stroke(width = stroke),
                )
            }

            GridMode.OFF -> Unit
        }
    }
}

/**
 * Smoothly animated translucent letterbox matte framing 4:3, 16:9, 1:1, 2.39:1 Cinema, or FULL.
 */
@Composable
fun AspectRatioMatteOverlay(aspectRatio: AspectRatio, modifier: Modifier = Modifier) {
    val targetRatio = aspectRatio.widthToHeightPortrait
    val activeAlpha by animateFloatAsState(
        targetValue = if (targetRatio == null) 0f else 1f,
        animationSpec = Motion.gentle(),
        label = "matteAlpha",
    )
    if (activeAlpha <= 0.01f && targetRatio == null) return

    val animatedRatio by animateFloatAsState(
        targetValue = targetRatio ?: 0.5625f,
        animationSpec = Motion.gentle(),
        label = "matteRatio",
    )

    Canvas(modifier.fillMaxSize()) {
        if (targetRatio == null) return@Canvas
        val w = size.width
        val h = size.height
        val effectiveRatio = if (w > h) 1f / animatedRatio else animatedRatio
        val currentRatio = w / h
        val matteColor = Color.Black.copy(alpha = 0.62f * activeAlpha)

        if (currentRatio > effectiveRatio) {
            val frameW = h * effectiveRatio
            val sideBar = ((w - frameW) / 2f).coerceAtLeast(0f)
            if (sideBar > 1f) {
                drawRect(matteColor, Offset.Zero, Size(sideBar, h))
                drawRect(matteColor, Offset(w - sideBar, 0f), Size(sideBar, h))
            }
        } else {
            val frameH = w / effectiveRatio
            val topBar = ((h - frameH) / 2f).coerceAtLeast(0f)
            if (topBar > 1f) {
                drawRect(matteColor, Offset.Zero, Size(w, topBar))
                drawRect(matteColor, Offset(0f, h - topBar), Size(w, topBar))
            }
        }
    }
}

/**
 * Horizon spirit level with haptic latch when crossing into ±1.0°.
 */
@Composable
fun LevelIndicator(
    rollDegrees: Float,
    available: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!available) return
    val haptic = LocalHapticFeedback.current
    val animatedRoll by animateFloatAsState(
        targetValue = rollDegrees,
        animationSpec = Motion.responsive(),
        label = "roll",
    )
    val level = LevelSensor.isLevel(rollDegrees)
    var wasLevel by remember { mutableStateOf(level) }
    LaunchedEffect(level) {
        if (level && !wasLevel) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        wasLevel = level
    }

    val color = if (level) LevelGreen else Color.White.copy(alpha = 0.78f)

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.width(230.dp).height(44.dp)) {
            val centerX = size.width / 2f
            val centerY = size.height / 2f
            val halfBar = size.width * 0.43f
            val gap = size.width * 0.08f

            val angleRad = Math.toRadians(animatedRoll.toDouble())
            fun pointAlong(offset: Float): Offset = Offset(
                centerX + offset * cos(angleRad).toFloat(),
                centerY + offset * sin(angleRad).toFloat(),
            )

            drawLine(
                color = color,
                start = pointAlong(-halfBar),
                end = pointAlong(-gap),
                strokeWidth = if (level) 2.5.dp.toPx() else 1.8.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawLine(
                color = color,
                start = pointAlong(gap),
                end = pointAlong(halfBar),
                strokeWidth = if (level) 2.5.dp.toPx() else 1.8.dp.toPx(),
                cap = StrokeCap.Round,
            )

            drawLine(
                color = color,
                start = Offset(centerX, centerY - 6.dp.toPx()),
                end = Offset(centerX, centerY + 6.dp.toPx()),
                strokeWidth = if (level) 2.8.dp.toPx() else 1.5.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
        if (level) {
            Text(
                text = "0°",
                color = LevelGreen,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.offset(y = (-18).dp),
            )
        }
    }
}

/**
 * Floating Liquid Glass live luminance histogram with bezier curve and shadow/highlight clipping %.
 */
@Composable
fun GlassHistogramCard(
    stats: HistogramStats,
    uiRotation: Float,
    modifier: Modifier = Modifier,
) {
    if (stats.bins.isEmpty()) return
    GlassSurface(
        modifier = modifier.graphicsLayer { rotationZ = uiRotation },
        shape = Glass.shapeMedium,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Column(Modifier.width(136.dp)) {
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(46.dp),
            ) {
                val values = stats.bins
                if (values.size < 2) return@Canvas
                val stepX = size.width / (values.size - 1)
                val linePath = Path()
                val fillPath = Path()

                values.forEachIndexed { idx, v ->
                    val x = idx * stepX
                    val y = size.height - (v.coerceIn(0f, 1f) * size.height)
                    if (idx == 0) {
                        linePath.moveTo(x, y)
                        fillPath.moveTo(x, size.height)
                        fillPath.lineTo(x, y)
                    } else {
                        val prevX = (idx - 1) * stepX
                        val prevY = size.height - (values[idx - 1].coerceIn(0f, 1f) * size.height)
                        val midX = (prevX + x) / 2f
                        linePath.cubicTo(midX, prevY, midX, y, x, y)
                        fillPath.cubicTo(midX, prevY, midX, y, x, y)
                    }
                }
                fillPath.lineTo(size.width, size.height)
                fillPath.close()

                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.45f),
                        1f to Color.White.copy(alpha = 0.05f),
                    ),
                )
                drawPath(
                    path = linePath,
                    color = Color.White.copy(alpha = 0.9f),
                    style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round),
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "SHD ${stats.shadowClipPct.roundToInt()}%",
                    color = if (stats.shadowClipPct > 8f) Accent else Color.White.copy(alpha = 0.65f),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "HLT ${stats.highlightClipPct.roundToInt()}%",
                    color = if (stats.highlightClipPct > 8f) Accent else Color.White.copy(alpha = 0.65f),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

/**
 * Tap-to-focus bracket reticle with vertical Exposure Sun EV scrubber beside it.
 */
@Composable
fun FocusReticleOverlay(
    offset: Offset,
    locked: Boolean,
    evIndex: Int,
    evRange: IntRange,
    onEvChange: (Int) -> Unit,
    onDragStateChanged: (Boolean) -> Unit,
) {
    val scale = remember { Animatable(1.38f) }
    LaunchedEffect(offset) {
        scale.snapTo(1.38f)
        scale.animateTo(1f, animationSpec = Motion.snappy())
    }

    val boxSize = 74.dp
    val halfPx = with(LocalDensity.current) { (boxSize / 2).toPx() }
    val reticleColor = if (locked) Accent else Color.White.copy(alpha = 0.92f)
    var dragAccum by remember(offset) { mutableFloatStateOf(0f) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.offset {
            IntOffset(
                (offset.x - halfPx).roundToInt(),
                (offset.y - halfPx).roundToInt(),
            )
        },
    ) {
        Box(
            modifier = Modifier
                .size(boxSize)
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val len = 14.dp.toPx()
                val stroke = if (locked) 2.2.dp.toPx() else 1.7.dp.toPx()
                val w = size.width
                val h = size.height

                // Four precision corner brackets
                drawLine(reticleColor, Offset(0f, 0f), Offset(len, 0f), stroke, StrokeCap.Round)
                drawLine(reticleColor, Offset(0f, 0f), Offset(0f, len), stroke, StrokeCap.Round)

                drawLine(reticleColor, Offset(w - len, 0f), Offset(w, 0f), stroke, StrokeCap.Round)
                drawLine(reticleColor, Offset(w, 0f), Offset(w, len), stroke, StrokeCap.Round)

                drawLine(reticleColor, Offset(0f, h - len), Offset(0f, h), stroke, StrokeCap.Round)
                drawLine(reticleColor, Offset(0f, h), Offset(len, h), stroke, StrokeCap.Round)

                drawLine(reticleColor, Offset(w - len, h), Offset(w, h), stroke, StrokeCap.Round)
                drawLine(reticleColor, Offset(w, h - len), Offset(w, h), stroke, StrokeCap.Round)

                drawCircle(reticleColor.copy(alpha = 0.6f), radius = 2.5.dp.toPx(), center = Offset(w / 2f, h / 2f))
            }
            if (locked) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = "AE/AF Locked",
                    tint = Accent,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(12.dp),
                )
            }
        }

        if (evRange.first != evRange.last) {
            Spacer(Modifier.width(8.dp))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .height(92.dp)
                    .width(34.dp)
                    .pointerInput(offset, evRange) {
                        detectVerticalDragGestures(
                            onDragStart = { onDragStateChanged(true) },
                            onDragEnd = { onDragStateChanged(false) },
                            onDragCancel = { onDragStateChanged(false) },
                            onVerticalDrag = { _, dragAmount ->
                                dragAccum -= dragAmount
                                val stepPx = 24f
                                if (kotlin.math.abs(dragAccum) >= stepPx) {
                                    val deltaSteps = (dragAccum / stepPx).toInt()
                                    dragAccum -= deltaSteps * stepPx
                                    onEvChange((evIndex + deltaSteps).coerceIn(evRange.first, evRange.last))
                                }
                            },
                        )
                    },
                verticalArrangement = Arrangement.Center,
            ) {
                val fraction = (evIndex - evRange.first).toFloat() /
                    (evRange.last - evRange.first).coerceAtLeast(1)
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(66.dp)
                        .background(reticleColor.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.WbSunny,
                        contentDescription = "Exposure compensation",
                        tint = Accent,
                        modifier = Modifier
                            .offset(y = (0.5f - fraction) * 52.dp)
                            .size(16.dp),
                    )
                }
            }
        }
    }
}

private operator fun Float.times(dp: androidx.compose.ui.unit.Dp): androidx.compose.ui.unit.Dp =
    (this * dp.value).dp

@Composable
fun ShutterFlashOverlay(flashTick: Int, modifier: Modifier = Modifier) {
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(flashTick) {
        if (flashTick > 0) {
            alpha.snapTo(0.75f)
            alpha.animateTo(0f, animationSpec = tween(160))
        }
    }
    if (alpha.value > 0.01f) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.White.copy(alpha = alpha.value)),
        )
    }
}

@Composable
fun CountdownOverlay(secondsRemaining: Int?, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = secondsRemaining != null,
        enter = fadeIn(tween(150)) + scaleIn(initialScale = 1.4f, animationSpec = Motion.snappy()),
        exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.8f),
        modifier = modifier,
    ) {
        GlassPill(
            contentPadding = PaddingValues(horizontal = 36.dp, vertical = 18.dp),
        ) {
            Text(
                text = secondsRemaining?.toString().orEmpty(),
                color = MaterialTheme.colorScheme.primary,
                fontSize = 72.sp,
                fontWeight = FontWeight.Light,
            )
        }
    }
}

/**
 * Live viewfinder depth-of-field & studio lighting preview for Portrait mode.
 */
@Composable
fun PortraitLivePreviewOverlay(
    visible: Boolean,
    fStop: Float,
    effect: PortraitEffect,
    focusNormX: Float,
    focusNormY: Float,
    modifier: Modifier = Modifier,
) {
    if (!visible) return
    val outerAlpha = when (effect) {
        PortraitEffect.STAGE_LIGHT, PortraitEffect.STAGE_MONO -> 0.84f
        PortraitEffect.CONTOUR_LIGHT -> 0.44f
        PortraitEffect.CINE_HALO -> 0.24f
        else -> (0.28f * (4f / fStop.coerceIn(1.4f, 8f))).coerceIn(0.06f, 0.34f)
    }
    val outerColor = if (effect == PortraitEffect.CINE_HALO) {
        Color(0xFF2B1C08).copy(alpha = outerAlpha)
    } else {
        Color.Black.copy(alpha = outerAlpha)
    }
    val animatedAlpha by animateFloatAsState(
        targetValue = outerAlpha,
        animationSpec = Motion.gentle(),
        label = "portraitFalloff",
    )

    Canvas(modifier.fillMaxSize()) {
        val cx = size.width * focusNormX
        val cy = size.height * focusNormY
        val radius = maxOf(size.width, size.height) * 0.62f
        drawRect(
            brush = Brush.radialGradient(
                0.0f to Color.Transparent,
                0.32f to Color.Transparent,
                0.68f to outerColor.copy(alpha = animatedAlpha * 0.55f),
                1.0f to outerColor.copy(alpha = animatedAlpha),
                center = Offset(cx, cy),
                radius = radius,
            ),
        )
    }
}

/**
 * Subtle live preview for Vignette / Halation / Pro-Mist creative optical effects.
 */
@Composable
fun CreativeEffectLiveOverlay(effect: CreativeEffect, modifier: Modifier = Modifier) {
    if (effect == CreativeEffect.NONE || effect == CreativeEffect.FILM_GRAIN) return
    Canvas(modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val radius = maxOf(size.width, size.height) * 0.72f
        when (effect) {
            CreativeEffect.VIGNETTE -> {
                drawRect(
                    brush = Brush.radialGradient(
                        0.45f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.46f),
                        center = Offset(cx, cy),
                        radius = radius,
                    ),
                )
            }
            CreativeEffect.HALATION -> {
                drawRect(
                    brush = Brush.radialGradient(
                        0.3f to Color(0x18FF7038),
                        1.0f to Color.Transparent,
                        center = Offset(cx, cy * 0.6f),
                        radius = radius,
                    ),
                )
            }
            CreativeEffect.PRO_MIST -> {
                drawRect(Color(0x10FFF8F0))
            }
            else -> Unit
        }
    }
}
