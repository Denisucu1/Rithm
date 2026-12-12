package app.ritm.sensors.gait

import kotlin.math.sqrt

/**
 * Streaming step detector for raw accelerometer samples (m/s^2, any orientation).
 *
 * The orientation-free magnitude is high-pass filtered against a slow gravity estimate, lightly
 * smoothed, and every local maximum above an adaptive threshold is a step (one heel strike), as
 * long as it is at least [minStepIntervalMs] after the previous step.
 *
 * Pure Kotlin, no Android types, so it can be tested on recorded or synthetic signals.
 */
class StepDetector(
    private val gravityTauMs: Double = 1000.0,
    private val smoothTauMs: Double = 60.0,
    private val minThreshold: Double = 0.9,
    private val thresholdFactor: Double = 0.55,
    private val minStepIntervalMs: Long = 250,
) {
    private var lastT = Long.MIN_VALUE
    private var gravity = Double.NaN
    private var smooth = 0.0
    private var envelope = 0.0
    private var prev = 0.0
    private var prevT = 0L
    private var rising = false
    private var lastStepT = Long.MIN_VALUE
    private var samples = 0

    /** Adds one sample; returns the timestamp (ms) of a detected step, or null. */
    fun add(tMs: Long, x: Float, y: Float, z: Float): Long? =
        addMagnitude(tMs, sqrt((x * x + y * y + z * z).toDouble()))

    fun addMagnitude(tMs: Long, magnitude: Double): Long? {
        if (lastT != Long.MIN_VALUE && tMs <= lastT) return null
        val dt = if (lastT == Long.MIN_VALUE) 20.0 else (tMs - lastT).toDouble().coerceAtMost(200.0)
        lastT = tMs
        samples++

        if (gravity.isNaN()) gravity = magnitude
        gravity += (magnitude - gravity) * alpha(dt, gravityTauMs)
        val signal = magnitude - gravity
        smooth += (signal - smooth) * alpha(dt, smoothTauMs)
        // Envelope of the signal amplitude, decays over ~2 s.
        envelope = maxOf(kotlin.math.abs(smooth), envelope * (1 - alpha(dt, 2000.0)))

        var step: Long? = null
        val warm = samples > WARMUP_SAMPLES
        if (rising && smooth < prev && warm) {
            // prev was a local maximum.
            val threshold = maxOf(minThreshold, thresholdFactor * envelope)
            if (prev >= threshold && (lastStepT == Long.MIN_VALUE || prevT - lastStepT >= minStepIntervalMs)) {
                lastStepT = prevT
                step = prevT
            }
        }
        rising = smooth > prev
        prev = smooth
        prevT = tMs
        return step
    }

    /** Batch helper: step timestamps for a whole recording. */
    fun detect(samples: List<AccelSample>): List<Long> = samples.mapNotNull { add(it.tMs, it.x, it.y, it.z) }

    private fun alpha(dtMs: Double, tauMs: Double) = dtMs / (tauMs + dtMs)

    private companion object {
        /** About 0.5 s at 50 Hz, so the gravity estimate settles before steps are counted. */
        const val WARMUP_SAMPLES = 25
    }
}

/** One accelerometer sample. Timestamps are wall-clock milliseconds. */
data class AccelSample(val tMs: Long, val x: Float, val y: Float, val z: Float)
