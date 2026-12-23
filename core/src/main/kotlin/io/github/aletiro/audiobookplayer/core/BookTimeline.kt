package io.github.aletiro.audiobookplayer.core

import kotlinx.serialization.Serializable

@Serializable
data class ChapterMark(val title: String, val startMs: Long)

@Serializable
data class AudioTrack(
    val uri: String,
    val title: String,
    val durationMs: Long,
    val chapters: List<ChapterMark> = emptyList(),
)

data class Chapter(val index: Int, val title: String, val startMs: Long, val endMs: Long) {
    val lengthMs: Long get() = endMs - startMs
}

data class TrackPosition(val index: Int, val offsetMs: Long)

/** Presents the files of a book as one long recording, with positions counted from its start. */
class BookTimeline(val tracks: List<AudioTrack>) {
    private val starts: LongArray = LongArray(tracks.size).also {
        var sum = 0L
        tracks.forEachIndexed { i, t -> it[i] = sum; sum += t.durationMs }
    }
    val durationMs: Long = tracks.sumOf { it.durationMs }

    val chapters: List<Chapter> = buildChapters()

    fun toTrack(posMs: Long): TrackPosition {
        if (tracks.isEmpty()) return TrackPosition(0, 0)
        val pos = posMs.coerceIn(0, durationMs)
        val i = starts.indexOfLast { it <= pos }.coerceAtLeast(0)
        return TrackPosition(i, pos - starts[i])
    }

    fun toBook(trackIndex: Int, offsetMs: Long): Long =
        (starts.getOrElse(trackIndex) { 0 } + offsetMs.coerceAtLeast(0)).coerceAtMost(durationMs)

    fun chapterAt(posMs: Long): Chapter? =
        chapters.lastOrNull { it.startMs <= posMs } ?: chapters.firstOrNull()

    private fun buildChapters(): List<Chapter> {
        val marks = mutableListOf<ChapterMark>()
        tracks.forEachIndexed { i, track ->
            val inside = track.chapters
                .filter { it.startMs in 0 until track.durationMs }
                .sortedBy { it.startMs }
                .distinctBy { it.startMs }
            if (inside.isEmpty()) {
                marks += ChapterMark(track.title, starts[i])
            } else {
                // Audio before the first mark still belongs to a chapter.
                if (inside.first().startMs > LEAD_IN_MS) marks += ChapterMark(track.title, starts[i])
                inside.forEachIndexed { n, mark ->
                    val start = if (n == 0 && mark.startMs <= LEAD_IN_MS) 0 else mark.startMs
                    marks += ChapterMark(mark.title, starts[i] + start)
                }
            }
        }
        return marks.mapIndexed { i, m ->
            Chapter(i, m.title.ifBlank { "Chapter ${i + 1}" }, m.startMs, marks.getOrNull(i + 1)?.startMs ?: durationMs)
        }
    }

    private companion object {
        const val LEAD_IN_MS = 2_000L
    }
}
