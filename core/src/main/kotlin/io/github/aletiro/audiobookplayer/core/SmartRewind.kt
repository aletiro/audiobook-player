package io.github.aletiro.audiobookplayer.core

import kotlin.math.ln
import kotlin.math.roundToLong

/** How far to jump back when playback resumes: 2 s after a short pause, up to 10 s after an hour. */
object SmartRewind {
    const val MIN_MS = 2_000L
    const val MAX_MS = 10_000L
    private const val IGNORE_BELOW_MS = 3_000L
    private const val FULL_AT_MS = 60 * 60_000L

    fun rewindMs(pausedForMs: Long): Long = when {
        pausedForMs < IGNORE_BELOW_MS -> 0
        pausedForMs >= FULL_AT_MS -> MAX_MS
        else -> {
            val share = ln(pausedForMs.toDouble() / IGNORE_BELOW_MS) /
                ln(FULL_AT_MS.toDouble() / IGNORE_BELOW_MS)
            MIN_MS + ((MAX_MS - MIN_MS) * share).roundToLong()
        }
    }
}
