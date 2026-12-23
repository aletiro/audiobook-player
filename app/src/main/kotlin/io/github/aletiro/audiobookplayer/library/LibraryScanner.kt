package io.github.aletiro.audiobookplayer.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import io.github.aletiro.audiobookplayer.core.AudioTrack
import io.github.aletiro.audiobookplayer.core.FileEntry
import io.github.aletiro.audiobookplayer.core.FolderEntry
import io.github.aletiro.audiobookplayer.core.FolderScan
import io.github.aletiro.audiobookplayer.core.FoundBook
import io.github.aletiro.audiobookplayer.data.BookDao
import io.github.aletiro.audiobookplayer.data.BookEntity
import io.github.aletiro.audiobookplayer.playback.encodeTracks
import java.io.File
import java.security.MessageDigest
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

data class ScanState(
    val running: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    /** Books whose files couldn't be read. */
    val unreadable: List<String> = emptyList(),
    val folderMissing: Boolean = false,
)

class LibraryScanner(
    private val context: Context,
    private val books: BookDao,
    private val reader: AudioFileReader = AudioFileReader(context),
    private val onChanged: suspend (bookId: String) -> Unit = {},
) {
    // Counts as running until the first scan is done, so the library never claims to be empty too early.
    private val _state = MutableStateFlow(ScanState(running = true))
    val state: StateFlow<ScanState> = _state.asStateFlow()
    private val oneAtATime = Mutex()

    /** Lists the folder and reads only the books that are new or changed. */
    suspend fun scan(folder: String) = oneAtATime.withLock {
        _state.value = ScanState(running = true)
        try {
            withContext(Dispatchers.IO) {
                val root = runCatching { list(folder.toUri()) }.getOrNull()
                if (root == null) _state.value = ScanState(folderMissing = true) else update(FolderScan.books(root))
            }
        } finally {
            _state.value = _state.value.copy(running = false)
        }
    }

    internal suspend fun update(found: List<FoundBook>) {
        val known = books.all().associateBy { it.id }
        books.markOthersMissing(found.map { it.id })
        val changed = found.filter { it.signature() != known[it.id]?.signature }
        found.filter { it !in changed }.forEach { f ->
            known.getValue(f.id).takeUnless { it.available }?.let { books.update(it.copy(available = true)) }
        }
        _state.value = _state.value.copy(total = changed.size)
        for (book in changed) {
            val read = try {
                read(book)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (read == null) {
                _state.value = _state.value.copy(unreadable = _state.value.unreadable + book.name)
            } else {
                // Read again right before saving, as the book may be playing.
                val old = books.book(book.id)
                books.save(
                    read.copy(
                        addedAt = old?.addedAt?.takeIf { it > 0 } ?: read.addedAt,
                        positionMs = (old?.positionMs ?: 0).coerceAtMost(read.durationMs),
                        lastPlayedAt = old?.lastPlayedAt,
                        speedPercent = old?.speedPercent ?: 100,
                    ),
                )
                withContext(Dispatchers.Main) { onChanged(book.id) }
            }
            _state.value = _state.value.copy(done = _state.value.done + 1)
        }
    }

    private suspend fun read(book: FoundBook): BookEntity? = coroutineScope {
        val gate = Semaphore(4)
        val files = book.audio.map { file ->
            async {
                gate.withPermit {
                    try {
                        file to reader.read(file.uri.toUri())
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                }
            }
        }.awaitAll().filterNotNull().filter { it.second.durationMs > 0 }
        if (files.isEmpty()) return@coroutineScope null

        val infos = files.map { it.second }
        // Files of one book often all carry the book's title. Then the file names say more.
        val titlesDiffer = files.size == 1 || infos.map { it.title }.distinct().size == infos.size
        val tracks = files.map { (file, info) ->
            AudioTrack(file.uri, info.title?.takeIf { titlesDiffer } ?: file.name.substringBeforeLast('.'), info.durationMs, info.chapters)
        }
        val album = infos.map { it.album }.distinct().singleOrNull()
        BookEntity(
            id = book.id,
            title = album ?: infos.singleOrNull()?.title ?: book.name,
            author = infos.firstNotNullOfOrNull { it.author } ?: book.id.split('/').dropLast(1).lastOrNull(),
            coverPath = saveCover(book, infos.firstNotNullOfOrNull { it.cover }),
            durationMs = tracks.sumOf { it.durationMs },
            tracks = encodeTracks(tracks),
            signature = book.signature(),
            available = true,
            addedAt = System.currentTimeMillis(),
        )
    }

    /** An image file next to the book wins, as someone chose to put it there. */
    private fun saveCover(book: FoundBook, embedded: ByteArray?): String? {
        val bytes = book.image?.let { image ->
            runCatching { context.contentResolver.openInputStream(image.uri.toUri())?.use { it.readBytes() } }.getOrNull()
        } ?: embedded ?: return null
        val bitmap = decode(bytes) ?: return null
        val folder = File(context.filesDir, "covers").apply { mkdirs() }
        val prefix = hash(book.id).take(20)
        // A new name for a new picture, so no cache shows the old one.
        val target = File(folder, "$prefix-${hash(book.signature()).take(8)}.jpg")
        folder.listFiles { f -> f.name.startsWith(prefix) && f != target }?.forEach { it.delete() }
        target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        return target.absolutePath
    }

    private fun decode(bytes: ByteArray): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        var sample = 1
        while (max(size.outWidth, size.outHeight) / (sample * 2) >= COVER_PX) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun list(tree: Uri): FolderEntry {
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_SIZE,
        )

        fun visit(documentId: String, name: String, depth: Int): FolderEntry {
            val files = mutableListOf<FileEntry>()
            val folders = mutableListOf<Pair<String, String>>()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)
            val cursor = context.contentResolver.query(children, columns, null, null, null) ?: error("Can't open the folder")
            cursor.use {
                while (it.moveToNext()) {
                    val id = it.getString(0)
                    val child = it.getString(1) ?: continue
                    if (it.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                        folders += id to child
                    } else {
                        val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                        files += FileEntry(child, uri.toString(), it.getLong(3), it.getLong(4))
                    }
                }
            }
            val inside = if (depth >= MAX_DEPTH) emptyList() else folders.map { (id, child) -> visit(id, child, depth + 1) }
            return FolderEntry(name, files, inside)
        }
        return visit(DocumentsContract.getTreeDocumentId(tree), "", 0)
    }

    private fun FoundBook.signature() =
        hash((audio + listOfNotNull(image)).joinToString("\n") { "${it.uri}|${it.size}|${it.modifiedAt}" })

    private fun hash(text: String) =
        MessageDigest.getInstance("SHA-256").digest(text.encodeToByteArray()).joinToString("") { "%02x".format(it) }

    private companion object {
        const val COVER_PX = 800
        const val MAX_DEPTH = 8
    }
}
