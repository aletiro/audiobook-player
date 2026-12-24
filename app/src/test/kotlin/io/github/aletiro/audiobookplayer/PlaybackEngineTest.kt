package io.github.aletiro.audiobookplayer

import io.github.aletiro.audiobookplayer.core.AudioTrack
import io.github.aletiro.audiobookplayer.core.BookTimeline
import io.github.aletiro.audiobookplayer.core.ChapterMark
import io.github.aletiro.audiobookplayer.data.AppSettings
import io.github.aletiro.audiobookplayer.data.HistoryKind
import io.github.aletiro.audiobookplayer.playback.Deck
import io.github.aletiro.audiobookplayer.playback.LoadedBook
import io.github.aletiro.audiobookplayer.playback.PlaybackEngine
import io.github.aletiro.audiobookplayer.playback.PlaybackStore
import io.github.aletiro.audiobookplayer.playback.SleepChoice
import io.github.aletiro.audiobookplayer.playback.StoredBook
import io.github.aletiro.audiobookplayer.playback.Surroundings
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SEC = 1_000L
private const val MIN = 60 * SEC

/** Lives a night in virtual time: the deck, the clock and the timers all move together. */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackEngineTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val timeline = BookTimeline(
        listOf(AudioTrack("a", "Book", 600 * MIN, List(20) { ChapterMark("Part $it", it * 30 * MIN) })),
    )

    private inner class World(val scope: TestScope, hour: Int, minute: Int = 0, settings: AppSettings = AppSettings(lastBookId = "b")) {
        val start = LocalDateTime.of(2026, 12, 23, hour, minute).atZone(zone).toInstant().toEpochMilli()
        val deck = FakeDeck { scope.testScheduler.currentTime }
        val store = FakeStore(settings, StoredBook(LoadedBook("b", "Book", null, null, timeline), 100 * MIN, 100, null))
        var car = false
        val around = object : Surroundings {
            override fun now() = start + scope.testScheduler.currentTime
            override fun elapsed() = scope.testScheduler.currentTime
            override fun zone() = zone
            override fun inCar() = car
        }
        var engine = engine()
        val state get() = engine.state.value

        fun engine() = PlaybackEngine(deck, store, around, CoroutineScope(scope.backgroundScope.coroutineContext))
        fun pass(ms: Long) = scope.run { advanceTimeBy(ms); runCurrent() }

        /** Android stops the app, and a button starts it again. */
        suspend fun restart() {
            pass(1)
            deck.kill()
            engine = engine()
            engine.ensureReady()
        }
    }

    private fun world(hour: Int, minute: Int = 0, settings: AppSettings = AppSettings(lastBookId = "b"), test: suspend World.() -> Unit) =
        runTest(StandardTestDispatcher()) {
            World(this, hour, minute, settings).apply { engine.ensureReady(); test() }
        }

    @Test fun `falling asleep again and again keeps the place`() = world(23) {
        repeat(4) {
            engine.play()
            assertTrue(state.nightMode)
            assertEquals(100 * MIN, deck.positionMs)
            pass(5 * MIN + SEC)
            assertFalse(state.playing)
            assertEquals(100 * MIN, deck.positionMs)
            pass(15 * MIN)
        }
        assertEquals(100 * MIN, store.position)
        assertEquals(4, store.history.count { it == HistoryKind.TIMER })
    }

    @Test fun `the place survives Android stopping the app after the timer`() = world(23) {
        engine.play()
        pass(5 * MIN + SEC)
        restart()
        assertEquals(100 * MIN, deck.positionMs)
        assertTrue(state.nightMode)
        engine.play()
        assertEquals(100 * MIN, deck.positionMs)
        assertNotNull(state.timer)
    }

    @Test fun `the place survives Android stopping the app while playing`() = world(23) {
        engine.play()
        pass(3 * MIN)
        restart()
        assertEquals(100 * MIN, deck.positionMs)
        assertTrue(state.night!!.probablyAsleep)
    }

    @Test fun `pausing at night carries on from there`() = world(23) {
        engine.play()
        pass(2 * MIN)
        engine.pause()
        pass(10 * MIN)
        engine.play()
        assertTrue(deck.positionMs in 102 * MIN - 10 * SEC..102 * MIN - 2 * SEC)
        pass(5 * MIN + SEC)
        assertTrue(deck.positionMs in 102 * MIN - 10 * SEC..102 * MIN - 2 * SEC)
    }

    @Test fun `next at night jumps a minute, also when stopped`() = world(23) {
        engine.play()
        pass(5 * MIN + SEC)
        engine.next()
        assertTrue(state.playing)
        assertEquals(101 * MIN, deck.positionMs)
        pass(5 * MIN + SEC)
        assertEquals(101 * MIN, deck.positionMs)
    }

    @Test fun `a shake keeps what was heard and restarts the timer`() = world(23) {
        engine.play()
        pass(4 * MIN)
        assertTrue(engine.awake())
        pass(4 * MIN)
        assertTrue(state.playing)
        pass(1 * MIN + SEC)
        assertFalse(state.playing)
        assertEquals((104 * MIN).toDouble(), deck.positionMs.toDouble(), 500.0)
    }

    @Test fun `putting the phone down after pressing play does not count`() = world(23) {
        engine.play()
        pass(8 * SEC)
        assertFalse(engine.awake())
        pass(5 * MIN)
        assertFalse(state.playing)
        assertEquals(100 * MIN, deck.positionMs)
    }

    @Test fun `moving the phone asks for another chapter only near the end`() = world(14) {
        engine.setSleep(SleepChoice.EndOfChapter)
        engine.play()
        pass(30 * SEC)
        val left = state.timer!!.leftMs
        assertTrue(left > MIN)
        assertFalse(engine.awake())
        pass(left - 20 * SEC)
        assertTrue(engine.awake())
        assertTrue(state.timer!!.leftMs > MIN)
    }

    @Test fun `losing the earbuds at night goes back`() = world(23) {
        engine.play()
        pass(3 * MIN)
        deck.cutOff()
        assertEquals(100 * MIN, deck.positionMs)
        assertEquals(HistoryKind.CUT_OFF, store.history.also { pass(1) }.last())
    }

    @Test fun `the volume fades and returns`() = world(23) {
        engine.play()
        pass(4 * MIN)
        assertEquals(1f, deck.loudness)
        pass(45 * SEC)
        assertEquals(0.5f, deck.loudness, 0.05f)
        pass(20 * SEC)
        engine.play()
        assertEquals(1f, deck.loudness)
    }

    @Test fun `by day there is no timer and no going back`() = world(14) {
        engine.play()
        pass(30 * MIN)
        assertTrue(state.playing)
        assertFalse(state.nightMode)
        deck.cutOff()
        assertEquals(130 * MIN, deck.positionMs)
    }

    @Test fun `in the car night mode stays off`() = world(23) {
        car = true
        engine.play()
        assertFalse(state.nightMode)
    }

    @Test fun `the moon button works for a nap and for a late evening`() = world(14) {
        engine.toggleNight()
        engine.play()
        pass(5 * MIN + SEC)
        assertEquals(100 * MIN, deck.positionMs)
        engine.play()
        pass(MIN)
        engine.toggleNight()
        assertTrue(state.playing)
        assertNull(state.timer)
        pass(20 * MIN)
        assertTrue(state.playing)
        assertEquals(121 * MIN, deck.positionMs)
    }

    @Test fun `the list appears when the sleep hours are over`() = world(23) {
        engine.play()
        pass(5 * MIN + SEC)
        assertNull(engine.morning())
        pass(9 * 60 * MIN)
        engine.refresh()
        assertFalse(state.nightMode)
        val night = engine.morning()
        assertEquals(1, night!!.stretches.size)
        engine.playClip(102 * MIN)
        pass(9 * SEC)
        assertFalse(state.playing)
        assertNotNull(engine.morning())
        engine.continueFrom(102 * MIN)
        assertTrue(state.playing)
        assertEquals(102 * MIN, deck.positionMs)
        assertNull(engine.morning())
        assertNull(state.timer)
    }

    @Test fun `playing from the earbuds in the morning starts at the last sign of being awake`() = world(23) {
        engine.play()
        pass(5 * MIN + SEC)
        pass(9 * 60 * MIN)
        engine.play()
        assertFalse(state.nightMode)
        assertEquals((100 * MIN).toDouble(), deck.positionMs.toDouble(), 10_000.0)
        pass(3 * MIN)
        engine.pause()
        assertNull(engine.morning())
    }

    @Test fun `a night without sleep shows no list`() = world(23) {
        engine.play()
        pass(2 * MIN)
        engine.pause()
        pass(9 * 60 * MIN)
        engine.refresh()
        assertNull(engine.morning())
    }

    @Test fun `resuming after a pause rewinds`() = world(14) {
        engine.play()
        pass(MIN)
        engine.pause()
        pass(60 * MIN)
        engine.play()
        assertEquals(101 * MIN - 10 * SEC, deck.positionMs)
    }

    @Test fun `the daytime timer stops once and can end with the chapter`() = world(14) {
        engine.setSleep(SleepChoice.Minutes(15))
        engine.play()
        pass(15 * MIN + SEC)
        assertFalse(state.playing)
        assertEquals((115 * MIN).toDouble(), deck.positionMs.toDouble(), 500.0)
        assertEquals(SleepChoice.Off, state.sleep)
        engine.setSpeed(200)
        engine.setSleep(SleepChoice.EndOfChapter)
        engine.play()
        pass(3 * MIN)
        assertFalse(state.playing)
        assertEquals((120 * MIN).toDouble(), deck.positionMs.toDouble(), 1_000.0)
    }

    @Test fun `next during the daytime fade extends the timer`() = world(14) {
        engine.setSleep(SleepChoice.Minutes(5))
        engine.play()
        pass(4 * MIN + 45 * SEC)
        val before = deck.positionMs
        engine.next()
        assertEquals(before, deck.positionMs)
        assertEquals(5 * MIN, state.timer!!.leftMs)
        engine.next()
        assertEquals(before + 30 * SEC, deck.positionMs)
    }

    @Test fun `an unplugged deck reports the error`() = world(14) {
        engine.play()
        deck.listener!!.onError("Can't play")
        assertFalse(state.playing)
        assertEquals("Can't play", state.error)
    }
}

