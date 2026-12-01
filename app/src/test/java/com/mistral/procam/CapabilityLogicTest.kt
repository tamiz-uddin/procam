package com.mistral.procam

import com.mistral.procam.core.AdvancedImageProcessor
import com.mistral.procam.core.AspectRatio
import com.mistral.procam.core.DeviceCapabilityProbe
import com.mistral.procam.core.FilmLook
import com.mistral.procam.core.HardwareTier
import com.mistral.procam.core.ImageFinisher
import com.mistral.procam.core.IspProfile
import com.mistral.procam.core.LevelSensor
import com.mistral.procam.core.LumaAnalyzer
import com.mistral.procam.core.OpticalLensInfo
import com.mistral.procam.core.PortraitProcessor
import com.mistral.procam.ui.theme.blurAndSaturateInPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

/**
 * Covers the pure logic that decides what the UI is allowed to offer. These are the calculations that
 * stand in for a hardcoded device compatibility table, so a wrong boundary here silently produces
 * controls that a phone cannot honour.
 */
class CapabilityLogicTest {

    // ------------------------------------------------------------ hardware tier

    @Test
    fun `per frame control only on full and level3`() {
        assertTrue(HardwareTier.FULL.supportsPerFrameControl)
        assertTrue(HardwareTier.LEVEL_3.supportsPerFrameControl)
        assertFalse(HardwareTier.LIMITED.supportsPerFrameControl)
        assertFalse(HardwareTier.LEGACY.supportsPerFrameControl)
        assertFalse(HardwareTier.UNKNOWN.supportsPerFrameControl)
    }

    @Test
    fun `unrecognised hardware level degrades to unknown rather than throwing`() {
        assertEquals(HardwareTier.UNKNOWN, HardwareTier.from(null))
        assertEquals(HardwareTier.UNKNOWN, HardwareTier.from(-1))
        assertEquals(HardwareTier.UNKNOWN, HardwareTier.from(99))
    }

    // ------------------------------------------------------------------ ISO

    @Test
    fun `iso tiers are restricted to the advertised range`() {
        val tiers = DeviceCapabilityProbe.isoTiers(100..3200)
        assertTrue("every tier must be inside the sensor range", tiers.all { it in 100..3200 })
        assertTrue("expected several standard stops", tiers.size > 5)
        assertEquals("range bounds must be respected", tiers.sorted(), tiers)
    }

    @Test
    fun `iso tiers fall back to range bounds when no standard stop fits`() {
        // A sensor advertising a single unusual sensitivity must still yield a usable slider.
        val tiers = DeviceCapabilityProbe.isoTiers(37..41)
        assertEquals(listOf(37, 41), tiers)
    }

    // -------------------------------------------------------------- shutter

    @Test
    fun `shutter steps stay inside the advertised exposure range and ascend`() {
        val range = 1_000_000L..1_000_000_000L // 1 ms .. 1 s
        val steps = DeviceCapabilityProbe.shutterSteps(range)
        assertTrue("no step may exceed the sensor maximum", steps.all { it in range })
        assertEquals("steps must be ordered for the slider", steps.sorted(), steps)
        assertEquals("steps must be deduplicated", steps.distinct(), steps)
    }

    @Test
    fun `long exposures are only offered when the sensor advertises them`() {
        val shortRange = 1_000_000L..100_000_000L // max 100 ms
        assertTrue(DeviceCapabilityProbe.shutterSteps(shortRange).none { it > 100_000_000L })

        val longRange = 1_000_000L..30_000_000_000L // 30 s, LEVEL_3 territory
        assertEquals(30_000_000_000L, DeviceCapabilityProbe.shutterSteps(longRange).last())
    }

    // ------------------------------------------------------------- histogram

    @Test
    fun `histogram normalisation scales the tallest bin to one`() {
        val normalised = LumaAnalyzer.normalise(intArrayOf(0, 5, 10, 2))
        assertEquals(0f, normalised[0], 0.0001f)
        assertEquals(1f, normalised[2], 0.0001f)
        assertEquals(0.5f, normalised[1], 0.0001f)
        assertEquals(0.2f, normalised[3], 0.0001f)
    }

    @Test
    fun `an empty histogram normalises to zeros instead of dividing by zero`() {
        val normalised = LumaAnalyzer.normalise(IntArray(16))
        assertEquals(16, normalised.size)
        assertTrue("no bin may be NaN when the frame is empty", normalised.all { it == 0f })
    }

