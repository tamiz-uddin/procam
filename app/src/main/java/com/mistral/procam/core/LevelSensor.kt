package com.mistral.procam.core

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt

/**
 * Roll angle of the device in its own screen plane, for the horizon indicator.
 *
 * Deliberately accelerometer-only. It is the one motion sensor every Android device is required to
 * have, and it gives a single consistent roll convention across vendors. Rotating the gravity vector
 * with the rotation-vector sensor produces a smoother signal but the sign convention differs between
 * implementations, which shows up as a level that lies on some phones.
 */
class LevelSensor(
    context: Context,
    private val onRollChanged: (degrees: Float) -> Unit,
) {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    val isAvailable: Boolean get() = accelerometer != null

    private var smoothedGravity = floatArrayOf(0f, 0f, 0f)
    private var hasSample = false

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val alpha = 0.15f
            if (!hasSample) {
                smoothedGravity = event.values.copyOf()
                hasSample = true
            } else {
                for (i in 0..2) {
                    smoothedGravity[i] += alpha * (event.values[i] - smoothedGravity[i])
                }
            }
            val gx = smoothedGravity[0]
            val gy = smoothedGravity[1]
            // atan2(gx, gy): 0 when upright, +90 when the right edge points down.
            val roll = Math.toDegrees(atan2(gx.toDouble(), gy.toDouble())).toFloat()
            onRollChanged(roll)
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    fun start() {
        val sensor = accelerometer ?: return
        hasSample = false
        sensorManager?.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() {
        sensorManager?.unregisterListener(listener)
    }

    /** True when the horizon is close enough to level for the indicator to latch green. */
    companion object {
        const val LEVEL_TOLERANCE_DEGREES = 1.0f

        fun isLevel(rollDegrees: Float): Boolean = abs(rollDegrees) <= LEVEL_TOLERANCE_DEGREES

        fun rollLabel(rollDegrees: Float): String = "${rollDegrees.roundToInt()}°"

        /**
         * Snaps continuous accelerometer roll (-180..180) to a cardinal orientation (0, 90, -90, 180)
         * with hysteresis so HUD icons don't jitter near 45° boundaries.
         */
        fun snapCardinalOrientation(
            rollDegrees: Float,
            currentCardinal: Int,
            hysteresis: Float = 15f,
        ): Int {
            val stay = when (currentCardinal) {
                0 -> abs(rollDegrees) <= 45f + hysteresis
                90 -> rollDegrees in (45f - hysteresis)..(135f + hysteresis)
                -90 -> rollDegrees in (-135f - hysteresis)..(-45f + hysteresis)
                180 -> abs(rollDegrees) >= 135f - hysteresis
                else -> false
            }
            if (stay) return currentCardinal

            return when {
                abs(rollDegrees) <= 45f -> 0
                rollDegrees > 45f && rollDegrees < 135f -> 90
                rollDegrees < -45f && rollDegrees > -135f -> -90
                else -> 180
            }
        }

        /**
         * Returns the UI counter-rotation in degrees (0, 90, -90, 180) relative to the current
         * window [displayRotation], so icons stay upright even when system Auto-Rotate is off.
         */
        fun uiCounterRotation(
            rollDegrees: Float,
            currentCardinal: Int,
            displayRotation: Int,
        ): Int {
            val deviceCardinal = snapCardinalOrientation(rollDegrees, currentCardinal)
            val windowDegrees = when (displayRotation) {
                Surface.ROTATION_90 -> 90
                Surface.ROTATION_180 -> 180
                Surface.ROTATION_270 -> -90
                else -> 0
            }
            val diff = ((deviceCardinal - windowDegrees + 540) % 360) - 180
            return if (diff == -180) 180 else diff
        }

        /** Maps device roll to Android [Surface] rotation so EXIF orientation stays accurate even with Auto-Rotate locked. */
        fun surfaceRotationFromRoll(rollDegrees: Float, currentCardinal: Int = 0): Int =
            when (snapCardinalOrientation(rollDegrees, currentCardinal)) {
                90 -> Surface.ROTATION_90
                -90 -> Surface.ROTATION_270
                180 -> Surface.ROTATION_180
                else -> Surface.ROTATION_0
            }

        /** Unwraps [targetCardinal] relative to [previousAnimated] so 180° ↔ -90° takes the 90° path. */
        fun shortestAnimatedAngle(previousAnimated: Float, targetCardinal: Int): Float {
            val delta = ((targetCardinal - previousAnimated) % 360f + 540f) % 360f - 180f
            return previousAnimated + delta
        }
    }
}
