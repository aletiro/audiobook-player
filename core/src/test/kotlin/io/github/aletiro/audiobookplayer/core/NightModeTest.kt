package io.github.aletiro.audiobookplayer.core

import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val MIN = 60_000L

class NightModeTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private fun at(day: Int, h: Int, m: Int) =
        LocalDateTime.of(2026, 12, day, h, m).atZone(zone).toInstant().toEpochMilli()

    private val night = Night("book", at(23, 23, 10), at(24, 7, 0))

    @Test fun `waking up five times leaves the book at the same place`() {
        var n = night
        repeat(5) { i ->
            val now = at(23, 23, 10) + i * 20 * MIN
            n = n.play(now, n.resumePos ?: 100 * MIN).timerRanOut(now + 5 * MIN, 105 * MIN)
            assertEquals(100 * MIN, n.resumePos)
            assertTrue(n.probablyAsleep)
        }
        assertEquals(5, n.stretches.size)
    }

    @Test fun `pausing by hand carries on from the pause`() {
        val n = night.play(0, 100 * MIN).paused(2 * MIN, 102 * MIN)
        assertEquals(102 * MIN, n.resumePos)
        assertFalse(n.probablyAsleep)
        assertFalse(n.hadSleep)
    }

    @Test fun `heard this moves the start of the stretch`() {
        val n = night.play(0, 100 * MIN)
            .heard(5_000, 100 * MIN + 5_000, 101 * MIN + 5_000)
            .timerRanOut(5 * MIN, 106 * MIN)
        assertEquals(101 * MIN + 5_000, n.resumePos)
        assertEquals(1, n.stretches.size)
    }

    @Test fun `heard this works after the timer ran out`() {
        val n = night.play(0, 100 * MIN).timerRanOut(5 * MIN, 105 * MIN)
            .heard(20 * MIN, 100 * MIN, 101 * MIN)
        assertTrue(n.playing)
        assertEquals(101 * MIN, n.resumePos)
        assertEquals(StretchEnd.TIMER, n.stretches.first().end)
    }

    @Test fun `a shake keeps what was heard so far`() {
        val n = night.play(0, 100 * MIN).stillAwake(4 * MIN, 104 * MIN).timerRanOut(9 * MIN, 109 * MIN)
        assertEquals(104 * MIN, n.resumePos)
    }

    @Test fun `losing the earbuds is no proof of being awake`() {
        val n = night.play(0, 100 * MIN).cutOff(3 * MIN, 103 * MIN)
        assertEquals(100 * MIN, n.resumePos)
        assertTrue(n.hadSleep)
    }

    @Test fun `a second end changes nothing`() {
        val n = night.play(0, 100 * MIN).timerRanOut(5 * MIN, 105 * MIN)
        assertEquals(n, n.paused(6 * MIN, 105 * MIN))
        assertEquals(n, n.cutOff(6 * MIN, 105 * MIN))
    }

    @Test fun `moving the book while it is stopped is kept`() {
        val n = night.play(0, 100 * MIN).timerRanOut(5 * MIN, 105 * MIN).seek(6 * MIN, 100 * MIN, 90 * MIN)
        assertEquals(90 * MIN, n.resumePos)
    }

    @Test fun `night mode follows the sleep hours`() {
        val hours = SleepHours.Default
        fun check(t: Long, car: Boolean = false, o: NightOverride? = null) =
            NightRules.isNight(t, zone, hours, automatic = true, inCar = car, override = o)
        assertFalse(check(at(23, 21, 59)))
        assertTrue(check(at(23, 22, 0)))
        assertTrue(check(at(24, 6, 59)))
        assertFalse(check(at(24, 7, 0)))
        assertFalse(check(at(23, 23, 0), car = true))
    }

    @Test fun `the moon button wins until the sleep hours end`() {
        val hours = SleepHours.Default
        val off = NightRules.override(false, at(23, 23, 0), zone, hours)
        assertFalse(NightRules.isNight(at(24, 6, 0), zone, hours, true, false, off))
        assertTrue(NightRules.isNight(at(24, 22, 30), zone, hours, true, false, off))
        val nap = NightRules.override(true, at(23, 14, 0), zone, hours)
        assertTrue(NightRules.isNight(at(23, 15, 0), zone, hours, true, false, nap))
        assertFalse(NightRules.isNight(at(23, 18, 0), zone, hours, true, false, nap))
    }

    @Test fun `sleep hours can lie within one day`() {
        val hours = SleepHours(LocalTime.of(1, 0), LocalTime.of(9, 0))
        assertTrue(LocalTime.of(1, 0) in hours)
        assertFalse(LocalTime.of(0, 59) in hours)
        assertNull(hours.endOfWindow(java.time.Instant.ofEpochMilli(at(23, 12, 0)), zone))
        assertEquals(at(24, 7, 0), SleepHours.Default.endOfWindow(java.time.Instant.ofEpochMilli(at(23, 23, 0)), zone)?.toEpochMilli())
    }

    @Test fun `the night is over when the hours end or the nap goes quiet`() {
        assertFalse(NightRules.isOver(night, at(24, 6, 59)))
        assertTrue(NightRules.isOver(night, at(24, 7, 0)))
        val nap = Night("book", 0, null).play(0, 0).timerRanOut(5 * MIN, 5 * MIN)
        assertFalse(NightRules.isOver(nap, 60 * MIN))
        assertTrue(NightRules.isOver(nap, 5 * MIN + NightRules.NAP_IDLE_MS))
    }

    @Test fun `morning list suggests the last sign of being awake`() {
        val n = night
            .play(at(23, 23, 10), 8 * MIN).timerRanOut(at(23, 23, 15), 13 * MIN)
            .heard(at(23, 23, 31), 8 * MIN, 9 * MIN).heard(at(23, 23, 31) + 3_000, 9 * MIN, 10 * MIN)
            .timerRanOut(at(23, 23, 36), 15 * MIN)
            .play(at(24, 0, 5), 10 * MIN).timerRanOut(at(24, 0, 10), 15 * MIN)
            .play(at(24, 3, 37), 10 * MIN).paused(at(24, 3, 40), 12 * MIN)
            .play(at(24, 4, 55), 12 * MIN).timerRanOut(at(24, 5, 0), 17 * MIN)
        val rows = MorningList.rows(n)
        assertEquals(
            listOf(MorningKind.TIMER, MorningKind.JUMPED, MorningKind.TIMER, MorningKind.PAUSED, MorningKind.TIMER),
            rows.map { it.kind },
        )
        assertEquals(2 * MIN, rows[1].jumpedMs)
        assertEquals(3, MorningList.suggested(rows))
        assertEquals(12 * MIN, rows[3].pos)
        assertEquals(at(24, 3, 40), rows[3].at)
    }

    @Test fun `a play followed by a shake is listed as pressing play`() {
        val n = night.play(0, 10 * MIN).stillAwake(4 * MIN, 14 * MIN).timerRanOut(9 * MIN, 19 * MIN)
        assertEquals(listOf(MorningKind.STARTED, MorningKind.STILL_AWAKE), MorningList.rows(n).map { it.kind })
    }

    @Test fun `clips close in on the last remembered moment`() {
        val n = night.play(0, 100 * MIN).timerRanOut(5 * MIN, 105 * MIN)
        val trueSleep = 102 * MIN + 20_000
        var search = ClipSearch.of(n)
        var clips = 0
        while (!search.done) {
            search = if (search.clipAt <= trueSleep) search.remembered() else search.notRemembered()
            clips++
        }
        assertTrue(clips <= 4)
        assertTrue(search.known <= trueSleep && trueSleep - search.known <= 30_000)
    }
}