    // ----------------------------------------------------------------- level

    @Test
    fun `level latches only inside the tolerance window`() {
        assertTrue(LevelSensor.isLevel(0f))
        assertTrue(LevelSensor.isLevel(0.9f))
        assertTrue(LevelSensor.isLevel(-0.9f))
        assertFalse(LevelSensor.isLevel(1.5f))
        assertFalse(LevelSensor.isLevel(-12f))
    }

    // --------------------------------------------------------- zoom presets

    @Test
    fun `zoom presets include ultrawide when minZoom is below intrinsic`() {
        val presets = DeviceCapabilityProbe.buildZoomPresets(
            minZoom = 0.5f,
            intrinsicZoom = 1f,
            maxZoom = 10f,
        )
        assertEquals(listOf(0.5f, 1f, 2f, 5f, 10f), presets)
    }

    @Test
    fun `zoom presets omit ultrawide and cap telephoto at maxZoom`() {
        val presets = DeviceCapabilityProbe.buildZoomPresets(
            minZoom = 1f,
            intrinsicZoom = 1f,
            maxZoom = 3.5f,
        )
        assertEquals(listOf(1f, 2f, 3f), presets)
    }

    // --------------------------------------------------- orientation & wrap

    @Test
    fun `cardinal orientation applies hysteresis near 45 degree boundary`() {
        // Stay at 0 while roll is 55 (< 45 + 15)
        assertEquals(0, LevelSensor.snapCardinalOrientation(55f, currentCardinal = 0))
        // Switch to 90 once past 60
        assertEquals(90, LevelSensor.snapCardinalOrientation(65f, currentCardinal = 0))
        // Stay at 90 when tilted back slightly to 38 (> 45 - 15)
        assertEquals(90, LevelSensor.snapCardinalOrientation(38f, currentCardinal = 90))
    }

    @Test
    fun `shortest animated angle avoids 270 degree spin across 180 boundary`() {
        val next = LevelSensor.shortestAnimatedAngle(previousAnimated = 180f, targetCardinal = -90)
        assertEquals(270f, next, 0.01f)

        val back = LevelSensor.shortestAnimatedAngle(previousAnimated = -90f, targetCardinal = 180)
        assertEquals(-180f, back, 0.01f)
    }

    // --------------------------------------------------------- aspect ratio

    @Test
    fun `aspect ratio crop bounds respect portrait and landscape orientation`() {
        val squarePortrait = AspectRatio.RATIO_1_1.computeCropBounds(3000, 4000)
        assertEquals(3000, squarePortrait.width)
        assertEquals(3000, squarePortrait.height)
        assertEquals(500, squarePortrait.top)

        val cinemaLandscape = AspectRatio.RATIO_CINEMA.computeCropBounds(4000, 3000)
        assertEquals(4000, cinemaLandscape.width)
        assertEquals((4000 / 2.39f).roundToInt(), cinemaLandscape.height)

        val full = AspectRatio.FULL.computeCropBounds(4000, 3000)
        assertEquals(4000, full.width)
        assertEquals(3000, full.height)
    }

    // ---------------------------------------------------- watermark & looks

    @Test
    fun `exif line formats non-blank fields with double space`() {
        assertEquals(
            "24mm  f/1.8  1/250s  ISO 100",
            ImageFinisher.formatExifLine("24mm", "f/1.8", "1/250s", "ISO 100"),
        )
        assertEquals(
            "24mm  ISO 400",
            ImageFinisher.formatExifLine("24mm", null, "", "ISO 400"),
        )
    }

    @Test
    fun `every film look returns a valid 20-element color matrix`() {
        FilmLook.entries.forEach { look ->
            assertEquals("${look.name} matrix must have 20 floats", 20, look.rawColorMatrix().size)
        }
    }

    // --------------------------------------------------- pure glass backdrop

    @Test
    fun `pure glass blur preserves opaque alpha and smooths impulse pixels`() {
        val w = 16
        val h = 16
        val pixels = IntArray(w * h) { 0xFF102030.toInt() }
        val temp = IntArray(w * h)
        pixels[8 * w + 8] = 0xFFFFFFFF.toInt()

        blurAndSaturateInPlace(pixels, temp, w, h, radius = 2, saturation = 1.25f)

        assertTrue("every pixel must remain opaque", pixels.all { (it ushr 24) == 0xFF })
        val centerRed = (pixels[8 * w + 8] ushr 16) and 0xFF
        assertTrue("center impulse must diffuse below 255", centerRed < 255)
        assertTrue("neighbor pixel must receive diffused light", ((pixels[8 * w + 7] ushr 16) and 0xFF) > 0x10)
    }

