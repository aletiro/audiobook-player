package io.github.aletiro.audiobookplayer.core

enum class MorningKind { STARTED, TIMER, JUMPED, PAUSED, STILL_AWAKE, MOVED, CUT_OFF }

data class MorningRow(
    val at: Long,
    val kind: MorningKind,
    /** Where the book continues if this row is chosen. */
    val pos: Long,
    val jumpedMs: Long = 0,
) {
    val awake: Boolean get() = kind != MorningKind.TIMER && kind != MorningKind.CUT_OFF
}

object MorningList {
    fun rows(night: Night): List<MorningRow> = night.stretches.map { s ->
        when {
            s.end == StretchEnd.PAUSED ->
                MorningRow(s.endedAt ?: s.startedAt, MorningKind.PAUSED, s.endPos ?: s.startPos)
            s.start == StretchStart.HEARD ->
                MorningRow(s.startedAt, MorningKind.JUMPED, s.startPos, s.jumpedMs)
            s.start == StretchStart.STILL_AWAKE ->
                MorningRow(s.startedAt, MorningKind.STILL_AWAKE, s.startPos)
            s.start == StretchStart.SEEK ->
                MorningRow(s.startedAt, MorningKind.MOVED, s.startPos)
            s.end == StretchEnd.AWAKE_AGAIN -> MorningRow(s.startedAt, MorningKind.STARTED, s.startPos)
            s.end == StretchEnd.TIMER -> MorningRow(s.startedAt, MorningKind.TIMER, s.startPos)
            else -> MorningRow(s.startedAt, MorningKind.CUT_OFF, s.startPos)
        }
    }

    /** The last row with a sign of being awake, else the last row. -1 for an empty night. */
    fun suggested(rows: List<MorningRow>): Int =
        rows.indexOfLast { it.awake }.takeIf { it >= 0 } ?: rows.lastIndex
}

/**
 * "Not sure? Play short clips": halves the part that may have been slept through until the
 * remaining gap is small. [known] was heard for certain, [unknown] is the furthest point played.
 */
data class ClipSearch(val known: Long, val unknown: Long) {
    val done: Boolean get() = unknown - known <= CLOSE_ENOUGH_MS
    val clipAt: Long get() = known + (unknown - known) / 2
    fun remembered() = copy(known = clipAt)
    fun notRemembered() = copy(unknown = clipAt)

    companion object {
        const val CLIP_MS = 8_000L
        const val CLOSE_ENOUGH_MS = 30_000L

        fun of(night: Night): ClipSearch {
            val rows = MorningList.rows(night)
            val known = rows.lastOrNull { it.awake }?.pos ?: rows.firstOrNull()?.pos ?: 0
            return ClipSearch(known, maxOf(known, night.furthestPos))
        }
    }
}
