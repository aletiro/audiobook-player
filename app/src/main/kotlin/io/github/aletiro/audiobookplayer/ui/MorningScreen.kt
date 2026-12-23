package io.github.aletiro.audiobookplayer.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.aletiro.audiobookplayer.core.BookTimeline
import io.github.aletiro.audiobookplayer.core.ClipSearch
import io.github.aletiro.audiobookplayer.core.MorningKind
import io.github.aletiro.audiobookplayer.core.MorningList
import io.github.aletiro.audiobookplayer.core.MorningRow
import io.github.aletiro.audiobookplayer.core.Night

interface MorningActions {
    fun continueFrom(ms: Long) = Unit
    fun playClip(ms: Long) = Unit
}

@Composable
fun MorningScreen(night: Night, timeline: BookTimeline, clipPlaying: Boolean, time: (Long) -> String, actions: MorningActions) {
    var search by remember(night) { mutableStateOf<ClipSearch?>(null) }
    val p = LocalPalette.current
    Column(
        Modifier.fillMaxSize().background(p.background).safeDrawingPadding().padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 520.dp).fillMaxSize()) {
            val s = search
            if (s == null) {
                NightList(night, timeline, time, actions) { search = ClipSearch.of(night) }
            } else {
                Clips(s, timeline, clipPlaying, actions, onAnswer = { search = it }, onBack = { search = null })
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.NightList(
    night: Night, timeline: BookTimeline, time: (Long) -> String, actions: MorningActions, onClips: () -> Unit,
) {
    val p = LocalPalette.current
    val rows = remember(night) { MorningList.rows(night) }
    var chosen by rememberSaveable(night.startedAt) { mutableIntStateOf(MorningList.suggested(rows)) }
    Text("Last night", Modifier.semantics { heading() }, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold)
    Text("Tap the last start you remember.", Modifier.padding(top = 6.dp, bottom = 18.dp), color = p.soft, fontSize = 17.sp)
    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        itemsIndexed(rows) { i, row ->
            val on = i == chosen
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 88.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (on) p.selected else p.row)
                    .selectable(on, role = Role.RadioButton) { chosen = i }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
            ) {
                Text(
                    time(row.at), Modifier.widthIn(min = 66.dp), fontSize = 24.sp, fontWeight = FontWeight.Bold,
                    style = tabular(), maxLines = 1,
                )
                Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                    Text(what(row), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(detail(row, timeline), color = if (on) p.accent else p.soft, fontSize = 15.sp)
                }
            }
        }
    }
    rows.getOrNull(chosen)?.let { row ->
        BigButton("Continue from ${place(timeline, row.pos)}", { actions.continueFrom(row.pos) }, Modifier.padding(top = 12.dp))
    }
    QuietButton("Not sure? Play short clips", onClips, Modifier.fillMaxWidth().padding(top = 6.dp))
}

private fun what(row: MorningRow) = when (row.kind) {
    MorningKind.STARTED -> "You pressed play"
    MorningKind.TIMER -> "Timer ran out"
    MorningKind.JUMPED -> "You jumped ahead ${minutes(row.jumpedMs)}"
    MorningKind.PAUSED -> "You paused it yourself"
    MorningKind.STILL_AWAKE -> "You moved or shook the phone"
    MorningKind.MOVED -> "You moved the book yourself"
    MorningKind.CUT_OFF -> "The sound was cut off"
}

private fun detail(row: MorningRow, timeline: BookTimeline) = when (row.kind) {
    MorningKind.PAUSED -> "At ${place(timeline, row.pos)}"
    MorningKind.JUMPED, MorningKind.MOVED -> "To ${place(timeline, row.pos)}"
    else -> "From ${place(timeline, row.pos)}"
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.Clips(
    search: ClipSearch, timeline: BookTimeline, playing: Boolean, actions: MorningActions,
    onAnswer: (ClipSearch) -> Unit, onBack: () -> Unit,
) {
    val p = LocalPalette.current
    LaunchedEffect(search) { if (!search.done) actions.playClip(search.clipAt) }
    Text(
        if (search.done) "Found your place" else "Remember this?",
        Modifier.semantics { heading() }, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold,
    )
    Text(
        when {
            search.done -> "This is within half a minute of the last thing you remember."
            playing -> "Playing a short clip…"
            else -> "Answer when you're ready."
        },
        Modifier.padding(top = 6.dp).weight(1f), color = p.soft, fontSize = 17.sp,
    )
    if (search.done) {
        BigButton("Continue from ${place(timeline, search.known)}", { actions.continueFrom(search.known) })
    } else {
        BigButton("Yes, I remember", { onAnswer(search.remembered()) })
        BigButton("No, that's new", { onAnswer(search.notRemembered()) }, Modifier.padding(top = 10.dp))
        QuietButton("Play it again", { actions.playClip(search.clipAt) }, Modifier.fillMaxWidth().padding(top = 6.dp))
    }
    QuietButton("Back to the list", onBack, Modifier.fillMaxWidth())
}
