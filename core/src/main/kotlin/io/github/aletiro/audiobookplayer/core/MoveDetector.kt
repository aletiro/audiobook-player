package io.github.aletiro.audiobookplayer.core

import kotlin.math.acos
import kotlin.math.sqrt

/**
 * Reports that someone moved the phone on purpose: turning it, or a light shake. Turning means that
 * its angle to the ground changes, such as picking it up or flipping it over. Spinning it flat on a
 * table can't be noticed. A single bump isn't enough, and neither is a slow slide on a mattress.
 */
class MoveDetector(
    private val turnDegrees: Float = 40f,
    private val turnWithinMs: Long = 1_500,
    private val shakeG: Float = 1.5f,
    private val peaksNeeded: Int = 2,
    private val shakeWithinMs: Long = 1_200,
    private val quietAfterMs: Long = 3_000,
) {
    private class Direction(val timeMs: Long, val x: Float, val y: Float, val z: Float)

    private var down: Direction? = null
    private val recent = ArrayDeque<Direction>()
    private val peaks = ArrayDeque<Long>()
    private var above = false
    private var quietUntil = Long.MIN_VALUE

    /** Acceleration in units of g, including gravity. Returns true once for each movement. */
    fun onSample(timeMs: Long, x: Float, y: Float, z: Float): Boolean {
        val g = sqrt(x * x + y * y + z * z)
        // Both always run, as they keep track of what the phone did before.
        val moved = turned(timeMs, x, y, z, g) or shaken(timeMs, g)
        if (!moved || timeMs < quietUntil) return false
        recent.clear()
        peaks.clear()
        quietUntil = timeMs + quietAfterMs
        return true
    }

    private fun turned(timeMs: Long, x: Float, y: Float, z: Float, g: Float): Boolean {
        // During a bump the sensor doesn't show which way is down.
        if (g !in 0.8f..1.25f) return false
        val last = down
        val part = if (last == null) 1f else (timeMs - last.timeMs).coerceAtLeast(0).let { it / (it + SMOOTH_MS) }
        val now = Direction(
            timeMs,
            (last?.x ?: 0f).let { it + (x / g - it) * part },
            (last?.y ?: 0f).let { it + (y / g - it) * part },
            (last?.z ?: 0f).let { it + (z / g - it) * part },
        )
        down = now
        while (recent.isNotEmpty() && timeMs - recent.first().timeMs > turnWithinMs) recent.removeFirst()
        val turned = recent.any { angle(it, now) >= turnDegrees }
        if (recent.isEmpty() || timeMs - recent.last().timeMs >= KEEP_EVERY_MS) recent.addLast(now)
        return turned
    }

    private fun shaken(timeMs: Long, g: Float): Boolean {
        val wasAbove = above
        above = g > shakeG
        if (!above || wasAbove) return false
        peaks.addLast(timeMs)
        while (timeMs - peaks.first() > shakeWithinMs) peaks.removeFirst()
        return peaks.size >= peaksNeeded
    }

    private fun angle(a: Direction, b: Direction): Float {
        val lengths = sqrt((a.x * a.x + a.y * a.y + a.z * a.z) * (b.x * b.x + b.y * b.y + b.z * b.z))
        if (lengths < 0.01f) return 0f
        return Math.toDegrees(acos(((a.x * b.x + a.y * b.y + a.z * b.z) / lengths).coerceIn(-1f, 1f)).toDouble()).toFloat()
    }

    private companion object {
        const val SMOOTH_MS = 100f
        const val KEEP_EVERY_MS = 100L
    }
}
