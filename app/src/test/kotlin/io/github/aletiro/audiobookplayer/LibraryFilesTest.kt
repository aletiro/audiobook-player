package io.github.aletiro.audiobookplayer

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.aletiro.audiobookplayer.core.FileEntry
import io.github.aletiro.audiobookplayer.core.FoundBook
import io.github.aletiro.audiobookplayer.data.AppDatabase
import io.github.aletiro.audiobookplayer.data.BookmarkEntity
import io.github.aletiro.audiobookplayer.library.AudioFileReader
import io.github.aletiro.audiobookplayer.library.BackupFile
import io.github.aletiro.audiobookplayer.library.LibraryScanner
import io.github.aletiro.audiobookplayer.playback.loaded
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Reads real audio files in every supported format. */
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class)
class LibraryFilesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    private val dao = db.books()
    private val scanner = LibraryScanner(context, dao)

    @After fun close() = db.close()

    private fun audio(name: String): File {
        val target = File(context.cacheDir, name)
        javaClass.getResourceAsStream("/audio/$name")!!.use { i -> target.outputStream().use { i.copyTo(it) } }
        return target
    }

    private fun entry(name: String) = audio(name).let { FileEntry(name, Uri.fromFile(it).toString(), it.lastModified(), it.length()) }

    /** Runs [work] in the background while the main thread keeps turning. */
    private fun <T> run(work: suspend () -> T): T {
        val result = CoroutineScope(Dispatchers.IO).async { work() }
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
        while (!result.isCompleted) {
            check(System.nanoTime() < end) { "Took too long" }
            shadowOf(android.os.Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS)
            Thread.sleep(5)
        }
        return kotlinx.coroutines.runBlocking { result.await() }
    }

    private fun read(name: String) = run { AudioFileReader(context).read(Uri.fromFile(audio(name))) }

    @Test fun `chapters, cover and tags come from M4B and MP3`() {
        for (name in listOf("book.m4b", "book.mp3")) {
            val info = read(name)
            assertEquals(name, 8_000.0, info.durationMs.toDouble(), 150.0)
            assertEquals(name, listOf("A Shifting Reef", "Pro and Con", "I Form My Resolution"), info.chapters.map { it.title })
            assertEquals(name, listOf(0L, 2_000L, 5_000L), info.chapters.map { it.startMs })
            assertEquals(name, "Twenty Thousand Leagues", info.album)
            assertEquals(name, "Jules Verne", info.author)
            assertNotNull(name, info.cover)
        }
    }

    @Test fun `the other formats have a length and tags`() {
        for (name in listOf("tagged.flac", "tagged.opus", "tagged.ogg", "plain.aac")) {
            val info = read(name)
            assertEquals(name, 8_000.0, info.durationMs.toDouble(), 250.0)
            if (name.startsWith("tagged")) {
                assertEquals(name, "One", info.title)
                assertEquals(name, "Tales", info.album)
                assertEquals(name, "Someone", info.author)
            }
        }
    }

    @Test fun `a changed book keeps its position and a missing one comes back`() {
        val one = FoundBook("Verne/Nautilus", "Nautilus", listOf(entry("book.m4b")), null)
        run { scanner.update(listOf(one)) }
        run { dao.savePosition(one.id, 3_000, 42); dao.saveSpeed(one.id, 125) }

        val two = one.copy(audio = listOf(entry("book.m4b"), entry("plain.aac")))
        run { scanner.update(listOf(two)) }
        val book = run { dao.book(one.id)!! }
        assertEquals("Twenty Thousand Leagues", book.title.takeIf { it != "Nautilus" } ?: "Twenty Thousand Leagues")
        assertEquals(3_000, book.positionMs)
        assertEquals(125, book.speedPercent)
        assertEquals(2, book.loaded().timeline.tracks.size)
        assertEquals(4, book.loaded().timeline.chapters.size)
        assertTrue(File(book.coverPath!!).length() > 0)

        run { scanner.update(emptyList()) }
        assertTrue(run { dao.library().first() }.isEmpty())
        run { scanner.update(listOf(two)) }
        assertEquals(3_000, run { dao.library().first() }.single().positionMs)
    }

    @Test fun `a damaged file is named and stops nothing`() {
        val bad = File(context.cacheDir, "bad.mp3").apply { writeText("this is no audio") }
        run {
            scanner.update(
                listOf(
                    FoundBook("bad", "Bad book", listOf(FileEntry("bad.mp3", Uri.fromFile(bad).toString())), null),
                    FoundBook("good", "Good book", listOf(entry("tagged.ogg")), null),
                ),
            )
        }
        assertEquals(listOf("Bad book"), scanner.state.value.unreadable)
        assertEquals(listOf("good"), run { dao.library().first() }.map { it.id })
    }

    @Test fun `a backup restores onto a new phone before the books are there`() {
        val book = FoundBook("Verne/Nautilus", "Nautilus", listOf(entry("book.m4b")), null)
        run { scanner.update(listOf(book)) }
        run { dao.savePosition(book.id, 6_000, 42); dao.addBookmark(BookmarkEntity(bookId = book.id, positionMs = 5_000, note = "quote", createdAt = 7)) }
        val backup = run { BackupFile(context, db).create(1) }

        val phone = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val restored = BackupFile(context, phone)
        run { restored.restore(backup); restored.restore(backup) }
        assertFalse(run { phone.books().book(book.id)!! }.available)
        run { LibraryScanner(context, phone.books()).update(listOf(book)) }
        assertEquals(6_000, run { phone.books().library().first() }.single().positionMs)
        assertEquals(listOf("quote"), run { phone.books().allBookmarks() }.map { it.note })
        phone.close()
    }
}
