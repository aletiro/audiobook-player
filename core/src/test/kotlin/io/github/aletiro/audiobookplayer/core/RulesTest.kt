package io.github.aletiro.audiobookplayer.core

import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {
    @Test fun `smart rewind grows with the pause`() {
        assertEquals(0, SmartRewind.rewindMs(500))
        assertEquals(2_000, SmartRewind.rewindMs(3_000))
        assertEquals(10_000, SmartRewind.rewindMs(24 * 3_600_000L))
        val steps = listOf(3_000L, 30_000, 300_000, 1_800_000, 3_600_000).map(SmartRewind::rewindMs)
        assertEquals(steps.sorted().distinct(), steps)
    }

    @Test fun `speed moves in steps of five hundredths within its limits`() {
        assertEquals(105, PlaybackSpeed.faster(100))
        assertEquals(50, PlaybackSpeed.slower(50))
        assertEquals(300, PlaybackSpeed.faster(300))
        assertEquals(115, PlaybackSpeed.snap(114))
    }

    @Test fun `sleep timer fades at the end`() {
        var t = SleepTimer(300_000, 30_000)
        assertEquals(1f, t.volume)
        t = t.tick(285_000)
        assertTrue(t.fading)
        assertEquals(0.5f, t.volume, 0.001f)
        assertEquals(1f, t.restart().volume)
        t = t.tick(20_000)
        assertTrue(t.finished)
        assertEquals(0f, t.volume)
        assertFalse(t.fading)
    }

    /** Feeds 50 samples a second, as the phone does. [at] gives the acceleration for a time in ms. */
    private fun MoveDetector.moves(ms: Long, from: Long = 0, at: (Long) -> Triple<Double, Double, Double>): Int =
        (from until from + ms step 20).count { t -> at(t - from).let { (x, y, z) -> onSample(t, x.toFloat(), y.toFloat(), z.toFloat()) } }

    /** Lies flat for a second, tilts by [degrees] within [ms], then stays like that. */
    private fun tilt(degrees: Double, ms: Long) = { t: Long ->
        val a = Math.toRadians(degrees * ((t - 1_000.0) / ms).coerceIn(0.0, 1.0))
        Triple(sin(a), 0.0, cos(a))
    }

    @Test fun `turning the phone counts once`() {
        assertEquals(1, MoveDetector().moves(5_000, at = tilt(60.0, 700)))
        assertEquals(1, MoveDetector().moves(5_000, at = tilt(180.0, 1_000)))
    }

    @Test fun `small and slow movements in bed do not count`() {
        assertEquals(0, MoveDetector().moves(5_000, at = tilt(25.0, 300)))
        assertEquals(0, MoveDetector().moves(20_000, at = tilt(90.0, 15_000)))
    }

    @Test fun `a light shake counts, a bump does not`() {
        val bump = { t: Long -> Triple(if (t in 1_000..1_060) 2.5 else 0.0, 0.0, 1.0) }
        assertEquals(0, MoveDetector().moves(5_000, at = bump))
        val shake = { t: Long -> Triple(if (t in 1_000..1_060 || t in 1_300..1_360) 1.3 else 0.0, 0.0, 1.0) }
        assertEquals(1, MoveDetector().moves(5_000, at = shake))
    }

    @Test fun `picking up the phone while the sensor was off is not a turn`() {
        val d = MoveDetector()
        d.moves(2_000) { Triple(0.0, 0.0, 1.0) }
        assertEquals(0, d.moves(2_000, from = 60_000) { Triple(0.0, 1.0, 0.0) })
    }

    @Test fun `backup survives a round trip and rejects other files`() {
        val b = Backup(createdAt = 1, books = listOf(BackupBook("a/b", "B", 5, 6, 125, listOf(BackupBookmark(1, "quote", 2)))))
        assertEquals(b, Backup.decode(b.encode()))
        assertThrows(IllegalArgumentException::class.java) { Backup.decode("{}") }
        assertThrows(IllegalArgumentException::class.java) { Backup.decode("not json") }
        assertThrows(IllegalArgumentException::class.java) { Backup.decode(b.copy(version = 99).encode()) }
    }
}
