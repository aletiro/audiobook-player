package io.github.aletiro.audiobookplayer.core

import kotlin.math.sqrt

/**
 * Reports a deliberate shake: several strong movements in a short time. One bump, such as turning
 * over in bed or putting the phone down, isn't enough.
 */
class ShakeDetector(
    private val thresholdG: Float = 1.9f,
    private val peaksNeeded: Int = 3,
    private val windowMs: Long = 1_200,
    private val quietAfterMs: Long = 2_000,
) {
    private val peaks = ArrayDeque<Long>()
    private var above = false
    private var quietUntil = Long.MIN_VALUE

    /** Acceleration in units of g, including gravity. Returns true once for each shake. */
    fun onSample(timeMs: Long, x: Float, y: Float, z: Float): Boolean {
        val g = sqrt(x * x + y * y + z * z)
        val wasAbove = above
        above = g > thresholdG
        if (!above || wasAbove || timeMs < quietUntil) return false
        peaks.addLast(timeMs)
        while (timeMs - peaks.first() > windowMs) peaks.removeFirst()
        if (peaks.size < peaksNeeded) return false
        peaks.clear()
        quietUntil = timeMs + quietAfterMs
        return true
    }
}
