package io.github.aletiro.audiobookplayer.core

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

    @Test fun `a shake is several strong movements, a bump is not`() {
        val d = ShakeDetector()
        assertFalse(d.onSample(0, 0f, 0f, 3f))
        assertFalse(d.onSample(50, 0f, 0f, 1f))
        assertFalse(d.onSample(5_000, 0f, 0f, 3f))
        d.onSample(5_050, 0f, 0f, 1f)
        assertFalse(d.onSample(5_300, 2.5f, 0f, 1f))
        d.onSample(5_350, 0f, 0f, 1f)
        assertTrue(d.onSample(5_600, 2.5f, 0f, 1f))
    }

    @Test fun `backup survives a round trip and rejects other files`() {
        val b = Backup(createdAt = 1, books = listOf(BackupBook("a/b", "B", 5, 6, 125, listOf(BackupBookmark(1, "quote", 2)))))
        assertEquals(b, Backup.decode(b.encode()))
        assertThrows(IllegalArgumentException::class.java) { Backup.decode("{}") }
        assertThrows(IllegalArgumentException::class.java) { Backup.decode("not json") }
        assertThrows(IllegalArgumentException::class.java) { Backup.decode(b.copy(version = 99).encode()) }
    }
}