private class FakeDeck(private val time: () -> Long) : Deck {
    private var base = 0L
    private var since: Long? = null
    private var speed = 100
    var loudness = 1f
    override var listener: Deck.Listener? = null
    override val on get() = since != null
    override val sounding get() = on
    override val positionMs get() = base + (since?.let { (time() - it) * speed / 100 } ?: 0)

    override fun load(book: LoadedBook, positionMs: Long, speedPercent: Int) { since = null; base = positionMs; speed = speedPercent }
    override fun play() { if (since == null) since = time(); listener?.onChanged() }
    override fun pause() { base = positionMs; since = null; listener?.onChanged() }
    override fun seekTo(positionMs: Long) { base = positionMs; if (since != null) since = time() }
    override fun setVolume(volume: Float) { loudness = volume }
    override fun setSpeed(percent: Int) { seekTo(positionMs); speed = percent }
    fun cutOff() { base = positionMs; since = null; listener?.onCutOff() }
    fun kill() { listener = null; since = null; base = 0 }
}

private class FakeStore(private var settings: AppSettings, private var stored: StoredBook) : PlaybackStore {
    val history = mutableListOf<HistoryKind>()
    val position get() = stored.positionMs
    override suspend fun book(id: String) = stored.takeIf { it.book.id == id }
    override suspend fun savePosition(id: String, positionMs: Long, at: Long) { stored = stored.copy(positionMs = positionMs, lastPlayedAt = at) }
    override suspend fun saveSpeed(id: String, percent: Int) { stored = stored.copy(speedPercent = percent) }
    override suspend fun addHistory(id: String, at: Long, kind: HistoryKind, fromMs: Long, toMs: Long?) { history += kind }
    override suspend fun settings() = settings
    override suspend fun updateSettings(change: (AppSettings) -> AppSettings) { settings = change(settings) }
}
