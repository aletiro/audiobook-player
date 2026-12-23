package io.github.aletiro.audiobookplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import io.github.aletiro.audiobookplayer.core.Chapter
import io.github.aletiro.audiobookplayer.core.PlaybackSpeed
import io.github.aletiro.audiobookplayer.playback.PlayerState
import io.github.aletiro.audiobookplayer.playback.SleepChoice

interface PlayerActions {
    fun back() = Unit
    fun toggle() = Unit
    fun skip(ms: Long) = Unit
    fun scrubTo(ms: Long) = Unit
    fun toChapter(ms: Long) = Unit
    fun speed(percent: Int) = Unit
    fun sleep(choice: SleepChoice) = Unit
    fun bookmark() = Unit
    fun night() = Unit
    fun heard() = Unit
    fun lock(locked: Boolean) = Unit
    fun openBookmarks() = Unit
    fun openSettings() = Unit
}

@Composable
fun PlayerScreen(state: PlayerState, locked: Boolean, bookmarkSaved: Boolean, actions: PlayerActions) {
    val p = LocalPalette.current
    val book = state.book ?: return
    val chapter = book.timeline.chapterAt(state.positionMs) ?: return
    var speedOpen by rememberSaveable { mutableStateOf(false) }
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }

    BoxWithConstraints(Modifier.fillMaxSize().background(p.background).safeDrawingPadding()) {
        val height = maxHeight
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = height)
                .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    IconAction(Icons.Back, "Back to library", actions::back, Modifier.offset(x = (-12).dp))
                    Box {
                        IconAction(Icons.More, "More options", { menu = true }, Modifier.offset(x = 12.dp))
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("Bookmarks and history") }, { menu = false; actions.openBookmarks() })
                            DropdownMenuItem({ Text("Settings") }, { menu = false; actions.openSettings() })
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Cover(book.coverPath, min(272.dp, height * 0.34f))
                Text(
                    book.title, Modifier.fillMaxWidth().padding(top = 20.dp).semantics { heading() },
                    fontSize = 23.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
                book.author?.let {
                    Text(it, Modifier.fillMaxWidth().padding(top = 4.dp), color = p.soft, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                state.error?.let { Text(it, Modifier.fillMaxWidth().padding(top = 12.dp), color = p.accent, fontSize = 16.sp) }
            }

            Column(Modifier.padding(top = 12.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    TextAndIcon(Modifier.weight(1f), onClick = { sheet = "chapters" }) {
                        Icon(Icons.Chapters, "Chapters", Modifier.size(22.dp), tint = p.text)
                        Text(
                            chapterTitle(chapter), fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    TextAndIcon(
                        Modifier.semantics { stateDescription = if (locked) "Locked" else "Unlocked" },
                        onClick = { actions.lock(!locked) },
                    ) {
                        val tint = if (locked) p.accent else p.soft
                        Text(if (locked) "Bar locked" else "Lock bar", color = tint, fontSize = 14.sp)
                        Icon(if (locked) Icons.Locked else Icons.Unlocked, null, Modifier.size(20.dp), tint = tint)
                    }
                }
                ProgressBar(chapter, state.positionMs, locked, actions::scrubTo)
                val digits = tabular()
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text(clock(state.positionMs - chapter.startMs), color = p.soft, fontSize = 14.sp, style = digits)
                    Text("${percent(state.positionMs, book.timeline.durationMs)}% of book", color = p.soft, fontSize = 14.sp)
                    Text("−${clock(chapter.endMs - state.positionMs)}", color = p.soft, fontSize = 14.sp, style = digits)
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically,
                ) {
                    SkipButton("−30", "Back 30 seconds") { actions.skip(-30_000) }
                    SkipButton("−10", "Back 10 seconds") { actions.skip(-10_000) }
                    RoundButton(if (state.playing) "Pause" else "Play", actions::toggle, size = 84.dp, color = p.accent) {
                        Icon(if (state.playing) Icons.Pause else Icons.Play, null, Modifier.size(38.dp), tint = p.onAccent)
                    }
                    SkipButton("+10", "Forward 10 seconds") { actions.skip(10_000) }
                    SkipButton("+30", "Forward 30 seconds") { actions.skip(30_000) }
                }
                HorizontalDivider(color = p.line)
                Spacer(Modifier.height(8.dp))
                if (speedOpen) {
                    SpeedRow(state.speedPercent, actions::speed) { speedOpen = false }
                } else {
                    Row {
                        Tool("Speed", { speedOpen = true }) {
                            Text(speedLabel(state.speedPercent), fontSize = 20.sp, fontWeight = FontWeight.Bold, style = tabular())
                        }
                        val timer = state.timer
                        Tool(if (timer == null) "Sleep off" else clock(timer.leftMs + 999), { sheet = "sleep" }) { ToolIcon(Icons.Timer, timer != null) }
                        Tool(if (bookmarkSaved) "Saved" else "Bookmark", actions::bookmark) {
                            ToolIcon(if (bookmarkSaved) Icons.BookmarkSaved else Icons.Bookmark, bookmarkSaved)
                        }
                        Tool("Night", actions::night) { ToolIcon(Icons.Moon, false) }
                    }
                }
            }
        }
    }

    when (sheet) {
        "chapters" -> ChapterSheet(book.timeline.chapters, chapter.index, { sheet = null }) { actions.toChapter(it.startMs); sheet = null }
        "sleep" -> SleepSheet(state.sleep, { sheet = null }) { actions.sleep(it); sheet = null }
    }
}

