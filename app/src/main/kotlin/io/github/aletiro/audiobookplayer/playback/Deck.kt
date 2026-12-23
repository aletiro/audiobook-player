package io.github.aletiro.audiobookplayer.playback

import io.github.aletiro.audiobookplayer.core.BookTimeline

data class LoadedBook(
    val id: String,
    val title: String,
    val author: String?,
    val coverPath: String?,
    val timeline: BookTimeline,
)

/** The part that makes sound. All positions are counted from the start of the book. */
interface Deck {
    /** Sound is asked for. It may still be loading, or be held by a phone call. */
    val on: Boolean

    /** Sound is coming out. */
    val sounding: Boolean
    val positionMs: Long

    fun load(book: LoadedBook, positionMs: Long, speedPercent: Int)
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun setVolume(volume: Float)
    fun setSpeed(percent: Int)

    var listener: Listener?

    interface Listener {
        fun onChanged()

        /** Stopped by something other than the listener, such as earbuds that disconnected. */
        fun onCutOff()
        fun onEnded()
        fun onError(message: String)
    }
}
