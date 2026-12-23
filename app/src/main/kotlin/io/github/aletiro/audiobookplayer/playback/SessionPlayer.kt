package io.github.aletiro.audiobookplayer.playback

import androidx.annotation.OptIn
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/** What the notification, lock screen and earbuds control. Every command goes through the engine. */
@OptIn(UnstableApi::class)
class SessionPlayer(player: Player, private val engine: PlaybackEngine) : ForwardingSimpleBasePlayer(player) {

    override fun getState(): State {
        val state = super.getState()
        return state.buildUpon()
            .setAvailableCommands(
                state.availableCommands.buildUpon()
                    // No dragging outside the app: one touch in the pocket could lose the place.
                    .remove(COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                    .remove(COMMAND_SET_SPEED_AND_PITCH)
                    .remove(COMMAND_SET_SHUFFLE_MODE)
                    .remove(COMMAND_SET_REPEAT_MODE)
                    .addAll(
                        COMMAND_PLAY_PAUSE, COMMAND_SEEK_BACK, COMMAND_SEEK_FORWARD,
                        COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_PREVIOUS,
                    )
                    .build(),
            )
            .setSeekBackIncrementMs(BACK_MS)
            .setSeekForwardIncrementMs(FORWARD_MS)
            .build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (playWhenReady) engine.play() else engine.pause()
        return done()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        when (seekCommand) {
            COMMAND_SEEK_BACK -> engine.skip(-BACK_MS)
            COMMAND_SEEK_FORWARD -> engine.skip(FORWARD_MS)
            COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> engine.next()
            COMMAND_SEEK_TO_PREVIOUS, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> engine.previous()
            else -> Unit
        }
        return done()
    }

    /** The engine has loaded the book already when the session asks for this. */
    override fun handleSetMediaItems(items: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long) = done()

    override fun handleStop(): ListenableFuture<*> {
        engine.pause()
        return done()
    }

    private fun done(): ListenableFuture<*> = Futures.immediateVoidFuture()

    companion object {
        const val BACK_MS = 10_000L
        const val FORWARD_MS = 30_000L
    }
}
