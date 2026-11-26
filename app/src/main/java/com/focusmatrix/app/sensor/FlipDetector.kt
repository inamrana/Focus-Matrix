package com.focusmatrix.app.sensor

import com.focusmatrix.app.data.local.entity.DistractionType

/** One combined sample from the accelerometer, proximity and linear-acceleration sensors. */
data class SensorReading(
    /** Accelerometer Z-axis in m/s². ≈ +9.8 face-up on a desk, ≈ −9.8 face-down. */
    val z: Float,
    /** Linear acceleration magnitude (gravity removed) in m/s². */
    val motion: Float,
    /** True when something covers the proximity sensor; null if there's no proximity sensor or no reading yet. */
    val near: Boolean?,
    /** Raw proximity distance in cm, if available. */
    val proximityCm: Float?,
    val timestampMs: Long
)

/** Something the detector noticed that the session should react to. */
sealed interface DetectorEvent {
    /** The phone has been flat, face-down, covered and still for [FlipDetector.Config.holdMs]. */
    data class FaceDownStable(val z: Float, val near: Boolean?) : DetectorEvent

    /** The phone was picked up or flipped while it was face-down. */
    data class Distracted(
        val type: DistractionType,
        val zBefore: Float,
        val zAfter: Float,
        val motionPeak: Float,
        val nearBefore: Boolean,
        val nearAfter: Boolean,
        val motionExceeded: Boolean
    ) : DetectorEvent
}

/**
 * Pure state machine that turns raw sensor readings into Flip-to-Focus events.
 *
 * Face-down  = Z below [Config.faceDownZ] (gravity pointing out of the screen),
 *              proximity covered (when the phone has that sensor) and motion below the threshold,
 *              held continuously for [Config.holdMs].
 * Distraction = while face-down: a motion spike above the pickup sensitivity, Z rising above
 *              [Config.liftZ] (lifted/tilted) or the proximity sensor going from near to far.
 *              Z above [Config.faceUpZ] is classified as a flip face-up, anything else as a pickup.
 *
 * Kept free of Android types so it can be unit-tested on the JVM.
 */
class FlipDetector(var config: Config = Config()) {

    data class Config(
        val faceDownZ: Float = -8.5f,
        val liftZ: Float = -6.0f,
        val faceUpZ: Float = 3.0f,
        val motionThreshold: Float = 1.5f,
        val holdMs: Long = 1_500L,
        /** Ignore motion spikes this soon after becoming face-down (the phone settling on the desk). */
        val settleMs: Long = 400L
    )

    /** True while the phone is considered face-down on the desk. */
    var isFaceDown: Boolean = false
        private set

    private var candidateSince: Long? = null
    private var downSince: Long = 0L
    private var downZ: Float = -9.8f
    private var downNear: Boolean = true
    private val recentMotion = ArrayDeque<Float>()

    fun reset() {
        isFaceDown = false
        candidateSince = null
        recentMotion.clear()
    }

    /** Treat the phone as already face-down (e.g. the session was started by a flip). */
    fun markFaceDown(reading: SensorReading) {
        isFaceDown = true
        candidateSince = null
        downSince = reading.timestampMs
        downZ = reading.z
        downNear = reading.near ?: true
    }

    fun isFaceDownPosture(r: SensorReading): Boolean =
        r.z < config.faceDownZ && r.near != false

    fun isStill(r: SensorReading): Boolean = r.motion < config.motionThreshold

    fun onReading(r: SensorReading): DetectorEvent? {
        recentMotion.addLast(r.motion)
        while (recentMotion.size > MOTION_WINDOW) recentMotion.removeFirst()

        return if (isFaceDown) checkForDistraction(r) else checkForFaceDown(r)
    }

    private fun checkForFaceDown(r: SensorReading): DetectorEvent? {
        if (!isFaceDownPosture(r) || !isStill(r)) {
            candidateSince = null
            return null
        }
        val since = candidateSince ?: r.timestampMs.also { candidateSince = it }
        if (r.timestampMs - since < config.holdMs) return null
        markFaceDown(r)
        return DetectorEvent.FaceDownStable(r.z, r.near)
    }

    private fun checkForDistraction(r: SensorReading): DetectorEvent? {
        val settling = r.timestampMs - downSince < config.settleMs
        val motionExceeded = !settling && r.motion > config.motionThreshold
        val lifted = r.z > config.liftZ
        val uncovered = downNear && r.near == false

        if (!motionExceeded && !lifted && !uncovered) {
            // Track the resting values so "before" numbers are accurate.
            downZ = downZ * 0.9f + r.z * 0.1f
            if (r.near != null) downNear = r.near
            return null
        }

        isFaceDown = false
        candidateSince = null
        return DetectorEvent.Distracted(
            type = if (r.z > config.faceUpZ) DistractionType.FLIP_FACE_UP else DistractionType.PICKUP,
            zBefore = downZ,
            zAfter = r.z,
            motionPeak = recentMotion.maxOrNull() ?: r.motion,
            nearBefore = downNear,
            nearAfter = r.near ?: downNear,
            motionExceeded = (recentMotion.maxOrNull() ?: r.motion) > config.motionThreshold
        )
    }

    private companion object {
        const val MOTION_WINDOW = 12
    }
}
