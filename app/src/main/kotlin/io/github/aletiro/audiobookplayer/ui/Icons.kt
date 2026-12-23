package io.github.aletiro.audiobookplayer.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** The line icons from the mockups. */
object Icons {
    val Back = line("Back", "M15 5l-7 7 7 7")
    val More = line("More", "M12 5.5v.01M12 12v.01M12 18.5v.01", 3f)
    val Chapters = line("Chapters", "M4 7h16M4 12h16M4 17h10")
    val Locked = line("Locked", "M7 11h10a2 2 0 0 1 2 2v5a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2v-5a2 2 0 0 1 2-2zM8 11V8a4 4 0 0 1 8 0v3")
    val Unlocked = line("Unlocked", "M7 11h10a2 2 0 0 1 2 2v5a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2v-5a2 2 0 0 1 2-2zM8 11V8a4 4 0 0 1 7.6-1.7")
    val Pause = line("Pause", "M8 5v14M16 5v14", 3.4f)
    val Play = line("Play", "M7 4.5v15l12.5-7.5z", 1.5f, filled = true)
    val Timer = line("Timer", "M4 13a8 8 0 1 0 16 0a8 8 0 1 0-16 0M12 9v4l2.5 2M9.5 2.5h5")
    val Bookmark = line("Bookmark", "M7 4h10v16l-5-4-5 4z")
    val BookmarkSaved = line("BookmarkSaved", "M7 4h10v16l-5-4-5 4z", filled = true)
    val Moon = line("Moon", "M20 14.5A8.5 8.5 0 0 1 9.5 4a8.5 8.5 0 1 0 10.5 10.5z")
    val MoonOn = line("MoonOn", "M20 14.5A8.5 8.5 0 0 1 9.5 4a8.5 8.5 0 1 0 10.5 10.5z", filled = true)
    val Settings = line("Settings", "M4 7h9M17 7h3M4 17h3M11 17h9M13 7a2 2 0 1 0 4 0a2 2 0 1 0-4 0M7 17a2 2 0 1 0 4 0a2 2 0 1 0-4 0")
    val Refresh = line("Refresh", "M20 12a8 8 0 1 1-2.4-5.7M20 4v4.5h-4.5")
    val Delete = line("Delete", "M5 7h14M9 7V4.5h6V7M7 7l1 12.5h8L17 7")
    val Book = line("Book", "M12 7C9.5 5.3 7 5 4 5v13c3 0 5.5.3 8 2 2.5-1.7 5-2 8-2V5c-3 0-5.5.3-8 2zM12 7v13")
    val Check = line("Check", "M5 12.5l5 5L19.5 7")

    private fun line(name: String, path: String, width: Float = 1.8f, filled: Boolean = false): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
            pathData = PathParser().parsePathString(path).toNodes(),
            fill = if (filled) SolidColor(Color.Black) else null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ).build()
}
