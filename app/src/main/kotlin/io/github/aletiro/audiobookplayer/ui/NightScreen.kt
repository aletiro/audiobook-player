package io.github.aletiro.audiobookplayer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import io.github.aletiro.audiobookplayer.core.StretchEnd
import io.github.aletiro.audiobookplayer.core.StretchStart
import io.github.aletiro.audiobookplayer.playback.PlayerState

/**
 * Made for half-closed eyes: two huge targets, no book positions (they look like clock times), and
 * always the answer to "what happens if I press play?".
 */
@Composable
fun NightScreen(state: PlayerState, now: String, timerRanOutAt: String?, actions: PlayerActions) {
    val p = LocalPalette.current
    val asleep = !state.playing && state.night?.probablyAsleep == true
    BoxWithConstraints(Modifier.fillMaxSize().background(p.background).safeDrawingPadding()) {
        val height = maxHeight
        val circle = min(272.dp, height * 0.36f)
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = height)
                .padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 24.dp),
            Arrangement.SpaceBetween,
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(now, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, style = tabular())
                Row(
                    Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button, onClickLabel = "Turn night mode off", onClick = actions::night),
                    Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
                ) {
                    Icon(Icons.MoonOn, null, Modifier.size(22.dp), tint = p.text)
                    Text("Night mode on", fontSize = 16.sp)
                }
            }
            Column(
                Modifier.fillMaxWidth().padding(vertical = 16.dp),
                Arrangement.spacedBy(24.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
            ) {
                if (asleep) {
                    val night = state.night
                    val stretch = night.current!!
                    val back = (stretch.endPos ?: stretch.startPos) - stretch.startPos
                    RoundButton("Play, going back ${minutes(back)}", actions::toggle, size = circle, color = p.button) {
                        Icon(Icons.Play, null, Modifier.size(circle * 0.4f), tint = p.soft)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Play goes back ${minutes(back)}", fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        val why = if (stretch.end == StretchEnd.TIMER) "The timer ran out at $timerRanOutAt" else "The sound was cut off at $timerRanOutAt"
                        Text(
                            "$why,\nso you probably slept through it.", Modifier.padding(top = 10.dp),
                            color = p.soft, fontSize = 18.sp, lineHeight = 26.sp, textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    TimerCircle(state, circle, actions::toggle)
                    val message = when {
                        state.playing && state.night?.current?.start == StretchStart.PLAY ->
                            "If you fall asleep, the book goes back to where you pressed play."
                        state.playing && state.night?.current?.start == StretchStart.HEARD ->
                            "If you fall asleep, the book goes back to where you jumped to."
                        state.playing -> "If you fall asleep, the book goes back to where you were last awake."
                        state.night?.current?.end == StretchEnd.PAUSED -> "You paused it yourself, so play carries on from here."
                        else -> "Press play. If you fall asleep, the book goes back to here."
                    }
                    Text(message, Modifier.widthIn(max = 290.dp).heightIn(min = 52.dp), color = p.soft, fontSize = 18.sp, lineHeight = 26.sp, textAlign = TextAlign.Center)
                }
                state.error?.let { Text(it, fontSize = 16.sp, textAlign = TextAlign.Center) }
            }
            if (asleep) {
                Text("Your earbud button works too.", Modifier.fillMaxWidth(), color = p.soft, fontSize = 16.sp, textAlign = TextAlign.Center)
            } else {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = min(200.dp, height * 0.25f))
                        .clip(RoundedCornerShape(28.dp))
                        .background(p.button)
                        .clickable(role = Role.Button, onClick = actions::heard)
                        .padding(16.dp),
                    Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
                ) {
                    Text("I heard this already", fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Text("Jump ahead 1 minute", fontSize = 18.sp, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun TimerCircle(state: PlayerState, size: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    val p = LocalPalette.current
    val timer = state.timer
    Box(
        Modifier.size(size).clip(CircleShape).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = if (state.playing) "Pause" else "Play" },
        Alignment.Center,
    ) {
        if (timer != null) {
            Canvas(Modifier.size(size)) {
                val width = 6.dp.toPx()
                val box = Size(this.size.width - width * 2, this.size.height - width * 2)
                drawArc(p.line, 0f, 360f, false, Offset(width, width), box, style = Stroke(width))
                drawArc(
                    p.accent, -90f, 360f * timer.leftMs / timer.durationMs, false, Offset(width, width), box,
                    style = Stroke(width, cap = StrokeCap.Round),
                )
            }
        }
        Column(Modifier.clearAndSetSemantics { }, Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
            Icon(if (state.playing) Icons.Pause else Icons.Play, null, Modifier.size(size * 0.28f), tint = p.text)
            Text(
                when {
                    state.playing && timer != null -> "${clock(timer.leftMs + 999)} left"
                    state.playing -> "Playing"
                    state.night?.current == null -> "Play"
                    else -> "Paused"
                },
                fontSize = 26.sp, fontWeight = FontWeight.SemiBold, style = tabular(),
            )
        }
    }
}
