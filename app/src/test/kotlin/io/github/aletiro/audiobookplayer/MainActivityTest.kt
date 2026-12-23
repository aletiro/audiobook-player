package io.github.aletiro.audiobookplayer

import android.content.ComponentName
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.aletiro.audiobookplayer.core.AudioTrack
import io.github.aletiro.audiobookplayer.data.BookEntity
import io.github.aletiro.audiobookplayer.playback.PlaybackService
import io.github.aletiro.audiobookplayer.playback.encodeTracks
import kotlinx.coroutines.launch
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Runs the whole app. An open screen has to follow every change, not only show what was true when it opened. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w412dp-h892dp-420dpi")
class MainActivityTest {
    /** Robolectric can't connect to the playback service. The screens get everything from the engine. */
    @get:Rule(order = 0) val noService = object : ExternalResource() {
        override fun before() {
            val app = ApplicationProvider.getApplicationContext<App>()
            shadowOf(app).declareComponentUnbindable(ComponentName(app, PlaybackService::class.java))
        }
    }
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()

    private fun waitFor(text: String) = rule.waitUntil(10_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @Test fun openScreensFollowChanges() {
        val app = rule.activity.app
        waitFor("Where are your audiobooks?")

        app.change { it.copy(folder = "content://books/tree/books") }
        rule.waitUntil(20_000) { rule.onAllNodesWithText("Where are your audiobooks?").fetchSemanticsNodes().isEmpty() }

        val hour = 60 * 60_000L
        app.scope.launch {
            app.db.books().save(
                BookEntity("nautilus", "Nautilus", "Jules Verne", null, hour, encodeTracks(listOf(AudioTrack("content://books/1", "One", hour))), "1", true, 0),
            )
        }
        waitFor("Nautilus")
        rule.onNodeWithText("Nautilus").performClick()

        waitFor("Night")
        rule.onNodeWithText("Night").performClick()
        waitFor("Night mode on")
        rule.onNodeWithText("Night mode on").performClick()
        waitFor("Night")
    }
}
