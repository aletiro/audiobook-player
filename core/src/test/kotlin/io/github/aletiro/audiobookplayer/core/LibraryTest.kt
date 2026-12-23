package io.github.aletiro.audiobookplayer.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryTest {
    private fun f(vararg names: String) = names.map { FileEntry(it, "uri:$it") }

    @Test fun `each folder is a book and discs are joined`() {
        val root = FolderEntry(
            "Audiobooks",
            files = f("Dune.m4b", "notes.txt", "dune.jpg"),
            folders = listOf(
                FolderEntry("Emma", f("10.mp3", "2.mp3", "1.mp3", "back.png", "cover.jpg", ".hidden.mp3")),
                FolderEntry(
                    "Verne",
                    folders = listOf(
                        FolderEntry("Nautilus", folders = listOf(FolderEntry("CD 2", f("1.ogg")), FolderEntry("CD 1", f("1.opus", "2.flac")))),
                    ),
                ),
                FolderEntry("Empty", f("readme.txt")),
            ),
        )
        val books = FolderScan.books(root)
        assertEquals(listOf("Dune.m4b", "Emma", "Verne/Nautilus"), books.map { it.id })
        assertEquals("dune.jpg", books[0].image?.name)
        assertEquals(listOf("1.mp3", "2.mp3", "10.mp3"), books[1].audio.map { it.name })
        assertEquals("cover.jpg", books[1].image?.name)
        assertEquals(listOf("1.opus", "2.flac", "1.ogg"), books[2].audio.map { it.name })
        assertNull(books[2].image)
    }

    @Test fun `files form one timeline`() {
        val t = BookTimeline(listOf(AudioTrack("a", "One", 1_000), AudioTrack("b", "Two", 2_000)))
        assertEquals(TrackPosition(1, 0), t.toTrack(1_000))
        assertEquals(TrackPosition(1, 2_000), t.toTrack(9_999))
        assertEquals(1_500, t.toBook(1, 500))
        assertEquals(listOf("One", "Two"), t.chapters.map { it.title })
        assertEquals("Two", t.chapterAt(1_000)?.title)
    }

    @Test fun `embedded chapters are used and gaps are filled`() {
        val t = BookTimeline(
            listOf(
                AudioTrack("a", "Book", 100_000, listOf(ChapterMark("", 60_000), ChapterMark("First", 20_000))),
                AudioTrack("b", "End", 10_000),
            ),
        )
        assertEquals(listOf("Book", "First", "Chapter 3", "End"), t.chapters.map { it.title })
        assertEquals(listOf(0L, 20_000L, 60_000L, 100_000L), t.chapters.map { it.startMs })
        assertEquals(40_000, t.chapters[1].lengthMs)
    }

    @Test fun `an empty book doesn't fail`() {
        val t = BookTimeline(emptyList())
        assertEquals(0, t.durationMs)
        assertNull(t.chapterAt(0))
    }
}
