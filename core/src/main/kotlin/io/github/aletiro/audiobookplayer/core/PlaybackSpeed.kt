package io.github.aletiro.audiobookplayer.core

import kotlin.math.roundToInt

/** Speeds are kept as whole hundredths, so 0.05 steps never drift. */
object PlaybackSpeed {
    const val MIN = 50
    const val MAX = 300
    const val STEP = 5

    fun faster(percent: Int) = snap(percent + STEP)
    fun slower(percent: Int) = snap(percent - STEP)
    fun snap(percent: Int): Int =
        ((percent.toDouble() / STEP).roundToInt() * STEP).coerceIn(MIN, MAX)
}