/** A number is added only if the title doesn't start with one. */
private fun chapterTitle(chapter: Chapter) =
    if (chapter.title.firstOrNull()?.isDigit() == true || chapter.title == "Chapter ${chapter.index + 1}") chapter.title
    else "${chapter.index + 1}. ${chapter.title}"

private fun percent(position: Long, duration: Long) = if (duration == 0L) 0 else position * 100 / duration

@Composable
private fun TextAndIcon(modifier: Modifier, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) = Row(
    modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onClick),
    Arrangement.spacedBy(8.dp), Alignment.CenterVertically, content,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProgressBar(chapter: Chapter, positionMs: Long, locked: Boolean, onSeek: (Long) -> Unit) {
    val p = LocalPalette.current
    var dragged by remember(chapter.index) { mutableStateOf<Float?>(null) }
    val length = chapter.lengthMs.coerceAtLeast(1).toFloat()
    val value = dragged ?: (positionMs - chapter.startMs).toFloat().coerceIn(0f, length)
    val color = if (locked) p.soft else p.accent
    val slider = remember(chapter.index, length) { SliderState(value, trackRange = 0f..length) }
    SideEffect { slider.value = value }
    Slider(
        state = slider,
        onValueChange = { dragged = it },
        onValueChangeFinished = {
            dragged?.let { onSeek(chapter.startMs + it.toLong()) }
            dragged = null
        },
        enabled = !locked,
        modifier = Modifier.fillMaxWidth().height(36.dp).semantics { contentDescription = "Position in chapter" },
        thumb = { Box(Modifier.size(if (locked) 12.dp else 18.dp).clip(CircleShape).background(color)) },
        track = {
            Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(p.line)) {
                Box(Modifier.fillMaxWidth(value / length).height(5.dp).background(color))
            }
        },
    )
}

@Composable
private fun SkipButton(text: String, label: String, onClick: () -> Unit) = RoundButton(label, onClick) {
    Text(text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun RowScope.Tool(label: String, onClick: () -> Unit, top: @Composable () -> Unit) = Column(
    Modifier
        .weight(1f)
        .heightIn(min = 72.dp)
        .clip(RoundedCornerShape(12.dp))
        .clickable(role = Role.Button, onClick = onClick),
    Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    Alignment.CenterHorizontally,
) {
    Box(Modifier.heightIn(min = 26.dp), Alignment.Center) { top() }
    Text(
        label, textAlign = TextAlign.Center, maxLines = 1, style = tabular(),
        autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 14.sp),
    )
}

@Composable
private fun ToolIcon(icon: ImageVector, on: Boolean) {
    val p = LocalPalette.current
    Icon(icon, null, Modifier.size(26.dp), tint = if (on) p.accent else p.text)
}

@Composable
private fun SpeedRow(percent: Int, onChange: (Int) -> Unit, onDone: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 72.dp), Arrangement.SpaceBetween, Alignment.CenterVertically,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        SkipButton("−", "Slower") { onChange(PlaybackSpeed.slower(percent)) }
        Text(
            speedLabel(percent), Modifier.widthIn(min = 84.dp), fontSize = 24.sp, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center, style = tabular(),
        )
        SkipButton("+", "Faster") { onChange(PlaybackSpeed.faster(percent)) }
    }
    if (percent != 100) QuietButton("1.00×", { onChange(100) })
    QuietButton("Done", onDone)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChapterSheet(chapters: List<Chapter>, current: Int, onClose: () -> Unit, onPick: (Chapter) -> Unit) {
    val p = LocalPalette.current
    ModalBottomSheet(onClose) {
        val list = rememberLazyListState()
        LaunchedEffect(Unit) { list.scrollToItem((current - 2).coerceAtLeast(0)) }
        LazyColumn(state = list) {
            itemsIndexed(chapters) { i, c ->
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (i == current) p.selected else p.row)
                        .clickable { onPick(c) }
                        .heightIn(min = 56.dp)
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
                ) {
                    Text(chapterTitle(c), Modifier.weight(1f), fontSize = 17.sp, fontWeight = if (i == current) FontWeight.Bold else FontWeight.Normal)
                    Text(clock(c.lengthMs), color = p.soft, fontSize = 14.sp, style = tabular())
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SleepSheet(current: SleepChoice, onClose: () -> Unit, onPick: (SleepChoice) -> Unit) {
    val p = LocalPalette.current
    val choices = listOf<Pair<String, SleepChoice>>("Off" to SleepChoice.Off) +
        listOf(5, 10, 15, 30, 45, 60).map { "$it minutes" to SleepChoice.Minutes(it) } +
        ("End of chapter" to SleepChoice.EndOfChapter)
    ModalBottomSheet(onClose) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Sleep timer", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            choices.forEach { (label, choice) ->
                Row(
                    Modifier.fillMaxWidth().clickable { onPick(choice) }.heightIn(min = 52.dp).padding(horizontal = 24.dp),
                    Arrangement.SpaceBetween, Alignment.CenterVertically,
                ) {
                    Text(label, fontSize = 17.sp)
                    if (choice == current) Icon(Icons.Check, "Selected", Modifier.size(24.dp), tint = p.accent)
                }
            }
        }
    }
}
