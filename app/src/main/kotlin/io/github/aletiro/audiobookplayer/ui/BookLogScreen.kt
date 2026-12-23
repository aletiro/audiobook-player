package io.github.aletiro.audiobookplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.aletiro.audiobookplayer.core.BookTimeline
import io.github.aletiro.audiobookplayer.data.BookmarkEntity
import io.github.aletiro.audiobookplayer.data.HistoryEntity
import io.github.aletiro.audiobookplayer.data.HistoryKind

interface BookLogActions {
    fun back() = Unit
    fun jumpTo(ms: Long) = Unit
    fun saveNote(bookmark: BookmarkEntity, note: String) = Unit
    fun delete(bookmark: BookmarkEntity) = Unit
}

@Composable
fun BookLogScreen(
    title: String, timeline: BookTimeline, bookmarks: List<BookmarkEntity>, history: List<HistoryEntity>,
    dayAndTime: (Long) -> String, actions: BookLogActions, startTab: Int = 0,
) {
    val p = LocalPalette.current
    var tab by rememberSaveable { mutableIntStateOf(startTab) }
    var editing by remember { mutableStateOf<BookmarkEntity?>(null) }
    Column(Modifier.fillMaxSize().background(p.background).safeDrawingPadding()) {
        ScreenTitle(title, actions::back)
        PrimaryTabRow(tab) {
            listOf("Bookmarks", "History").forEachIndexed { i, name ->
                Tab(tab == i, { tab = i }, text = { Text(name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) })
            }
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            if (tab == 0) {
                if (bookmarks.isEmpty()) item { Hint("No bookmarks yet. Tap Bookmark in the player to save a place, then add a note here.") }
                items(bookmarks, key = { it.id }) { b ->
                    Entry(place(timeline, b.positionMs), b.note.ifBlank { dayAndTime(b.createdAt) }, { actions.jumpTo(b.positionMs) }) {
                        QuietButton(if (b.note.isBlank()) "Add note" else "Edit", { editing = b })
                    }
                }
            } else {
                if (history.isEmpty()) item { Hint("Every play, pause and jump in this book will be listed here for 90 days.") }
                // A tap returns to where the book was before it moved, or where it stopped.
                items(history, key = { it.id }) { h ->
                    Entry(dayAndTime(h.at), describe(h, timeline), { actions.jumpTo(h.fromMs) }) {}
                }
            }
        }
    }
    editing?.let { b ->
        var note by rememberSaveable(b.id) { mutableStateOf(b.note) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(place(timeline, b.positionMs)) },
            text = { OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Note") }) },
            confirmButton = { QuietButton("Save", { actions.saveNote(b, note.trim()); editing = null }) },
            dismissButton = { QuietButton("Delete bookmark", { actions.delete(b); editing = null }) },
        )
    }
}

private fun describe(h: HistoryEntity, t: BookTimeline): String {
    val from = place(t, h.fromMs)
    val to = h.toMs?.let { place(t, it) }
    return when (h.kind) {
        HistoryKind.PLAY -> "Played from $from"
        HistoryKind.PAUSE -> "Paused at $from"
        HistoryKind.SKIP, HistoryKind.CHAPTER, HistoryKind.SCRUB, HistoryKind.JUMP -> "Moved from $from to $to"
        HistoryKind.TIMER -> "Timer ran out at $from" + if (to != null) ", went back to $to" else ""
        HistoryKind.CUT_OFF -> "Sound cut off at $from" + if (to != null) ", went back to $to" else ""
        HistoryKind.FINISHED -> "Reached the end"
    }
}

@Composable
private fun Hint(text: String) = Text(text, Modifier.padding(12.dp, 20.dp), color = LocalPalette.current.soft, fontSize = 17.sp, lineHeight = 24.sp)

@Composable
private fun Entry(first: String, second: String, onClick: () -> Unit, action: @Composable () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).heightIn(min = 64.dp).padding(12.dp, 10.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(first, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, style = tabular())
            Text(second, color = p.soft, fontSize = 15.sp, lineHeight = 20.sp)
        }
        action()
    }
}
