package io.github.aletiro.audiobookplayer.library

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import io.github.aletiro.audiobookplayer.core.Backup
import io.github.aletiro.audiobookplayer.core.BackupBook
import io.github.aletiro.audiobookplayer.core.BackupBookmark
import io.github.aletiro.audiobookplayer.data.AppDatabase
import io.github.aletiro.audiobookplayer.data.BookEntity
import io.github.aletiro.audiobookplayer.data.BookmarkEntity
import io.github.aletiro.audiobookplayer.playback.encodeTracks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class BackupFile(private val context: Context, private val db: AppDatabase) {
    private val books = db.books()

    /** Returns the number of books in the file. */
    suspend fun write(to: Uri): Int = withContext(Dispatchers.IO) {
        val backup = create(System.currentTimeMillis())
        // "wt" cuts off the rest of a longer file that is being replaced.
        context.contentResolver.openOutputStream(to, "wt")!!.use { it.write(backup.encode().encodeToByteArray()) }
        backup.books.size
    }

    suspend fun read(from: Uri): Int = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(from)!!.use { it.readBytes().decodeToString() }
        restore(Backup.decode(text))
    }

    internal suspend fun create(now: Long): Backup {
        val marks = books.allBookmarks().groupBy { it.bookId }
        return Backup(
            createdAt = now,
            books = books.all()
                .filter { it.lastPlayedAt != null || it.id in marks }
                .map { b ->
                    BackupBook(
                        b.id, b.title, b.positionMs, b.lastPlayedAt, b.speedPercent,
                        marks[b.id].orEmpty().map { BackupBookmark(it.positionMs, it.note, it.createdAt) },
                    )
                },
        )
    }

    /** Books that aren't on this phone yet are remembered, and continue once their files are found. */
    internal suspend fun restore(backup: Backup): Int = db.withTransaction {
        val existing = books.allBookmarks().map { Triple(it.bookId, it.positionMs, it.createdAt) }.toSet()
        for (b in backup.books) {
            val known = books.book(b.id) ?: BookEntity(
                b.id, b.title, null, null, 0, encodeTracks(emptyList()), signature = "", available = false, addedAt = 0,
            )
            books.save(known.copy(positionMs = b.positionMs, lastPlayedAt = b.lastPlayedAt, speedPercent = b.speedPercent))
            b.bookmarks.filter { Triple(b.id, it.positionMs, it.createdAt) !in existing }
                .forEach { books.addBookmark(BookmarkEntity(bookId = b.id, positionMs = it.positionMs, note = it.note, createdAt = it.createdAt)) }
        }
        backup.books.size
    }
}
