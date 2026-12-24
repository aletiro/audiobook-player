package io.github.aletiro.audiobookplayer.core

import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.Serializable

/*
 * Night mode in one rule: the book only moves forward past a point if the listener was awake there.
 *
 * A night is a list of stretches. A stretch begins at the last place where the listener was
 * certainly awake (they pressed play, jumped ahead, or moved the phone). If the timer runs out, or
 * the sound is cut off, the next play returns to the start of that stretch. If the listener pauses,
 * they were awake at the pause, so the next play carries on from there.
 */

@Serializable
enum class StretchStart { PLAY, HEARD, SEEK, STILL_AWAKE }

@Serializable
enum class StretchEnd { TIMER, PAUSED, CUT_OFF, AWAKE_AGAIN }

@Serializable
data class Stretch(
    val startedAt: Long,
    val startPos: Long,
    val start: StretchStart,
    /** Total of the "I heard this" jumps that led to [startPos]. */
    val jumpedMs: Long = 0,
    val end: StretchEnd? = null,
    val endedAt: Long? = null,
    val endPos: Long? = null,
)

@Serializable
data class Night(
    val bookId: String,
    val startedAt: Long,
    /** Night mode by the clock ends here. Null for a nap that was switched on by hand. */
    val endsAt: Long?,
    val stretches: List<Stretch> = emptyList(),
) {
    val current: Stretch? get() = stretches.lastOrNull()
    val playing: Boolean get() = current != null && current?.end == null

    /** Where the next play has to start. Null until something has been played. */
    val resumePos: Long?
        get() = current?.let { if (it.end == StretchEnd.PAUSED) it.endPos else it.startPos }

    /** True if the last stretch ended without a sign that the listener was awake. */
    val probablyAsleep: Boolean
        get() = current?.end == StretchEnd.TIMER || current?.end == StretchEnd.CUT_OFF

    val hadSleep: Boolean
        get() = stretches.any { it.end == StretchEnd.TIMER || it.end == StretchEnd.CUT_OFF }

    /** The furthest point that was played in this night, heard or not. */
    val furthestPos: Long get() = stretches.maxOfOrNull { maxOf(it.startPos, it.endPos ?: 0) } ?: 0

    val lastActivityAt: Long get() = current?.let { it.endedAt ?: it.startedAt } ?: startedAt

    fun play(now: Long, pos: Long): Night =
        copy(stretches = closeOpen(now, pos, StretchEnd.CUT_OFF) + Stretch(now, pos, StretchStart.PLAY))

    /** "I heard this already": the listener is awake, and awake up to [to]. */
    fun heard(now: Long, from: Long, to: Long): Night {
        val last = current
        val jumped = to - from
        // Pressing play and then jumping, or jumping twice, reads as one event in the morning.
        if (last != null && last.end == null && now - last.startedAt < MERGE_WITHIN_MS &&
            last.start in setOf(StretchStart.PLAY, StretchStart.HEARD)
        ) {
            return replaceCurrent(
                last.copy(startPos = to, start = StretchStart.HEARD, jumpedMs = last.jumpedMs + jumped),
            )
        }
        return copy(
            stretches = closeOpen(now, from, StretchEnd.AWAKE_AGAIN) +
                Stretch(now, to, StretchStart.HEARD, jumpedMs = jumped),
        )
    }

    /** The phone was moved, or walking: a sign of being awake that doesn't move the book. */
    fun stillAwake(now: Long, pos: Long): Night = begin(now, pos, pos, StretchStart.STILL_AWAKE)

    /** The listener moved the book by hand, so they are awake at the new place. */
    fun seek(now: Long, from: Long, to: Long): Night {
        val last = current ?: return this
        if (last.end == null) return begin(now, from, to, StretchStart.SEEK)
        // Nothing is playing. Remember the chosen place as if it had been paused there.
        return copy(
            stretches = stretches + Stretch(now, to, StretchStart.SEEK, end = StretchEnd.PAUSED, endedAt = now, endPos = to),
        )
    }

    fun timerRanOut(now: Long, pos: Long): Night = finish(now, pos, StretchEnd.TIMER)
    fun paused(now: Long, pos: Long): Night = finish(now, pos, StretchEnd.PAUSED)

    /** Earbuds disconnected, another app took over, or the app was stopped: no proof of being awake. */
    fun cutOff(now: Long, pos: Long): Night = finish(now, pos, StretchEnd.CUT_OFF)

    private fun begin(now: Long, from: Long, to: Long, kind: StretchStart): Night {
        val last = current
        if (last != null && last.end == null && last.start == kind && now - last.startedAt < MERGE_WITHIN_MS) {
            return replaceCurrent(last.copy(startPos = to))
        }
        return copy(stretches = closeOpen(now, from, StretchEnd.AWAKE_AGAIN) + Stretch(now, to, kind))
    }

    private fun finish(now: Long, pos: Long, end: StretchEnd): Night =
        if (playing) copy(stretches = closeOpen(now, pos, end)) else this

    private fun closeOpen(now: Long, pos: Long, end: StretchEnd): List<Stretch> {
        val last = current ?: return stretches
        if (last.end != null) return stretches
        return stretches.dropLast(1) + last.copy(end = end, endedAt = now, endPos = pos)
    }

    private fun replaceCurrent(stretch: Stretch) = copy(stretches = stretches.dropLast(1) + stretch)

    companion object {
        const val HEARD_JUMP_MS = 60_000L
        const val MERGE_WITHIN_MS = 60_000L
    }
}

/** What the moon button last did. It wins over the clock until [until]. */
@Serializable
data class NightOverride(val on: Boolean, val until: Long)

/** Decides, each time play is pressed, whether this is a night. */
object NightRules {
    /** A nap ends when nothing has been played for this long. */
    const val NAP_IDLE_MS = 3 * 60 * 60_000L

    fun isNight(
        now: Long,
        zone: ZoneId,
        hours: SleepHours,
        automatic: Boolean,
        inCar: Boolean,
        override: NightOverride?,
    ): Boolean {
        val byHand = override?.takeIf { now < it.until }
        if (byHand != null) return byHand.on
        if (inCar || !automatic) return false
        return hours.endOfWindow(Instant.ofEpochMilli(now), zone) != null
    }

    /** How long a press of the moon button counts: to the end of the sleep hours, or a nap's length. */
    fun override(on: Boolean, now: Long, zone: ZoneId, hours: SleepHours): NightOverride {
        val windowEnd = hours.endOfWindow(Instant.ofEpochMilli(now), zone)?.toEpochMilli()
        return NightOverride(on, windowEnd ?: (now + NAP_IDLE_MS))
    }

    /** Whether the night is over, so that its list can be shown. */
    fun isOver(night: Night, now: Long): Boolean =
        now >= (night.endsAt ?: (night.lastActivityAt + NAP_IDLE_MS))
}
