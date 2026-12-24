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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.aletiro.audiobookplayer.data.AppSettings
import io.github.aletiro.audiobookplayer.data.ThemeChoice

interface SettingsActions {
    fun back() = Unit
    fun change(update: (AppSettings) -> AppSettings) = Unit
    fun chooseFolder() = Unit
    fun setWalking(on: Boolean) = Unit
    fun saveBackup() = Unit
    fun restoreBackup() = Unit
    fun checkForUpdate() = Unit
}

@Composable
fun SettingsScreen(s: AppSettings, folderName: String?, message: String?, version: String, actions: SettingsActions) {
    val p = LocalPalette.current
    var picking by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().background(p.background).safeDrawingPadding()) {
        ScreenTitle("Settings", actions::back)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            message?.let { Text(it, Modifier.padding(vertical = 8.dp), color = p.accent, fontSize = 16.sp) }

            Heading("Night mode")
            Toggle("Turn on by itself", "When you press play during your sleep hours. Not while connected to Android Auto.", s.autoNight) { on ->
                actions.change { it.copy(autoNight = on) }
            }
            Line("Sleep hours start", timeLabel(s.sleepFrom)) { picking = "from" }
            Line("Sleep hours end", timeLabel(s.sleepTo)) { picking = "to" }
            Label("Timer in night mode")
            Choice(listOf(3, 5, 10, 15, 20), s.nightMinutes, { "$it min" }) { v -> actions.change { it.copy(nightMinutes = v) } }

            Heading("All sleep timers")
            Label("Fade out over the last")
            Choice(listOf(10, 30, 45, 60), s.fadeSeconds, { "$it s" }) { v -> actions.change { it.copy(fadeSeconds = v) } }
            Toggle("Turn or shake the phone to restart the timer", "Picking it up or flipping it is enough. It buzzes briefly when it noticed.", s.shake) { on -> actions.change { it.copy(shake = on) } }
            Toggle("Keep playing while I walk", "Steps restart the timer. Android asks for permission to notice them.", s.walking, actions::setWalking)

            Heading("Look")
            Choice(ThemeChoice.entries, s.theme, { listOf("Like phone", "Light", "Black")[it.ordinal] }) { v -> actions.change { it.copy(theme = v) } }
            Text("Night mode is always dark.", Modifier.padding(top = 6.dp), color = p.soft, fontSize = 15.sp)

            Heading("Library")
            Line("Folder", folderName ?: "Not chosen", actions::chooseFolder)

            Heading("Backup")
            Text("One file with your positions, speeds and bookmarks. The audio files aren't in it.", color = p.soft, fontSize = 15.sp, lineHeight = 21.sp)
            Line("Save a backup", "", actions::saveBackup)
            Line("Restore a backup", "", actions::restoreBackup)

            Heading("App")
            Toggle("Look for new versions", "Asks GitHub once when the app opens. Nothing else in the app uses the internet.", s.checkUpdates) { on ->
                actions.change { it.copy(checkUpdates = on) }
            }
            Line("Version $version", "Check now", actions::checkForUpdate)
        }
    }
    picking?.let { which ->
        TimeDialog(if (which == "from") "Sleep hours start" else "Sleep hours end", if (which == "from") s.sleepFrom else s.sleepTo, { picking = null }) { v ->
            actions.change { if (which == "from") it.copy(sleepFrom = v) else it.copy(sleepTo = v) }
            picking = null
        }
    }
}

private fun timeLabel(minutes: Int) = "%02d:%02d".format(java.util.Locale.ROOT, minutes / 60, minutes % 60)

@Composable
private fun Heading(text: String) = Text(
    text, Modifier.padding(top = 28.dp, bottom = 6.dp).semantics { heading() },
    color = LocalPalette.current.accent, fontSize = 16.sp, fontWeight = FontWeight.Bold,
)

@Composable
private fun Label(text: String) = Text(text, Modifier.padding(top = 12.dp, bottom = 8.dp), fontSize = 17.sp)

@Composable
private fun Toggle(title: String, detail: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).padding(vertical = 10.dp),
    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(title, fontSize = 17.sp)
        Text(detail, color = LocalPalette.current.soft, fontSize = 15.sp, lineHeight = 20.sp)
    }
    Switch(on, null)
}

@Composable
private fun Line(title: String, value: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 52.dp).padding(vertical = 8.dp),
    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    Text(title, Modifier.weight(1f), fontSize = 17.sp)
    Text(value, color = LocalPalette.current.accent, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Choice(options: List<T>, current: T, label: (T) -> String, onPick: (T) -> Unit) =
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, option ->
            SegmentedButton(option == current, { onPick(option) }, SegmentedButtonDefaults.itemShape(i, options.size), icon = {}) {
                Text(label(option), fontSize = 15.sp, maxLines = 1)
            }
        }
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(title: String, minutes: Int, onClose: () -> Unit, onPick: (Int) -> Unit) {
    val state = rememberTimePickerState(minutes / 60, minutes % 60, is24Hour = true)
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = { TimePicker(state) },
        confirmButton = { QuietButton("Save", { onPick(state.hour * 60 + state.minute) }) },
        dismissButton = { QuietButton("Cancel", onClose) },
    )
}
