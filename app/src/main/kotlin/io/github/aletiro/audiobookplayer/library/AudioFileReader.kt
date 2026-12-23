package io.github.aletiro.audiobookplayer.library

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.metadata.Chapter
import androidx.media3.inspector.MetadataRetriever
import io.github.aletiro.audiobookplayer.core.ChapterMark
import io.github.aletiro.audiobookplayer.playback.ExoDeck
import java.io.IOException
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.withTimeoutOrNull

data class AudioFileInfo(
    val durationMs: Long,
    val title: String?,
    val album: String?,
    val author: String?,
    val cover: ByteArray?,
    val chapters: List<ChapterMark>,
)

/** Reads length, tags, cover and chapters from one audio file. */
@OptIn(UnstableApi::class)
class AudioFileReader(private val context: Context) {
    /** Fails for a file that isn't audio, and gives up on one that takes too long. */
    suspend fun read(uri: Uri): AudioFileInfo = withTimeoutOrNull(LIMIT_MS) { readNow(uri) } ?: throw IOException("Took too long")

    private suspend fun readNow(uri: Uri): AudioFileInfo {
        MetadataRetriever.Builder(context, MediaItem.fromUri(uri))
            .setMediaSourceFactory(DefaultMediaSourceFactory(context, ExoDeck.extractors()))
            .build()
            .use { retriever ->
                val groups = retriever.retrieveTrackGroups().await()
                val tags = MediaMetadata.Builder()
                val chapters = mutableListOf<ChapterMark>()
                for (g in 0 until groups.length) for (f in 0 until groups[g].length) {
                    val format = groups[g].getFormat(f)
                    val metadata = format.metadata ?: continue
                    tags.populateFromMetadata(metadata)
                    for (i in 0 until metadata.length()) {
                        val entry = metadata[i]
                        if (entry is Chapter && !entry.isHidden && entry.startTimeMs != C.TIME_UNSET) {
                            chapters += ChapterMark(entry.title?.value.orEmpty().trim(), entry.startTimeMs)
                        }
                    }
                }
                val measuredUs = retriever.retrieveDurationUs().await()
                val duration = if (measuredUs != C.TIME_UNSET) measuredUs / 1_000 else platformDuration(uri)
                val t = tags.build()
                return AudioFileInfo(
                    durationMs = duration,
                    title = t.title.text(),
                    album = t.albumTitle.text(),
                    author = t.albumArtist.text() ?: t.artist.text(),
                    cover = t.artworkData,
                    chapters = chapters.distinct().sortedBy { it.startMs },
                )
            }
    }

    private fun platformDuration(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
        } finally {
            retriever.release()
        }
    }

    private companion object {
        const val LIMIT_MS = 60_000L
    }

    private fun CharSequence?.text() = this?.toString()?.trim()?.takeIf { it.isNotEmpty() }
}
