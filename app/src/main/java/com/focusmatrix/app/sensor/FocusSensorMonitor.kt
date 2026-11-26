package com.focusmatrix.app.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Wraps Android's [SensorManager]: the accelerometer (Z-axis gravity) and the proximity sensor.
 *
 * Motion ("linear acceleration") is derived from the same accelerometer samples: a low-pass
 * filter isolates gravity and the remainder is the movement of the phone. Using one source keeps
 * the Z value and the motion value consistent on every device (and on the emulator, whose fused
 * linear-acceleration sensor ignores manually injected accelerometer values).
 *
 * Call [start] in onResume (or when the session service starts) and [stop] in onPause
 * (or when it stops) so the sensors are never left running.
 */
class FocusSensorMonitor(
    context: Context,
    private val onReading: (SensorReading) -> Unit
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager

    private val accelerometer: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val proximity: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)

    val hasAccelerometer: Boolean get() = accelerometer != null
    val hasProximity: Boolean get() = proximity != null

    /** Distances below this count as "near" (covered). Binary sensors report 0 or their max range. */
    private val nearThresholdCm: Float = proximity?.maximumRange?.let { min(it, 5f) } ?: 5f

    private var lastNear: Boolean? = null
    private var lastProximityCm: Float? = null
    private val gravity = FloatArray(3)
    private var gravityPrimed = false
    private var running = false

    fun start() {
        if (running) return
        running = true
        accelerometer?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        proximity?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
    }

    fun stop() {
        if (!running) return
        running = false
        sensorManager.unregisterListener(this)
        gravityPrimed = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_PROXIMITY -> {
                val cm = event.values[0]
                lastProximityCm = cm
                lastNear = cm < nearThresholdCm
            }
            Sensor.TYPE_ACCELEROMETER -> {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                onReading(
                    SensorReading(
                        z = z,
                        motion = linearMotion(x, y, z),
                        // Unknown until the proximity sensor reports (on-change sensors may stay silent).
                        near = lastNear,
                        proximityCm = lastProximityCm,
                        timestampMs = SystemClock.elapsedRealtime()
                    )
                )
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    /** High-pass filter: low-pass gravity, subtract it, return the magnitude of what's left. */
    private fun linearMotion(x: Float, y: Float, z: Float): Float {
        if (!gravityPrimed) {
            gravity[0] = x; gravity[1] = y; gravity[2] = z
            gravityPrimed = true
        }
        gravity[0] = ALPHA * gravity[0] + (1 - ALPHA) * x
        gravity[1] = ALPHA * gravity[1] + (1 - ALPHA) * y
        gravity[2] = ALPHA * gravity[2] + (1 - ALPHA) * z
        val lx = x - gravity[0]
        val ly = y - gravity[1]
        val lz = z - gravity[2]
        return sqrt(lx * lx + ly * ly + lz * lz)
    }

    private companion object {
        const val ALPHA = 0.8f
    }
}
