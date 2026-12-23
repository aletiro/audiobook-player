package io.github.aletiro.audiobookplayer

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.aletiro.audiobookplayer.core.AudioTrack
import io.github.aletiro.audiobookplayer.core.BookTimeline
import io.github.aletiro.audiobookplayer.core.ChapterMark
import io.github.aletiro.audiobookplayer.core.Night
import io.github.aletiro.audiobookplayer.core.SleepTimer
import io.github.aletiro.audiobookplayer.data.AppSettings
import io.github.aletiro.audiobookplayer.data.BookEntity
import io.github.aletiro.audiobookplayer.data.BookmarkEntity
import io.github.aletiro.audiobookplayer.data.HistoryEntity
import io.github.aletiro.audiobookplayer.data.HistoryKind
import io.github.aletiro.audiobookplayer.library.ScanState
import io.github.aletiro.audiobookplayer.playback.LoadedBook
import io.github.aletiro.audiobookplayer.playback.PlayerState
import io.github.aletiro.audiobookplayer.ui.AppTheme
import io.github.aletiro.audiobookplayer.ui.Black
import io.github.aletiro.audiobookplayer.ui.BookLogActions
import io.github.aletiro.audiobookplayer.ui.BookLogScreen
import io.github.aletiro.audiobookplayer.ui.LibraryActions
import io.github.aletiro.audiobookplayer.ui.LibraryScreen
import io.github.aletiro.audiobookplayer.ui.Light
import io.github.aletiro.audiobookplayer.ui.MorningActions
import io.github.aletiro.audiobookplayer.ui.MorningScreen
import io.github.aletiro.audiobookplayer.ui.NightScreen
import io.github.aletiro.audiobookplayer.ui.Palette
import io.github.aletiro.audiobookplayer.ui.PlayerActions
import io.github.aletiro.audiobookplayer.ui.PlayerScreen
import io.github.aletiro.audiobookplayer.ui.SettingsActions
import io.github.aletiro.audiobookplayer.ui.SettingsScreen
import io.github.aletiro.audiobookplayer.ui.UpdateActions
import io.github.aletiro.audiobookplayer.ui.UpdateBanner
import io.github.aletiro.audiobookplayer.update.Release
import io.github.aletiro.audiobookplayer.update.UpdateState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws every screen at the size of a Pixel 7a into build/screenshots, and presses the main buttons. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, qualifiers = "w412dp-h892dp-420dpi")
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val min = 60_000L
    private val timeline = BookTimeline(
        listOf(AudioTrack("a", "Book", 720 * min, List(30) { ChapterMark(if (it == 10) "The Nautilus" else "Part ${it + 1}", it * 24 * min) })),
    )
    private val book = LoadedBook("b", "Twenty Thousand Leagues Under the Sea", "Jules Verne", null, timeline)
    private val at = 10 * 24 * min + 8 * min + 12_000
    private val day = PlayerState(book, at, playing = true, speedPercent = 115)
    private fun time(t: Long) = "%02d:%02d".format((23 + t / min / 60) % 24, t / min % 60)

    private fun show(name: String, palette: Palette, content: @Composable () -> Unit) {
        rule.setContent { AppTheme(palette, content) }
        shoot(name)
    }

    private fun shoot(name: String) {
        rule.waitForIdle()
        val file = File("build/screenshots/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun playerBlack() {
        val pressed = mutableListOf<String>()
        show("player-black", Black) {
            PlayerScreen(day, true, false, object : PlayerActions {
                override fun toggle() { pressed += "toggle" }
                override fun skip(ms: Long) { pressed += "$ms" }
                override fun scrubTo(ms: Long) { pressed += "scrub" }
                override fun lock(locked: Boolean) { pressed += "lock $locked" }
                override fun speed(percent: Int) { pressed += "speed $percent" }
            })
        }
        rule.onNodeWithContentDescription("Position in chapter").assertIsNotEnabled().performClick()
        rule.onNodeWithContentDescription("Pause").performClick()
        rule.onNodeWithContentDescription("Back 10 seconds").performClick()
        rule.onNodeWithText("Bar locked").performClick()
        rule.onNodeWithText("Speed").performClick()
        rule.onNodeWithContentDescription("Faster").performClick()
        assertEquals(listOf("toggle", "-10000", "lock false", "speed 120"), pressed)
    }

    @Test fun playerLight() = show("player-light", Light) { PlayerScreen(day.copy(playing = false), false, true, object : PlayerActions {}) }

    @Test @Config(qualifiers = "w360dp-h560dp-320dpi", fontScale = 1.5f)
    fun playerSmallWithLargeText() {
        show("player-small-large-text", Light) { PlayerScreen(day, true, false, object : PlayerActions {}) }
        rule.onNodeWithText("Night").performScrollTo()
        shoot("player-small-large-text-scrolled")
    }

    private val night = Night("b", 0, 480 * min)
    private val nightPalette = io.github.aletiro.audiobookplayer.ui.Night

    @Test fun nightPlaying() {
        var heard = 0
        show("night-playing", nightPalette) {
            NightScreen(
                PlayerState(book, at, true, timer = SleepTimer(5 * min, 30_000, 272_000), nightMode = true, night = night.play(0, at)),
                "00:05", null, object : PlayerActions { override fun heard() { heard++ } },
            )
        }
        rule.onNodeWithText("I heard this already").performClick()
        assertEquals(1, heard)
    }

    @Test fun nightStopped() = show("night-stopped", nightPalette) {
        NightScreen(
            PlayerState(book, at, false, nightMode = true, night = night.play(65 * min, at).timerRanOut(70 * min, at + 5 * min)),
            "03:40", "00:10", object : PlayerActions {},
        )
    }

    private val slept = night
        .play(10 * min, at).timerRanOut(15 * min, at + 5 * min)
        .heard(31 * min, at, at + 2 * min).timerRanOut(36 * min, at + 7 * min)
        .play(65 * min, at + 2 * min).timerRanOut(70 * min, at + 7 * min)
        .play(277 * min, at + 2 * min).paused(280 * min, at + 4 * min + 40_000)
        .play(355 * min, at + 4 * min + 40_000).timerRanOut(360 * min, at + 9 * min)

    @Test fun morningBlack() {
        val chosen = mutableListOf<Long>()
        show("morning-black", Black) {
            MorningScreen(slept, timeline, false, ::time, object : MorningActions { override fun continueFrom(ms: Long) { chosen += ms } })
        }
        rule.onNodeWithText("Continue from 12:52 in chapter 11").performClick()
        rule.onNodeWithText("23:10").performClick()
        rule.onNodeWithText("Continue from 8:12 in chapter 11").performClick()
        assertEquals(listOf(at + 4 * min + 40_000, at), chosen)
    }

    @Test fun morningLight() {
        show("morning-light", Light) { MorningScreen(slept, timeline, true, ::time, object : MorningActions {}) }
        rule.onNodeWithText("Not sure? Play short clips").performClick()
        shoot("morning-clips")
        repeat(4) { if (runCatching { rule.onNodeWithText("Yes, I remember").performClick() }.isFailure) return }
        rule.onNodeWithText("Found your place").assertExists()
    }

    @Test fun library() {
        fun entity(id: String, title: String, author: String?, pos: Long) =
            BookEntity(id, title, author, null, 720 * min, "[]", "", true, 0, pos, null)
        show("library-light", Light) {
            LibraryScreen(
                listOf(entity("1", book.title, "Jules Verne", at), entity("2", "Emma", "Jane Austen", 0), entity("3", "The Time Machine", "H. G. Wells", 720 * min)),
                true, ScanState(),
                { UpdateBanner(UpdateState.Available(Release(12, "1.0.12", "https://x", null)), 0, object : UpdateActions {}) },
                object : LibraryActions {},
            )
        }
    }

    @Test fun libraryEmpty() = show("library-first-start", Black) { LibraryScreen(emptyList(), false, ScanState(), {}, object : LibraryActions {}) }

    @Test fun settings() = show("settings-light", Light) { SettingsScreen(AppSettings(), "Audiobooks", null, "1.0.0", object : SettingsActions {}) }

    @Test fun bookmarksAndHistory() {
        show("bookmarks-black", Black) {
            BookLogScreen(
                book.title, timeline,
                listOf(BookmarkEntity(1, "b", at, "Captain Nemo introduces himself", 0), BookmarkEntity(2, "b", at + 60 * min, "", 0)),
                listOf(HistoryEntity(1, "b", 5 * min, HistoryKind.TIMER, at + 5 * min, at), HistoryEntity(2, "b", 0, HistoryKind.PLAY, at)),
                ::time, object : BookLogActions {},
            )
        }
        rule.onNodeWithText("History").performClick()
        shoot("history-black")
    }
}
