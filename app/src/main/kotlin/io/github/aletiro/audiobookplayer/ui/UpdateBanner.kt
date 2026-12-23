package io.github.aletiro.audiobookplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.aletiro.audiobookplayer.update.Release
import io.github.aletiro.audiobookplayer.update.UpdateState
import java.io.File

interface UpdateActions {
    fun download(release: Release) = Unit
    fun later(release: Release) = Unit
    fun allow() = Unit
    fun install(file: File) = Unit
}

/** Shown in the library, never over the player. */
@Composable
fun UpdateBanner(state: UpdateState, skipped: Long, actions: UpdateActions) {
    val p = LocalPalette.current
    if (state is UpdateState.Available && state.release.versionCode == skipped) return
    if (state is UpdateState.Idle || state is UpdateState.Checking || state is UpdateState.Current) return
    if (state is UpdateState.Failed && state.release == null) return
    Column(Modifier.fillMaxWidth().padding(16.dp, 4.dp).clip(RoundedCornerShape(16.dp)).background(p.selected).padding(16.dp)) {
        val title = when (state) {
            is UpdateState.Available -> "Version ${state.release.versionName} is ready"
            is UpdateState.Downloading -> "Downloading version ${state.release.versionName}…"
            is UpdateState.NeedsPermission -> "Android asks you to allow updates from this app first."
            is UpdateState.Ready -> "Version ${state.release.versionName} is downloaded"
            is UpdateState.Failed -> state.message
            else -> ""
        }
        Text(title, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
        when (state) {
            is UpdateState.Available -> Row {
                QuietButton("Update now", { actions.download(state.release) })
                QuietButton("Later", { actions.later(state.release) })
            }
            is UpdateState.Downloading -> {
                val m = Modifier.fillMaxWidth().padding(top = 12.dp)
                val progress = state.progress
                if (progress == null) LinearProgressIndicator(m) else LinearProgressIndicator({ progress }, m)
            }
            is UpdateState.NeedsPermission -> Row {
                QuietButton("Open settings", actions::allow)
                QuietButton("Continue", { actions.download(state.release) })
            }
            is UpdateState.Ready -> QuietButton("Install", { actions.install(state.file) })
            is UpdateState.Failed -> state.release?.let { r -> QuietButton("Try again", { actions.download(r) }) }
            else -> Unit
        }
    }
}
