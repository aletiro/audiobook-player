package io.github.aletiro.audiobookplayer.ui

import android.content.Context
import android.text.format.DateFormat
import io.github.aletiro.audiobookplayer.core.BookTimeline
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** 8:12, or 1:08:12 from an hour on. */
fun clock(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    return if (s >= 3600) {
        String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
    } else {
        String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
    }
}

fun speedLabel(percent: Int) = String.format(Locale.ROOT, "%d.%02d×", percent / 100, percent % 100)

/** "8:12 in chapter 11", or only the time if the book has no chapters. */
fun place(timeline: BookTimeline, ms: Long): String {
    val chapter = timeline.chapterAt(ms)
    return if (chapter == null || timeline.chapters.size < 2) clock(ms) else "${clock(ms - chapter.startMs)} in chapter ${chapter.index + 1}"
}

/** "about 5 minutes", for lengths where seconds don't matter. */
fun minutes(ms: Long): String {
    val m = (ms / 60_000.0).roundToInt()
    return when {
        ms < 45_000 -> "${ms / 1000} seconds"
        m <= 1 -> "1 minute"
        else -> "$m minutes"
    }
}

fun hoursLeft(ms: Long): String {
    val m = ms / 60_000
    return if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min"
}

fun Context.timeOfDay(at: Long): String = DateFormat.getTimeFormat(this).format(Date(at))
fun Context.dayAndTime(at: Long): String = "${DateFormat.getMediumDateFormat(this).format(Date(at))}, ${timeOfDay(at)}"
