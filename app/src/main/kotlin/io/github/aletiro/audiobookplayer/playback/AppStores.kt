package io.github.aletiro.audiobookplayer.playback

import android.content.Context
import android.os.SystemClock
import androidx.core.net.toUri
import androidx.datastore.core.DataStore
import io.github.aletiro.audiobookplayer.core.AudioTrack
import io.github.aletiro.audiobookplayer.core.BookTimeline
import io.github.aletiro.audiobookplayer.data.AppSettings
import io.github.aletiro.audiobookplayer.data.BookDao
import io.github.aletiro.audiobookplayer.data.BookEntity
import io.github.aletiro.audiobookplayer.data.HistoryEntity
import io.github.aletiro.audiobookplayer.data.HistoryKind
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

private val json = Json { ignoreUnknownKeys = true }
private val trackList = ListSerializer(AudioTrack.serializer())

fun encodeTracks(tracks: List<AudioTrack>): String = json.encodeToString(trackList, tracks)
fun BookEntity.loaded() = LoadedBook(id, title, author, coverPath, BookTimeline(json.decodeFromString(trackList, tracks)))

class RoomPlaybackStore(private val books: BookDao, private val store: DataStore<AppSettings>) : PlaybackStore {
    override suspend fun book(id: String): StoredBook? =
        books.book(id)?.takeIf { it.available }?.let { StoredBook(it.loaded(), it.positionMs, it.speedPercent, it.lastPlayedAt) }

    override suspend fun savePosition(id: String, positionMs: Long, at: Long) = books.savePosition(id, positionMs, at)
    override suspend fun saveSpeed(id: String, percent: Int) = books.saveSpeed(id, percent)
    override suspend fun addHistory(id: String, at: Long, kind: HistoryKind, fromMs: Long, toMs: Long?) =
        books.addHistory(HistoryEntity(bookId = id, at = at, kind = kind, fromMs = fromMs, toMs = toMs))

    override suspend fun settings() = store.data.first()
    override suspend fun updateSettings(change: (AppSettings) -> AppSettings) {
        store.updateData(change)
    }
}

class PhoneSurroundings(private val context: Context) : Surroundings {
    override fun now() = System.currentTimeMillis()
    override fun elapsed() = SystemClock.elapsedRealtime()
    override fun zone(): ZoneId = ZoneId.systemDefault()

    /** Asks Android Auto, in the way its CarConnection library does. */
    override fun inCar(): Boolean = runCatching {
        context.contentResolver.query("content://androidx.car.app.connection".toUri(), arrayOf(CAR_STATE), null, null, null)
            ?.use { it.moveToNext() && it.getInt(it.getColumnIndexOrThrow(CAR_STATE)) != 0 } ?: false
    }.getOrDefault(false)

    private companion object {
        const val CAR_STATE = "CarConnectionState"
    }
}
