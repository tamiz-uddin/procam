package com.mistral.procam.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * Motion vocabulary. Named springs instead of ad-hoc curves, so every surface in the app
 * decelerates the same way.
 */
object Motion {
    fun <T> gentle() = spring<T>(dampingRatio = 0.9f, stiffness = Spring.StiffnessLow)
    fun <T> responsive() = spring<T>(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)
    fun <T> snappy() = spring<T>(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium)
    fun <T> tactile() = spring<T>(dampingRatio = 0.45f, stiffness = Spring.StiffnessHigh)

    const val PANEL_MS = 380
    const val FAST_MS = 180
}

/**
 * macOS Golden Gate 27 Pure Liquid Glass tokens.
 *
 * Rather than opaque black plastic scrims, glass surfaces sample the live blurred camera
 * backdrop with a 6% inward optical lens refraction, overlaid by convex droplet sheen and
 * prismatic double-Fresnel specular rims.
 */
object Glass {
    val shapeLarge: Shape = RoundedCornerShape(26.dp)
    val shapeMedium: Shape = RoundedCornerShape(18.dp)
    val shapePill: Shape = RoundedCornerShape(percent = 50)

    /** Light crystal veil (~12% opacity) — keeps glass transparent while preserving white text legibility. */
    val scrim = Color(0x1F06080E)

    fun fill(tint: Color = Color.Transparent, strength: Float = 1f): Brush = Brush.verticalGradient(
        0f to Color.White.copy(alpha = 0.28f * strength).compositeOver(tint),
        0.38f to Color.White.copy(alpha = 0.05f * strength).compositeOver(tint),
        0.76f to Color.Black.copy(alpha = 0.06f * strength).compositeOver(tint),
        1f to Color.White.copy(alpha = 0.16f * strength).compositeOver(tint),
    )

    /** Prismatic double-Fresnel diagonal rim: bright top-left catchlight, icy cyan + warm champagne dispersion. */
    fun edge(strength: Float = 1f, highlightTint: Color = Color.White): Brush = Brush.linearGradient(
        0f to highlightTint.copy(alpha = 0.88f * strength),
        0.35f to Color(0xFFBAE6FD).copy(alpha = 0.34f * strength),
        0.68f to Color(0xFFFDE68A).copy(alpha = 0.28f * strength),
        1f to highlightTint.copy(alpha = 0.52f * strength),
    )

    fun specular(): Brush = Brush.horizontalGradient(
        0f to Color.Transparent,
        0.5f to Color.White.copy(alpha = 0.72f),
        1f to Color.Transparent,
        tileMode = TileMode.Clamp,
    )
}

private fun Color.compositeOver(base: Color): Color {
    val a = alpha + base.alpha * (1f - alpha)
    if (a <= 0f) return Color.Transparent
    val r = (red * alpha + base.red * base.alpha * (1f - alpha)) / a
    val g = (green * alpha + base.green * base.alpha * (1f - alpha)) / a
    val b = (blue * alpha + base.blue * base.alpha * (1f - alpha)) / a
    return Color(r, g, b, a)
}

fun Modifier.glassClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.91f,
    onClick: () -> Unit,
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = Motion.tactile(),
        label = "glassPressScale",
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = onClick,
        )
}

/**
 * Pure optical Liquid Glass surface: refracts the live blurred camera backdrop at this widget's
 * screen coordinates, applies convex droplet sheen, and wraps with a prismatic Fresnel rim.
 */
