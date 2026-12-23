package io.github.aletiro.audiobookplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.aletiro.audiobookplayer.data.BookEntity
import io.github.aletiro.audiobookplayer.library.ScanState

interface LibraryActions {
    fun chooseFolder() = Unit
    fun open(book: BookEntity) = Unit
    fun refresh() = Unit
    fun openSettings() = Unit
}

@Composable
fun LibraryScreen(books: List<BookEntity>, hasFolder: Boolean, scan: ScanState, banner: @Composable () -> Unit = {}, actions: LibraryActions) {
    val p = LocalPalette.current
    Column(
        Modifier.fillMaxSize().background(p.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Library", Modifier.weight(1f).semantics { heading() }, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            if (hasFolder) IconAction(Icons.Refresh, "Look for new books", actions::refresh)
            IconAction(Icons.Settings, "Settings", actions::openSettings)
        }
        banner()
        if (scan.running && scan.total > 0) {
            Text("Reading book ${(scan.done + 1).coerceAtMost(scan.total)} of ${scan.total}…", Modifier.padding(horizontal = 24.dp, vertical = 6.dp), color = p.soft, fontSize = 15.sp)
        }
        if (!scan.running && scan.unreadable.isNotEmpty()) {
            Text("Couldn't read: ${scan.unreadable.joinToString()}", Modifier.padding(horizontal = 24.dp, vertical = 6.dp), color = p.soft, fontSize = 15.sp)
        }
        when {
            !hasFolder -> Empty("Where are your audiobooks?", "Choose the folder that holds them. Each folder inside it becomes one book.", "Choose folder", actions::chooseFolder)
            scan.folderMissing -> Empty("The folder can't be opened", "It may have been moved or renamed. Your positions and bookmarks are safe.", "Choose folder", actions::chooseFolder)
            books.isEmpty() && scan.running -> Box(Modifier.padding(24.dp)) { Text("Looking for books…", color = p.soft, fontSize = 17.sp) }
            books.isEmpty() -> Empty("No books here", "This folder has no audio files the app can play. Put each book in a folder of its own.", "Choose another folder", actions::chooseFolder)
            else -> {
                val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = bottom + 16.dp)) {
                    items(books, key = { it.id }) { BookRow(it) { actions.open(it) } }
                }
            }
        }
    }
}

@Composable
private fun BookRow(book: BookEntity, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(12.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        Cover(book.coverPath, 72.dp, corner = 8.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Text(book.title, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            book.author?.let { Text(it, color = p.soft, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            val left = book.durationMs - book.positionMs
            Text(
                when {
                    book.positionMs == 0L -> hoursLeft(book.durationMs)
                    left < 60_000 -> "Finished"
                    else -> "${hoursLeft(left)} left"
                },
                color = p.soft, fontSize = 14.sp,
            )
            if (book.positionMs > 0 && book.durationMs > 0) {
                Box(Modifier.padding(top = 3.dp).fillMaxWidth().height(4.dp).clip(CircleShape).background(p.line)) {
                    Box(Modifier.fillMaxWidth(book.positionMs.toFloat() / book.durationMs).height(4.dp).background(p.accent))
                }
            }
        }
    }
}

@Composable
private fun Empty(title: String, text: String, button: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.padding(24.dp), Arrangement.spacedBy(12.dp)) {
        Text(title, fontSize = 23.sp, fontWeight = FontWeight.Bold)
        Text(text, color = p.soft, fontSize = 17.sp, lineHeight = 24.sp)
        BigButton(button, onClick, Modifier.padding(top = 12.dp))
    }
}
