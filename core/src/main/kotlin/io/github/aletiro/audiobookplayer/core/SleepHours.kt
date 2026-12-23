package io.github.aletiro.audiobookplayer.core

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.Instant

/** The hours in which pressing play turns night mode on. They may cross midnight. */
data class SleepHours(val start: LocalTime, val end: LocalTime) {
    operator fun contains(time: LocalTime): Boolean = when {
        start == end -> false
        start < end -> time >= start && time < end
        else -> time >= start || time < end
    }

    /** When the sleep hours around [at] end, or null if [at] is outside them. */
    fun endOfWindow(at: Instant, zone: ZoneId): Instant? {
        val local = at.atZone(zone)
        if (local.toLocalTime() !in this) return null
        val date: LocalDate = local.toLocalDate()
        val endDate = if (local.toLocalTime() < end) date else date.plusDays(1)
        return endDate.atTime(end).atZone(zone).toInstant()
    }

    companion object {
        val Default = SleepHours(LocalTime.of(22, 0), LocalTime.of(7, 0))
    }
}
