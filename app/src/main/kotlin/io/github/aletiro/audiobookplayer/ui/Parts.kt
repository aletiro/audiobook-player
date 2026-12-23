package io.github.aletiro.audiobookplayer.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import java.io.File

@Composable
fun RoundButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    color: Color = LocalPalette.current.button,
    content: @Composable BoxScope.() -> Unit,
) = Box(
    modifier
        .size(size)
        .clip(CircleShape)
        .background(color)
        .clickable(role = Role.Button, onClick = onClick)
        .semantics { contentDescription = label },
    contentAlignment = Alignment.Center,
    content = content,
)

@Composable
fun IconAction(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) =
    RoundButton(label, onClick, modifier, size = 48.dp, color = Color.Transparent) {
        Icon(icon, null, Modifier.size(26.dp), tint = LocalPalette.current.text)
    }

@Composable
fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val p = LocalPalette.current
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(32.dp))
            .background(if (enabled) p.accent else p.button)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text, color = if (enabled) p.onAccent else p.soft, fontSize = 19.sp, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) = Box(
    modifier
        .heightIn(min = 52.dp)
        .clip(RoundedCornerShape(26.dp))
        .clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 8.dp),
    contentAlignment = Alignment.Center,
) {
    Text(text, color = LocalPalette.current.accent, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
}

@Composable
fun ScreenTitle(text: String, onBack: () -> Unit, modifier: Modifier = Modifier, actions: @Composable () -> Unit = {}) =
    Row(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconAction(Icons.Back, "Back", onBack)
        Text(
            text, Modifier.weight(1f).padding(start = 4.dp).semantics { heading() },
            fontSize = 23.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        actions()
    }

/** The cover, or a plain tile with a book on it. */
@Composable
fun Cover(path: String?, size: Dp, modifier: Modifier = Modifier, corner: Dp = 10.dp) {
    val p = LocalPalette.current
    Box(modifier.size(size).clip(RoundedCornerShape(corner)).background(p.button), contentAlignment = Alignment.Center) {
        if (path == null) {
            Image(Icons.Book, null, Modifier.size(size * 0.45f), colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(p.soft))
        } else {
            AsyncImage(File(path), null, Modifier.size(size), contentScale = ContentScale.Crop)
        }
    }
}
