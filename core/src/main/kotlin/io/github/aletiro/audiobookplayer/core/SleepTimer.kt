package io.github.aletiro.audiobookplayer.core

/**
 * Counts down only while the book is playing. The caller reports elapsed real time with [tick].
 * The fade is part of the timer, so a 5 minute timer is silent after 5 minutes.
 */
data class SleepTimer(
    val durationMs: Long,
    val fadeMs: Long,
    val leftMs: Long = durationMs,
) {
    init {
        require(durationMs > 0) { "The timer needs a duration" }
    }

    val finished: Boolean get() = leftMs <= 0
    val fading: Boolean get() = !finished && leftMs < effectiveFadeMs

    /** 1 at full volume, 0 when the timer has run out. */
    val volume: Float
        get() = if (effectiveFadeMs == 0L) 1f else (leftMs.toFloat() / effectiveFadeMs).coerceIn(0f, 1f)

    /** A very short timer never spends more than half of its time fading. */
    private val effectiveFadeMs: Long get() = fadeMs.coerceIn(0, durationMs / 2)

    fun tick(elapsedMs: Long) = copy(leftMs = (leftMs - elapsedMs.coerceAtLeast(0)).coerceAtLeast(0))
    fun restart() = copy(leftMs = durationMs)
}
