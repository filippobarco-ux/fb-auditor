// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
package it.fb.auditor.device

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import it.fb.auditor.data.Level
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * One spirit level reading.
 * Vertical / landscape: [angle] = rotation in the screen plane, + = phone turned clockwise;
 * [quarter] = 0 upright, 1 on the right long side, 2 upside down, 3 on the left long side.
 * Flat: [x], [y] in degrees, + = right / top side higher.
 */
data class LevelReading(val mode: String, val angle: Double, val x: Double, val y: Double, val quarter: Int) {
    val isFlat: Boolean get() = mode == Level.FLAT

    /** Largest deviation, rounded to 0.1° as shown on screen. */
    val deviation: Double get() = round1(if (isFlat) max(abs(x), abs(y)) else abs(angle))

    fun toLevel(): Level = if (isFlat) Level(Level.FLAT, x = round1(x), y = round1(y)) else Level(mode, angle = round1(angle))

    companion object {
        fun round1(v: Double) = (v * 10.0).roundToInt() / 10.0
    }
}

/**
 * Gravity sensor (accelerometer fallback) with a low-pass filter, automatic mode
 * (upright / on the long side / flat, with hysteresis) and the calibration bias.
 * No permission needed. Callbacks arrive on the main thread, about 15 times a second.
 */
class LevelSensor(ctx: Context, private val biasX: Float = 0f, private val biasY: Float = 0f) : SensorEventListener {
    private val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor: Sensor? = sm.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val g = FloatArray(3)
    private var lastNs = 0L
    private var lastOutNs = 0L
    private var started = false
    private var flat = false
    private var quarter = 0
    private var onReading: ((LevelReading) -> Unit)? = null

    val available: Boolean get() = sensor != null

    /** Filtered gravity, without calibration (used by the calibration). */
    val rawGravity: FloatArray get() = g.copyOf()

    fun start(onReading: (LevelReading) -> Unit) {
        this.onReading = onReading
        if (started || sensor == null) return
        started = true
        lastNs = 0L
        sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() {
        if (started) sm.unregisterListener(this)
        started = false
        onReading = null
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onSensorChanged(e: SensorEvent) {
        if (lastNs == 0L) {
            g[0] = e.values[0]; g[1] = e.values[1]; g[2] = e.values[2]
        } else {
            // time constant 0.25 s: steady number, still quick to follow the hand
            val dt = (e.timestamp - lastNs) / 1e9
            val a = (1.0 - exp(-dt / TAU)).toFloat().coerceIn(0f, 1f)
            for (i in 0..2) g[i] += a * (e.values[i] - g[i])
        }
        lastNs = e.timestamp
        if (e.timestamp - lastOutNs < 66_000_000L) return
        lastOutNs = e.timestamp
        reading()?.let { r -> onReading?.invoke(r) }
    }

    private fun reading(): LevelReading? {
        val x = (g[0] - biasX).toDouble()
        val y = (g[1] - biasY).toDouble()
        val z = g[2].toDouble()
        val n = sqrt(x * x + y * y + z * z)
        if (n < 1.0) return null
        val incl = Math.toDegrees(acos((abs(z) / n).coerceAtMost(1.0)))
        // hysteresis: becomes "flat" under 30°, leaves it over 40°
        flat = if (flat) incl < 40.0 else incl < 30.0
        if (flat) {
            val az = abs(z)
            return LevelReading(Level.FLAT, 0.0, Math.toDegrees(atan2(x, az)), Math.toDegrees(atan2(y, az)), quarter)
        }
        val theta = Math.toDegrees(atan2(-x, y))   // + = clockwise
        // hysteresis: the quarter changes only past 55° from the current one
        if (abs(wrap(theta - quarter * 90.0)) > 55.0) quarter = (((theta / 90.0).roundToInt() % 4) + 4) % 4
        val angle = wrap(theta - quarter * 90.0)
        return LevelReading(if (quarter % 2 == 0) Level.VERTICAL else Level.LANDSCAPE, angle, 0.0, 0.0, quarter)
    }

    companion object {
        private const val TAU = 0.25

        fun wrap(a: Double): Double {
            var v = a % 360.0
            if (v > 180.0) v -= 360.0
            if (v < -180.0) v += 360.0
            return v
        }
    }
}
