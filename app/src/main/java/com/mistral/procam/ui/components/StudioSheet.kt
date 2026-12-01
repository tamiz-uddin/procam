package com.mistral.procam.ui.components

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mistral.procam.camera.CameraExtension
import com.mistral.procam.core.IspProfile
import com.mistral.procam.core.WatermarkStyle
import com.mistral.procam.ui.CameraUiState
import com.mistral.procam.ui.theme.Accent
import com.mistral.procam.ui.theme.Glass
import com.mistral.procam.ui.theme.GlassChip
import com.mistral.procam.ui.theme.GlassSurface
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioSheet(
    state: CameraUiState,
    onDismiss: () -> Unit,
    onIspProfile: (IspProfile) -> Unit,
    onWatermarkStyle: (WatermarkStyle) -> Unit,
    onWatermarkTitle: (String) -> Unit,
    onToggleWatermarkExif: () -> Unit,
    onToggleWatermarkTime: () -> Unit,
    onToggleMirrorFront: () -> Unit,
) {
    val caps = state.capabilities
    val defaultModel = (Build.MODEL ?: "PROCAM").uppercase()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xD80D1017),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
        ) {
            Text(
                text = "WATERMARK STUDIO",
                color = Accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.6.sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = state.watermarkStyle.subtitle,
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(12.dp))

            WatermarkLivePreview(
                style = state.watermarkStyle,
                title = state.watermarkCustomTitle.trim().ifEmpty { defaultModel }.uppercase(),
                showExif = state.watermarkShowExif,
                showTimestamp = state.watermarkShowTimestamp,
            )

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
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

            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = state.watermarkCustomTitle,
                onValueChange = onWatermarkTitle,
                singleLine = true,
                label = { Text("Camera signature", fontSize = 12.sp) },
                placeholder = { Text(defaultModel, color = Color.White.copy(alpha = 0.35f)) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Accent,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedLabelColor = Accent,
                    unfocusedLabelColor = Color.White.copy(alpha = 0.65f),
                ),
                shape = Glass.shapeMedium,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(10.dp))
            StudioToggleRow("Include EXIF telemetry", state.watermarkShowExif, onToggleWatermarkExif)
            StudioToggleRow("Include date & time", state.watermarkShowTimestamp, onToggleWatermarkTime)
            StudioToggleRow("Mirror selfie photos", state.mirrorFrontCamera, onToggleMirrorFront)

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
            Spacer(Modifier.height(16.dp))

            Text(
                text = "COMPUTATIONAL ISP ENGINE",
                color = Accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.6.sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = state.ispProfile.subtitle,
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IspProfile.entries.forEach { profile ->
                    GlassChip(
                        label = profile.label,
                        selected = state.ispProfile == profile,
                        onClick = { onIspProfile(profile) },
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
            Spacer(Modifier.height(16.dp))

            Text(
                text = "LENS & HAL CAPABILITIES",
                color = Accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.6.sp,
            )
            Spacer(Modifier.height(10.dp))

            GlassSurface(
                shape = Glass.shapeMedium,
                contentPadding = PaddingValues(14.dp),
            ) {
                Column(Modifier.fillMaxWidth()) {
                    if (caps == null) {
                        Text(
                            "Reading HAL characteristics…",
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 12.sp,
                        )
                    } else {
                        CapRow("Hardware tier", caps.hardwareTier.label)
                        CapRow("Sensor resolution", caps.sensorMegapixels ?: "Not reported")
                        CapRow(
                            "Optics",
                            buildString {
                                caps.focalLengthsMm.firstOrNull()?.let { append("${it.roundToInt()}mm") }
                                caps.apertures.firstOrNull()?.let {
                                    if (isNotEmpty()) append(" · ")
                                    append(String.format(java.util.Locale.US, "f/%.1f", it))
                                }
                                if (isEmpty()) append("Not reported")
                            },
                        )
                        CapRow(
                            "Zoom range",
                            String.format(
                                java.util.Locale.US,
                                "%.1f× – %.0f×",
                                caps.minZoomRatio,
                                caps.maxZoomRatio,
                            ),
                        )
                        CapRow(
                            "Video qualities",
                            caps.supportedVideoQualities.joinToString(" · ") { it.badge },
                        )
                        CapRow("Manual sensor", if (caps.supportsManualSensor) "Supported" else "Auto only")
                        CapRow(
                            "ISO bounds",
                            caps.isoRange?.let { "${it.first} – ${it.last}" } ?: "Not reported",
                        )
                        CapRow(
                            "Shutter bounds",
                            caps.exposureRangeNs?.let {
                                "${formatNs(it.first)} – ${formatNs(it.last)}"
                            } ?: "Not reported",
                        )
                        CapRow(
                            "RAW / DNG sensor",
                            if (caps.supportsRaw) "Advertised" else "No",
                        )
                        CapRow(
                            "OEM extensions",
                            caps.availableExtensions
                                .mapNotNull { CameraExtension.fromMode(it)?.label }
                                .distinct()
                                .joinToString()
                                .ifEmpty { "None published" },
                        )
                        if (state.opticalLenses.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "DISCOVERED OPTICAL LENSES",
                                color = Accent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.3.sp,
                            )
                            Spacer(Modifier.height(4.dp))
                            state.opticalLenses.forEach { lens ->
                                val ap = lens.aperture?.let {
                                    String.format(java.util.Locale.US, " f/%.1f", it)
                                }.orEmpty()
                                val mode = if (lens.isStandaloneBindable) "Standalone ID" else "Logical Sub-ID"
                                CapRow(
                                    "${lens.roleLabel} (${lens.cameraId})",
                                    "${lens.focalLength35mm}mm$ap · $mode",
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WatermarkLivePreview(
    style: WatermarkStyle,
    title: String,
    showExif: Boolean,
    showTimestamp: Boolean,
) {
    val sampleExif = if (showExif) "24mm  f/1.8  1/250s  ISO 100" else ""
    val sampleTime = if (showTimestamp) "2026.12.01  22:55" else ""

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(Glass.shapeMedium)
            .border(1.dp, Color.White.copy(alpha = 0.22f), Glass.shapeMedium),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color(0xFF1A2A44),
                            Color(0xFF4A3758),
                            Color(0xFFB5674D),
                            Color(0xFFE3A869),
                        )
                    )
                ),
        ) {
            if (style == WatermarkStyle.GLASS_BADGE) {
                GlassSurface(
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp),
                ) {
                    Column {
                        Box(
                            Modifier
                                .width(22.dp)
                                .height(2.dp)
                                .clip(CircleShape)
                                .background(Accent),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(title, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        if (sampleExif.isNotEmpty()) {
                            Text(sampleExif, color = Color.White.copy(alpha = 0.85f), fontSize = 9.sp)
                        }
                        if (sampleTime.isNotEmpty()) {
                            Text(sampleTime, color = Color.White.copy(alpha = 0.6f), fontSize = 8.sp)
                        }
                    }
                }
            } else if (style == WatermarkStyle.FILM_STAMP) {
                Column(
                    horizontalAlignment = Alignment.End,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp),
                ) {
                    Text(
                        text = title,
                        color = Accent,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                    )
                    if (sampleExif.isNotEmpty()) {
                        Text(
                            text = sampleExif,
                            color = Color(0xFFFFF5E0),
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                    if (sampleTime.isNotEmpty()) {
                        Text(
                            text = sampleTime,
                            color = Color(0xFFFFF5E0).copy(alpha = 0.78f),
                            fontSize = 8.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
        }

        if (style == WatermarkStyle.GALLERY_DARK || style == WatermarkStyle.GALLERY_LIGHT) {
            val dark = style == WatermarkStyle.GALLERY_DARK
            val bg = if (dark) Color(0xFF0C0C0F) else Color(0xFFFAF9F5)
            val fg = if (dark) Color(0xFFF5F5F7) else Color(0xFF121216)
            val fgMuted = fg.copy(alpha = 0.65f)
            val accent = if (dark) Accent else Color(0xFFD42E2E)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(bg)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ApertureEmblemPreview(accent = accent, ring = fg)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = title,
                            color = fg,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.1.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "OPTICAL MASTER",
                            color = fgMuted,
                            fontSize = 8.sp,
                            letterSpacing = 1.4.sp,
                        )
                    }
                }
                if (sampleExif.isNotEmpty() || sampleTime.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .width(1.dp)
                                .height(22.dp)
                                .background(fg.copy(alpha = 0.22f)),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            if (sampleExif.isNotEmpty()) {
                                Text(
                                    text = sampleExif,
                                    color = fg,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            if (sampleTime.isNotEmpty()) {
                                Text(
                                    text = sampleTime,
                                    color = fgMuted,
                                    fontSize = 8.sp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ApertureEmblemPreview(accent: Color, ring: Color) {
    Canvas(Modifier.size(22.dp)) {
        val r = size.minDimension / 2f
        val cx = size.width / 2f
        val cy = size.height / 2f
        drawCircle(ring, radius = r, style = Stroke(width = 1.6.dp.toPx()))
        for (i in 0 until 6) {
            val a1 = Math.toRadians(i * 60.0)
            val a2 = Math.toRadians(i * 60.0 + 48.0)
            drawLine(
                color = accent,
                start = Offset(cx + (r * 0.42f * cos(a1)).toFloat(), cy + (r * 0.42f * sin(a1)).toFloat()),
                end = Offset(cx + (r * 0.85f * cos(a2)).toFloat(), cy + (r * 0.85f * sin(a2)).toFloat()),
                strokeWidth = 1.1.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
        drawCircle(accent, radius = r * 0.22f)
    }
}

@Composable
private fun StudioToggleRow(label: String, checked: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Color.White, fontSize = 13.sp)
        Switch(checked = checked, onCheckedChange = { onToggle() })
    }
}

@Composable
private fun CapRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
        Text(value, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

private fun formatNs(nanos: Long): String = when {
    nanos >= 1_000_000_000L -> String.format(java.util.Locale.US, "%.1fs", nanos / 1_000_000_000.0)
    else -> "1/${(1_000_000_000.0 / nanos).roundToInt()}s"
}
