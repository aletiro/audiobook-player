package io.github.aletiro.audiobookplayer.playback

import io.github.aletiro.audiobookplayer.core.Night
import io.github.aletiro.audiobookplayer.core.NightRules
import io.github.aletiro.audiobookplayer.core.PlaybackSpeed
import io.github.aletiro.audiobookplayer.core.SleepTimer
import io.github.aletiro.audiobookplayer.core.SmartRewind
import io.github.aletiro.audiobookplayer.core.ClipSearch
import io.github.aletiro.audiobookplayer.data.AppSettings
import io.github.aletiro.audiobookplayer.data.HistoryKind
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface SleepChoice {
    data object Off : SleepChoice
    data class Minutes(val minutes: Int) : SleepChoice
    data object EndOfChapter : SleepChoice
}

data class PlayerState(
    val book: LoadedBook? = null,
    val positionMs: Long = 0,
    val playing: Boolean = false,
    val speedPercent: Int = 100,
    val sleep: SleepChoice = SleepChoice.Off,
    val timer: SleepTimer? = null,
    val nightMode: Boolean = false,
    val night: Night? = null,
    val error: String? = null,
)

data class StoredBook(val book: LoadedBook, val positionMs: Long, val speedPercent: Int, val lastPlayedAt: Long?)

interface PlaybackStore {
    suspend fun book(id: String): StoredBook?
    suspend fun savePosition(id: String, positionMs: Long, at: Long)
    suspend fun saveSpeed(id: String, percent: Int)
    suspend fun addHistory(id: String, at: Long, kind: HistoryKind, fromMs: Long, toMs: Long? = null)
    suspend fun settings(): AppSettings
    suspend fun updateSettings(change: (AppSettings) -> AppSettings)
}

interface Surroundings {
    fun now(): Long
    fun elapsed(): Long
    fun zone(): ZoneId
    fun inCar(): Boolean
}

/**
 * All decisions about playback, for the screens, the notification and the earbuds alike.
 * Must be used on the main thread.
 *
 * When night mode finds the listener asleep, the book is moved back at once, not at the next play.
 * So the right place is kept even if Android stops the app in between.
 */
