package io.github.aletiro.audiobookplayer.playback

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import java.io.File

/** Plays a book's files one after the other with ExoPlayer. */
@OptIn(UnstableApi::class)
class ExoDeck(context: Context) : Deck {
    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setMediaSourceFactory(DefaultMediaSourceFactory(context, extractors()))
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                // Speech pauses for other sounds instead of getting quieter, so no words are lost.
                .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                .build(),
            /* handleAudioFocus = */ true,
        )
        .setHandleAudioBecomingNoisy(true)
        // Keeps the sleep timer running while the screen is off.
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .build()

    private var book: LoadedBook? = null
    override var listener: Deck.Listener? = null

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                listener?.onChanged()
            }

            private var wasOn = false

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                // Also called when only the reason changes, such as earbuds disconnecting during a pause.
                val stopped = wasOn && !playWhenReady
                wasOn = playWhenReady
                if (stopped && reason != Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) {
                    listener?.onCutOff()
                } else {
                    listener?.onChanged()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED && player.playWhenReady) listener?.onEnded()
            }

            override fun onPlayerError(error: PlaybackException) {
                val file = book?.timeline?.tracks?.getOrNull(player.currentMediaItemIndex)?.title
                listener?.onError("Can't play \"${file ?: "this file"}\". It may be missing or damaged.")
            }
        })
    }

    override val on: Boolean get() = player.playWhenReady && player.playbackState != Player.STATE_ENDED
    override val sounding: Boolean get() = player.isPlaying
    override val positionMs: Long
        get() = book?.timeline?.toBook(player.currentMediaItemIndex, player.currentPosition) ?: 0

    override fun load(book: LoadedBook, positionMs: Long, speedPercent: Int) {
        this.book = book
        val at = book.timeline.toTrack(positionMs)
        player.setMediaItems(book.timeline.tracks.map { item(book, it.uri, it.title) }, at.index, at.offsetMs)
        setSpeed(speedPercent)
        player.prepare()
    }

    override fun play() {
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.play()
    }

    override fun pause() = player.pause()

    override fun seekTo(positionMs: Long) {
        val at = book?.timeline?.toTrack(positionMs) ?: return
        player.seekTo(at.index, at.offsetMs)
    }

    override fun setVolume(volume: Float) {
        if (player.volume != volume) player.volume = volume
    }

    /** The pitch stays the same. */
    override fun setSpeed(percent: Int) {
        player.playbackParameters = PlaybackParameters(percent / 100f, 1f)
    }

    private fun item(book: LoadedBook, uri: String, title: String) = MediaItem.Builder()
        .setMediaId(uri)
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(book.title)
                .setArtist(book.author ?: title)
                .setAlbumTitle(book.title)
                .setArtworkUri(book.coverPath?.let { Uri.fromFile(File(it)) })
                .setMediaType(MediaMetadata.MEDIA_TYPE_AUDIO_BOOK_CHAPTER)
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .build(),
        )
        .build()

    companion object {
        /** Also lets MP3 and AAC files without an index be measured and searched. */
        fun extractors(): DefaultExtractorsFactory =
            DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)
    }
}