fun Modifier.pureLiquidGlass(
    shape: Shape = Glass.shapeLarge,
    tint: Color = Color.Transparent,
    borderTint: Color = Color.White,
    strength: Float = 1f,
    elevation: Dp = 14.dp,
): Modifier = composed {
    val backdrop = LocalGlassBackdrop.current
    var boundsInRoot by remember { mutableStateOf(Rect.Zero) }

    this
        .onGloballyPositioned { coords ->
            boundsInRoot = coords.boundsInRoot()
        }
        .shadow(
            elevation = elevation,
            shape = shape,
            clip = false,
            ambientColor = Color(0x55000000),
            spotColor = Color(0x66000000),
        )
        .clip(shape)
        .drawBehind {
            @Suppress("UNUSED_VARIABLE")
            val tick = backdrop.frameTick
            val img = backdrop.frameBitmap
            val root = backdrop.rootSize

            if (img != null && root.width > 0 && root.height > 0 && !boundsInRoot.isEmpty) {
                val scaleX = img.width.toFloat() / root.width.toFloat()
                val scaleY = img.height.toFloat() / root.height.toFloat()

                val rawLeft = boundsInRoot.left * scaleX
                val rawTop = boundsInRoot.top * scaleY
                val rawW = (boundsInRoot.width * scaleX).coerceAtLeast(2f)
                val rawH = (boundsInRoot.height * scaleY).coerceAtLeast(2f)

                // 6% inward lens magnification inset for convex optical refraction feel
                val insetX = rawW * 0.06f
                val insetY = rawH * 0.06f

                val srcX = (rawLeft + insetX).roundToInt().coerceIn(0, img.width - 1)
                val srcY = (rawTop + insetY).roundToInt().coerceIn(0, img.height - 1)
                val srcW = (rawW - insetX * 2f).roundToInt().coerceIn(1, img.width - srcX)
                val srcH = (rawH - insetY * 2f).roundToInt().coerceIn(1, img.height - srcY)

                drawImage(
                    image = img,
                    srcOffset = IntOffset(srcX, srcY),
                    srcSize = IntSize(srcW, srcH),
                    dstOffset = IntOffset.Zero,
                    dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)),
                )
            } else {
                drawRect(Color(0x38181C26))
            }

            drawRect(Glass.scrim)
            drawRect(Glass.fill(tint, strength))
            // Curved top specular meniscus drawn directly in canvas so GlassPill wraps content tightly
            val inset = minOf(size.width * 0.14f, 16.dp.toPx())
            if (size.width > inset * 2f) {
                drawLine(
                    brush = Glass.specular(),
                    start = Offset(inset, 1.dp.toPx()),
                    end = Offset(size.width - inset, 1.dp.toPx()),
                    strokeWidth = 1.2.dp.toPx(),
                )
            }
        }
        .border(width = 1.15.dp, brush = Glass.edge(strength, borderTint), shape = shape)
}

@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = Glass.shapeLarge,
    tint: Color = Color.Transparent,
    borderTint: Color = Color.White,
    strength: Float = 1f,
    elevation: Dp = 14.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .pureLiquidGlass(
                shape = shape,
                tint = tint,
                borderTint = borderTint,
                strength = strength,
                elevation = elevation,
            )
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
fun GlassBar(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    GlassSurface(
        modifier = modifier,
        shape = Glass.shapeLarge,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        content = content,
    )
}

@Composable
fun GlassPill(
    modifier: Modifier = Modifier,
    tint: Color = Color.Transparent,
    borderTint: Color = Color.White,
    strength: Float = 1f,
    contentPadding: PaddingValues = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    GlassSurface(
        modifier = modifier,
        shape = Glass.shapePill,
        tint = tint,
        borderTint = borderTint,
        strength = strength,
        elevation = 10.dp,
        contentPadding = contentPadding,
        content = content,
    )
}

@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    badgeText: String? = null,
    uiRotation: Float = 0f,
    size: Dp = 42.dp,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val tint by animateColorAsState(
        targetValue = when {
            !enabled -> Color.White.copy(alpha = 0.35f)
            active -> MaterialTheme.colorScheme.primary
            else -> Color.White
        },
        animationSpec = Motion.snappy(),
        label = "glassIconTint",
    )
    val bgTint by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.Transparent,
        animationSpec = Motion.snappy(),
        label = "glassIconBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.85f) else Color.White,
        animationSpec = Motion.snappy(),
        label = "glassIconBorder",
    )

    Box(
        modifier = modifier
            .size(size)
            .glassClickable(enabled = enabled, onClick = onClick)
            .pureLiquidGlass(
                shape = CircleShape,
                tint = bgTint,
                borderTint = borderColor,
                strength = 1f,
                elevation = 8.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (badgeText != null) {
            Text(
                text = badgeText,
                color = tint,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp,
                style = TextStyle(shadow = GlassTextShadow),
                modifier = Modifier.graphicsLayer { rotationZ = uiRotation },
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer { rotationZ = uiRotation },
            )
        }
    }
}

@Composable
fun GlassChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) accentColor else Color.White.copy(alpha = 0.14f),
        animationSpec = Motion.snappy(),
        label = "glassChipBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) Color(0xFF141000) else Color.White,
        animationSpec = Motion.snappy(),
        label = "glassChipFg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) accentColor else Color.White.copy(alpha = 0.40f),
        animationSpec = Motion.snappy(),
        label = "glassChipBorder",
    )
    Text(
        text = label,
        color = fg,
        fontSize = 12.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        style = if (selected) TextStyle.Default else TextStyle(shadow = GlassTextShadow),
        modifier = modifier
            .glassClickable(onClick = onClick)
            .clip(Glass.shapePill)
            .background(bg)
            .border(1.dp, borderColor, Glass.shapePill)
            .padding(horizontal = 13.dp, vertical = 7.dp),
    )
}