class PlaybackEngine(
    private val deck: Deck,
    private val store: PlaybackStore,
    private val around: Surroundings,
    private val scope: CoroutineScope,
) : Deck.Listener {
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private var settings = AppSettings()
    private var ready = false
    private val setUp = Mutex()
    private val writes = Mutex()

    private var lastPausedAt: Long? = null
    private var chapterEnd: Long? = null
    private var clipLeftMs: Long? = null
    private var dayPlayedMs = 0L
    private var lastTick = 0L
    private var lastSave = 0L
    private var ticker: Job? = null

    init {
        deck.listener = this
    }

    fun onSettings(new: AppSettings) {
        // The night and the moon button are written only here, so the stored copy may be behind.
        settings = if (ready) new.copy(night = settings.night, nightOverride = settings.nightOverride) else new
        publish()
    }

    /** Loads the last book, and settles a night that was interrupted by the app being stopped. */
    suspend fun ensureReady() = setUp.withLock {
        if (ready) return@withLock
        settings = store.settings()
        ready = true
        settings.lastBookId?.let { loadStored(it) }
        val night = settings.night
        if (night != null && night.playing) {
            val pos = if (_state.value.book?.id == night.bookId) deck.positionMs else night.furthestPos
            val ended = night.cutOff(around.now(), pos)
            setNight(ended)
            if (_state.value.book?.id == night.bookId) ended.resumePos?.let { moveTo(it) }
        }
        refresh()
    }

    suspend fun load(bookId: String) {
        ensureReady()
        if (_state.value.book?.id == bookId) return
        pause()
        loadStored(bookId)
    }

    /** Reads the book again after its files changed, unless it is playing. */
    suspend fun reload(bookId: String) {
        if (_state.value.book?.id == bookId && !deck.on) loadStored(bookId)
    }

    private suspend fun loadStored(bookId: String) {
        val stored = store.book(bookId) ?: return
        lastPausedAt = stored.lastPlayedAt
        clipLeftMs = null
        dayPlayedMs = 0
        setSleep(SleepChoice.Off)
        deck.load(stored.book, stored.positionMs, stored.speedPercent)
        _state.value = _state.value.copy(book = stored.book, speedPercent = stored.speedPercent, error = null)
        settings = settings.copy(lastBookId = bookId)
        save { store.updateSettings { it.copy(lastBookId = bookId) } }
        publish()
    }

    /** Turns night mode off once it is over. Called when the app comes to the front. */
    fun refresh() {
        val night = settings.night
        val now = around.now()
        if (!deck.on && _state.value.nightMode && !isNight(now) && (night == null || NightRules.isOver(night, now))) {
            _state.value = _state.value.copy(nightMode = false, timer = null)
        } else if (!deck.on && !_state.value.nightMode && night != null && night.bookId == _state.value.book?.id &&
            !NightRules.isOver(night, now) && isNight(now)
        ) {
            _state.value = _state.value.copy(nightMode = true)
        }
        publish()
    }

    /** The night whose list should be shown now, if there is one. */
    fun morning(): Night? {
        val night = settings.night ?: return null
        val s = _state.value
        val show = !s.nightMode && (!deck.on || clipLeftMs != null) && night.hadSleep &&
            night.bookId == s.book?.id && NightRules.isOver(night, around.now())
        return night.takeIf { show }
    }

    fun toggle() = if (deck.on) pause() else play()

    fun play() {
        val book = _state.value.book ?: return
        if (deck.on && clipLeftMs == null) return
        if (clipLeftMs != null) stopClips()
        val now = around.now()
        var from = deck.positionMs
        if (from >= book.timeline.durationMs - 1_000) from = 0
        val rewind = lastPausedAt?.let { SmartRewind.rewindMs(now - it) } ?: 0

        if (isNight(now)) {
            val night = currentNight(book.id, now)
            val start = when {
                night.probablyAsleep -> night.resumePos ?: from
                else -> (night.resumePos ?: from) - rewind
            }.coerceAtLeast(0)
            moveTo(start)
            setNight(night.play(now, start))
            startNightTimer()
            log(HistoryKind.PLAY, start)
        } else {
            if (_state.value.nightMode) _state.value = _state.value.copy(nightMode = false, timer = null)
            val start = (from - rewind).coerceAtLeast(0)
            moveTo(start)
            log(HistoryKind.PLAY, start)
        }
        dayPlayedMs = 0
        startDeck()
    }

    fun pause() {
        if (clipLeftMs != null) return stopClips()
        if (!deck.on) return
        val pos = deck.positionMs
        deck.pause()
        if (_state.value.nightMode) settings.night?.let { setNight(it.paused(around.now(), pos)) }
        log(HistoryKind.PAUSE, pos)
        stopped()
    }

    fun skip(deltaMs: Long) = move(here() + deltaMs, HistoryKind.SKIP)
    fun scrubTo(positionMs: Long) = move(positionMs, HistoryKind.SCRUB)
    fun toChapter(startMs: Long) = move(startMs, HistoryKind.CHAPTER)

    /** From a bookmark or the history. */
    fun jumpTo(positionMs: Long) = move(positionMs, HistoryKind.JUMP)

    private fun here() = if (clipLeftMs != null) settings.night?.resumePos ?: deck.positionMs else deck.positionMs

    private fun move(target: Long, kind: HistoryKind) {
        val book = _state.value.book ?: return
        if (clipLeftMs != null) stopClips()
        val from = deck.positionMs
        val to = target.coerceIn(0, book.timeline.durationMs)
        if (_state.value.nightMode) {
            settings.night?.let { setNight(it.seek(around.now(), from, to)) }
            if (deck.on) startNightTimer()
        }
        moveTo(to)
        if (chapterEnd != null) startChapterTimer()
        log(kind, from, to)
        savePosition()
        publish()
    }

    /** Night mode: "I heard this already". Jumps ahead a minute, and plays if it was stopped. */
    fun heard() {
        val book = _state.value.book ?: return
        val now = around.now()
        if (!_state.value.nightMode && !isNight(now)) return skip(NEXT_MS)
        val night = currentNight(book.id, now)
        val from = if (deck.on) deck.positionMs else night.resumePos ?: deck.positionMs
        val to = (from + Night.HEARD_JUMP_MS).coerceAtMost((book.timeline.durationMs - 1_000).coerceAtLeast(from))
        setNight(night.heard(now, from, to))
        moveTo(to)
        log(HistoryKind.SKIP, from, to)
        startNightTimer()
        startDeck()
    }

    /** "Next" on the earbuds. */
    fun next() {
        val timer = _state.value.timer
        when {
            _state.value.nightMode || isNight(around.now()) -> heard()
            deck.on && timer != null && timer.fading -> extendTimer()
            else -> skip(NEXT_MS)
        }
    }

    /** "Previous" on the earbuds. */
    fun previous() = skip(-BACK_MS)

    /** The phone was turned or shaken, or steps: the listener is awake. Returns true if it changed something. */
    fun awake(): Boolean {
        val timer = _state.value.timer
        if (!deck.on || timer == null || clipLeftMs != null) return false
        // Putting the phone down after pressing play is no news, and the timer is still full.
        if (timer.durationMs - timer.leftMs < JUST_STARTED_MS) return false
        // Only near the end of the chapter does this ask for another one.
        if (chapterEnd != null && timer.leftMs > CHAPTER_ENDS_SOON_MS) return false
        if (_state.value.nightMode) {
            settings.night?.let { setNight(it.stillAwake(around.now(), deck.positionMs)) }
            startNightTimer()
        } else {
            extendTimer()
        }
        publish()
        return true
    }

    private fun extendTimer() {
        if (chapterEnd != null) startChapterTimer(skipCurrent = true)
        else _state.value = _state.value.copy(timer = _state.value.timer?.restart())
        applyVolume()
        publish()
    }

    fun setSpeed(percent: Int) {
        val book = _state.value.book ?: return
        val speed = PlaybackSpeed.snap(percent)
        deck.setSpeed(speed)
        _state.value = _state.value.copy(speedPercent = speed)
        save { store.saveSpeed(book.id, speed) }
        publish()
    }

    fun setSleep(choice: SleepChoice) {
        chapterEnd = null
        _state.value = _state.value.copy(
            sleep = choice,
            timer = when (choice) {
                is SleepChoice.Minutes -> SleepTimer(choice.minutes * 60_000L, settings.fadeSeconds * 1_000L)
                else -> null
            },
        )
        if (choice == SleepChoice.EndOfChapter) startChapterTimer()
        applyVolume()
        publish()
    }

    /** The moon button. */
    fun toggleNight() {
        val now = around.now()
        val on = !_state.value.nightMode
        val override = NightRules.override(on, now, around.zone(), settings.sleepHours)
        settings = settings.copy(nightOverride = override)
        save { store.updateSettings { it.copy(nightOverride = override) } }
        if (on) {
            setSleep(SleepChoice.Off)
            _state.value = _state.value.copy(nightMode = true)
            val book = _state.value.book
            if (deck.on && book != null) {
                setNight(currentNight(book.id, now).play(now, deck.positionMs))
                startNightTimer()
            }
        } else {
            _state.value = _state.value.copy(nightMode = false, timer = null)
            val night = settings.night
            // Switched off while stopped after a sleep: the list helps right now.
            setNight(if (!deck.on && night != null && night.hadSleep) night.copy(endsAt = now) else null)
            applyVolume()
        }
        publish()
    }

    /** The choice from the morning list. */
    fun continueFrom(positionMs: Long) {
        clipLeftMs = null
        deck.pause()
        val from = settings.night?.resumePos ?: deck.positionMs
        setNight(null)
        moveTo(positionMs)
        lastPausedAt = null
        log(HistoryKind.JUMP, from, positionMs)
        play()
    }

    fun playClip(atMs: Long) {
        deck.setVolume(1f)
        deck.seekTo(atMs)
        clipLeftMs = ClipSearch.CLIP_MS
        deck.play()
        startTicker()
        publish()
    }

    private fun stopClips() {
        clipLeftMs = null
        deck.pause()
        settings.night?.resumePos?.let { deck.seekTo(it) }
        publish()
    }

    // --- Deck events -------------------------------------------------------------------------

    override fun onChanged() {
        if (deck.on) startTicker()
        publish()
    }

    override fun onCutOff() {
        if (clipLeftMs != null) return stopClips()
        asleepOr(HistoryKind.CUT_OFF) { night, now, pos -> night.cutOff(now, pos) }
    }

    override fun onEnded() {
        if (clipLeftMs != null) return stopClips()
        deck.pause()
        asleepOr(HistoryKind.FINISHED) { night, now, pos -> night.cutOff(now, pos) }
    }

    override fun onError(message: String) {
        clipLeftMs = null
        deck.pause()
        asleepOr(HistoryKind.CUT_OFF) { night, now, pos -> night.cutOff(now, pos) }
        _state.value = _state.value.copy(error = message)
    }

    private fun timerRanOut() {
        deck.pause()
        asleepOr(HistoryKind.TIMER) { night, now, pos -> night.timerRanOut(now, pos) }
        if (!_state.value.nightMode) setSleep(SleepChoice.Off)
    }

    /** The sound stopped without the listener. At night, the book returns to where they were awake. */
    private fun asleepOr(kind: HistoryKind, end: (Night, Long, Long) -> Night) {
        val pos = deck.positionMs
        val night = settings.night
        if (_state.value.nightMode && night != null && night.playing) {
            val ended = end(night, around.now(), pos)
            setNight(ended)
            val back = ended.resumePos ?: pos
            moveTo(back)
            log(kind, pos, back)
        } else {
            log(kind, pos)
        }
        stopped()
    }

    // --- Ticking -----------------------------------------------------------------------------

    private fun startDeck() {
        applyVolume()
        deck.play()
        startTicker()
        publish()
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        lastTick = around.elapsed()
        ticker = scope.launch {
            while (isActive && deck.on) {
                delay(TICK_MS)
                tick()
            }
        }
    }

    internal fun tick() {
        val now = around.elapsed()
        val passed = now - lastTick
        lastTick = now
        if (!deck.on || !deck.sounding) return publish()

        clipLeftMs?.let { left ->
            clipLeftMs = left - passed
            if (left - passed <= 0) {
                deck.pause()
                // Not null yet: the search isn't finished, only this clip.
                clipLeftMs = 0
            }
            return publish()
        }

        val end = chapterEnd
        val timer = _state.value.timer
        if (timer != null) {
            val next = if (end != null) {
                timer.copy(leftMs = realTime(end - deck.positionMs))
            } else {
                timer.tick(passed)
            }
            _state.value = _state.value.copy(timer = next)
            applyVolume()
            if (next.finished) return timerRanOut()
        }

        if (!_state.value.nightMode && settings.night != null) {
            dayPlayedMs += passed
            // Listening on by day settles where the book is, so the list has done its job.
            if (dayPlayedMs > DAY_SETTLED_MS) setNight(null)
        }
        if (now - lastSave > SAVE_EVERY_MS) savePosition()
        publish()
    }

    private fun startNightTimer() {
        chapterEnd = null
        _state.value = _state.value.copy(
            nightMode = true,
            sleep = SleepChoice.Off,
            timer = SleepTimer(settings.nightMinutes * 60_000L, settings.fadeSeconds * 1_000L),
        )
        applyVolume()
    }

    private fun startChapterTimer(skipCurrent: Boolean = false) {
        val timeline = _state.value.book?.timeline ?: return
        val current = timeline.chapterAt(deck.positionMs) ?: return
        val chapter = if (skipCurrent) timeline.chapters.getOrNull(current.index + 1) ?: current else current
        chapterEnd = chapter.endMs
        val left = realTime(chapter.endMs - deck.positionMs).coerceAtLeast(1)
        _state.value = _state.value.copy(timer = SleepTimer(left, settings.fadeSeconds * 1_000L))
    }

    private fun realTime(bookMs: Long) = bookMs.coerceAtLeast(0) * 100 / _state.value.speedPercent

    private fun applyVolume() = deck.setVolume(_state.value.timer?.volume ?: 1f)

    // --- Helpers -----------------------------------------------------------------------------

    private fun isNight(now: Long) = NightRules.isNight(
        now, around.zone(), settings.sleepHours, settings.autoNight, around.inCar(), settings.nightOverride,
    )

    private fun currentNight(bookId: String, now: Long): Night =
        settings.night?.takeIf { it.bookId == bookId && !NightRules.isOver(it, now) } ?: Night(
            bookId,
            startedAt = now,
            endsAt = settings.sleepHours.endOfWindow(Instant.ofEpochMilli(now), around.zone())?.toEpochMilli(),
        )

    private fun setNight(night: Night?) {
        if (settings.night == night) return
        settings = settings.copy(night = night)
        save { store.updateSettings { it.copy(night = night) } }
    }

    private fun moveTo(positionMs: Long) {
        if (deck.positionMs != positionMs) deck.seekTo(positionMs)
    }

    private fun stopped() {
        lastPausedAt = around.now()
        savePosition()
        publish()
    }

    private fun savePosition() {
        val book = _state.value.book ?: return
        lastSave = around.elapsed()
        val pos = deck.positionMs
        val now = around.now()
        save { store.savePosition(book.id, pos, now) }
    }

    private fun log(kind: HistoryKind, from: Long, to: Long? = null) {
        val book = _state.value.book ?: return
        val now = around.now()
        save { store.addHistory(book.id, now, kind, from, to) }
    }

    /** Writes happen in the order they were asked for. */
    private fun save(write: suspend () -> Unit) {
        scope.launch { writes.withLock { write() } }
    }

    private fun publish() {
        _state.value = _state.value.copy(
            positionMs = deck.positionMs,
            playing = deck.on,
            night = settings.night,
            error = _state.value.error.takeUnless { deck.sounding },
        )
    }

    companion object {
        const val TICK_MS = 250L
        const val JUST_STARTED_MS = 15_000L
        const val CHAPTER_ENDS_SOON_MS = 60_000L
        const val NEXT_MS = 30_000L
        const val BACK_MS = 30_000L
        private const val SAVE_EVERY_MS = 5_000L
        private const val DAY_SETTLED_MS = 2 * 60_000L
    }
}