    // --------------------------------------------- dynamic optical lens math

    @Test
    fun `35mm equivalent and optical lens zoom presets reflect discovered sensors`() {
        val eqWide = DeviceCapabilityProbe.compute35mmEquivalent(
            focalMm = 5.5f,
            sensorWidthMm = 8.0f,
            sensorHeightMm = 6.0f,
        )
        assertEquals(24, eqWide)

        val eqTele = DeviceCapabilityProbe.compute35mmEquivalent(
            focalMm = 11.0f,
            sensorWidthMm = 8.0f,
            sensorHeightMm = 6.0f,
        )
        assertEquals(48, eqTele)

        val lenses = listOf(
            OpticalLensInfo(
                cameraId = "0",
                isStandaloneBindable = true,
                isLogicalMultiCamera = false,
                parentLogicalId = null,
                focalLengthMm = 5.5f,
                focalLength35mm = 24,
                aperture = 1.8f,
                opticalZoomRatio = 1.0f,
                roleLabel = "WIDE",
            ),
            OpticalLensInfo(
                cameraId = "2",
                isStandaloneBindable = true,
                isLogicalMultiCamera = false,
                parentLogicalId = null,
                focalLengthMm = 11.0f,
                focalLength35mm = 48,
                aperture = 2.0f,
                opticalZoomRatio = 2.0f,
                roleLabel = "OPTICAL 2×",
            ),
        )
        val presets = DeviceCapabilityProbe.buildZoomPresets(
            minZoom = 1f,
            intrinsicZoom = 1f,
            maxZoom = 8f,
            opticalLenses = lenses,
        )
        assertTrue(presets.contains(1.0f))
        assertTrue(presets.contains(2.0f))
        assertTrue(presets.contains(5.0f))
    }

    // ----------------------------------------- advanced computational isp

    @Test
    fun `advanced isp shadow lift, cored sharpen, and skin-safe vibrance behave as designed`() {
        val shadowGain = AdvancedImageProcessor.shadowHighlightGain(0.12f, IspProfile.NATURAL_HDR)
        assertTrue("dark shadows must be lifted", shadowGain > 1.05f)

        val highlightGain = AdvancedImageProcessor.shadowHighlightGain(0.95f, IspProfile.NATURAL_HDR)
        assertTrue("hot highlights must be compressed", highlightGain < 1.0f)

        // Noise <= 5 luma delta is cored out completely
        assertEquals(100f, AdvancedImageProcessor.coredSharpenLuma(100f, 97f, 0.5f), 0.001f)
        // Real edge > 5 delta is sharpened
        assertTrue(AdvancedImageProcessor.coredSharpenLuma(120f, 90f, 0.5f) > 120f)

        val skinBoost = AdvancedImageProcessor.skinSafeVibranceBoost(210, 155, 125, 0.30f)
        val neutralBoost = AdvancedImageProcessor.skinSafeVibranceBoost(120, 150, 160, 0.30f)
        assertTrue("warm skin hues must receive gentler vibrance boost", skinBoost < neutralBoost)
    }

    @Test
    fun `geodesic portrait segmentation preserves sharp box interior and rejects dark background`() {
        val w = 40
        val h = 40
        val pixels = IntArray(w * h) { 0xFF101014.toInt() } // dark background
        // Draw a distinct green box in the center (x=12..28, y=10..30)
        for (y in 10..30) {
            for (x in 12..28) {
                pixels[y * w + x] = 0xFF78C888.toInt()
            }
        }
        val mask = PortraitProcessor.buildGeodesicObjectMask(
            pixels = pixels,
            w = w,
            h = h,
            focusNormX = 0.5f,
            focusNormY = 0.5f,
        )
        // Corner inside the green box must stay sharp (> 0.7)
        assertTrue("box corner must stay in foreground mask", mask[28 * w + 14] > 0.7f)
        // Pixel clearly outside the box in dark background must be blurred (< 0.3)
        assertTrue("background outside box must be rejected", mask[4 * w + 4] < 0.3f)
    }
}
