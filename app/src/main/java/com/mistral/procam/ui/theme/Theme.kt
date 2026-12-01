package com.mistral.procam.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Single warm accent against near-black glass. One accent keeps a camera UI from looking busy. */
val Accent = Color(0xFFF5C86B)
val AccentDeep = Color(0xFFD9A441)

private val Ink = Color(0xFF08080A)
private val OnInk = Color(0xFFF4F4F6)

private val ProCamColors = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF1D1600),
    secondary = AccentDeep,
    background = Ink,
    onBackground = OnInk,
    surface = Ink,
    onSurface = OnInk,
    surfaceVariant = Color(0xFF17171C),
    onSurfaceVariant = Color(0xFFB8B8C2),
    error = Color(0xFFFF6B6B),
)

/**
 * Tightened tracking and heavier weights carry most of the "premium" feel; the default Material type
 * scale reads as stock Android on camera chrome.
 */
val GlassTextShadow = Shadow(
    color = Color(0x99000000),
    offset = Offset(0f, 1.5f),
    blurRadius = 4f,
)

private val ProCamType = Typography().let { base ->
    Typography(
        displayLarge = base.displayLarge.copy(fontWeight = FontWeight.Light, letterSpacing = (-1).sp, shadow = GlassTextShadow),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp, shadow = GlassTextShadow),
        labelSmall = base.labelSmall.copy(fontWeight = FontWeight.Medium, letterSpacing = 1.6.sp, shadow = GlassTextShadow),
        bodyMedium = base.bodyMedium.copy(letterSpacing = 0.1.sp, shadow = GlassTextShadow),
    )
}

@Composable
fun ProCamTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = ProCamColors, typography = ProCamType, content = content)
}

@Composable fun fullWhite(): Color = Color.White

val RecordingRed = Color(0xFFFF3B30)
val LevelGreen = Color(0xFF5EEAD4)
val ScrimBlack = Color(0xB3000000)

/** Caption used on watermarks and metadata chips. */
val MonoCaption: TextStyle = TextStyle(
    fontWeight = FontWeight.Medium,
    fontSize = 10.sp,
    letterSpacing = 1.4.sp,
)
