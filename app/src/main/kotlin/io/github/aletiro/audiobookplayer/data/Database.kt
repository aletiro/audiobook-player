package io.github.aletiro.audiobookplayer.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "books")
data class BookEntity(
    /** Path below the library folder. */
    @PrimaryKey val id: String,
    val title: String,
    val author: String?,
    val coverPath: String?,
    val durationMs: Long,
    /** The files and their chapters as JSON. */
    val tracks: String,
    /** Changes when a file is added, removed or replaced. */
    val signature: String,
    /** False while the files are missing. The position is kept, in case they come back. */
    val available: Boolean,
    val addedAt: Long,
    val positionMs: Long = 0,
    val lastPlayedAt: Long? = null,
    @ColumnInfo(defaultValue = "100") val speedPercent: Int = 100,
)

@Entity(tableName = "bookmarks", indices = [Index("bookId")])
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: String,
    val positionMs: Long,
    val note: String,
    val createdAt: Long,
)

enum class HistoryKind { PLAY, PAUSE, SKIP, CHAPTER, SCRUB, JUMP, TIMER, CUT_OFF, FINISHED }

@Entity(tableName = "history", indices = [Index("bookId", "at")])
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: String,
    val at: Long,
    val kind: HistoryKind,
    /** Where the book was when it happened. */
    val fromMs: Long,
    /** Where it went, if it moved. */
    val toMs: Long? = null,
)

@Dao
interface BookDao {
    @Query("SELECT * FROM books WHERE available = 1 ORDER BY lastPlayedAt IS NULL, lastPlayedAt DESC, title COLLATE NOCASE")
    fun library(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books") suspend fun all(): List<BookEntity>
    @Query("SELECT * FROM books WHERE id = :id") suspend fun book(id: String): BookEntity?
    @Upsert suspend fun save(book: BookEntity)
    @Update suspend fun update(book: BookEntity)

    @Query("UPDATE books SET available = 0 WHERE id NOT IN (:ids)")
    suspend fun markOthersMissing(ids: List<String>)

    @Query("UPDATE books SET positionMs = :positionMs, lastPlayedAt = :at WHERE id = :id")
    suspend fun savePosition(id: String, positionMs: Long, at: Long)

    @Query("UPDATE books SET speedPercent = :percent WHERE id = :id")
    suspend fun saveSpeed(id: String, percent: Int)

    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY positionMs")
    fun bookmarks(bookId: String): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks") suspend fun allBookmarks(): List<BookmarkEntity>
    @Insert suspend fun addBookmark(bookmark: BookmarkEntity): Long
    @Query("UPDATE bookmarks SET note = :note WHERE id = :id") suspend fun saveNote(id: Long, note: String)
    @Query("DELETE FROM bookmarks WHERE id = :id") suspend fun deleteBookmark(id: Long)

    @Query("SELECT * FROM history WHERE bookId = :bookId ORDER BY at DESC, id DESC LIMIT 500")
    fun history(bookId: String): Flow<List<HistoryEntity>>

    @Insert suspend fun addHistory(entry: HistoryEntity)
    @Query("DELETE FROM history WHERE at < :before") suspend fun forgetHistory(before: Long)
}

@Database(entities = [BookEntity::class, BookmarkEntity::class, HistoryEntity::class], version = 1)
abstract class AppDatabase : RoomDatabase() {
    abstract fun books(): BookDao

    companion object {
        fun open(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "library.db").build()
    }
}
