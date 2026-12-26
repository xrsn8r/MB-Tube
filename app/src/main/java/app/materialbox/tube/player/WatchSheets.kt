package app.materialbox.tube.player

import app.materialbox.tube.ui.name
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.materialbox.tube.data.About
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.day
import app.materialbox.tube.data.line
import app.materialbox.tube.ui.GlassSheet
import app.materialbox.tube.ui.Thumbnail
import app.materialbox.tube.ui.number
import app.materialbox.tube.ui.rememberReorder
import java.text.DateFormat
import java.util.Date

/** One thing to do in a sheet. */
@Composable
internal fun MenuRow(icon: ImageVector, label: String, about: String? = null, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
    Arrangement.spacedBy(20.dp), Alignment.CenterVertically,
) {
    Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    if (about != null) Text(about, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}

/** When it stops, in a few words. */
internal fun Sleep?.told(): String? = this?.let { s -> s.until?.let { "At " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it)) } ?: "After this video" }

/** What else can be done with the open video. */
@Composable
internal fun MoreMenu(s: PlayState, signedIn: Boolean, download: String, queued: Int, sleep: Sleep?, onSheet: (Sheet) -> Unit) = Column(Modifier.padding(bottom = 16.dp)) {
    if (!s.live) MenuRow(if (download == "Downloaded") Icons.Rounded.DownloadDone else Icons.Rounded.Download, download) { onSheet(Sheet.DOWNLOAD) }
    if (signedIn) MenuRow(Icons.AutoMirrored.Rounded.PlaylistAdd, "Save to playlist") { onSheet(Sheet.SAVE) }
    if (s.about?.chapters?.isNotEmpty() == true) MenuRow(Icons.AutoMirrored.Rounded.ViewList, "Chapters") { onSheet(Sheet.CHAPTERS) }
    MenuRow(Icons.AutoMirrored.Rounded.PlaylistPlay, "Queue", if (queued > 0) "$queued" else null) { onSheet(Sheet.QUEUE) }
    MenuRow(Icons.Rounded.Bedtime, "Sleep timer", sleep.told()) { onSheet(Sheet.SLEEP) }
}

/** Everything YouTube tells about the video. */
@Composable
internal fun Details(a: About, title: String, dislikes: String? = null) = Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 32.dp), Arrangement.spacedBy(20.dp)) {
    Text(a.title ?: title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    val told = listOfNotNull(a.likes.number()?.let { it to "Likes" }, dislikes?.let { it to "Dislikes" }, a.views.number()?.let { it.removeSuffix(" views").removeSuffix(" view") to "Views" }, a.day()?.let { it to "Published" })
    if (told.isNotEmpty()) Row(Modifier.fillMaxWidth()) {
        for ((n, what) in told) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(n, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(what, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
    SelectionContainer { Text(a.description?.takeIf { it.isNotBlank() } ?: "This video has no description.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
}

/** What was lined up. A row plays when it's tapped and moves by its handle. */
@Composable
internal fun QueueList(queue: List<Item>, onPlay: (String) -> Unit, onMove: (String, Int) -> Unit, onRemove: (String) -> Unit, onClear: () -> Unit) = Column(Modifier.heightIn(min = 220.dp)) {
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Queue", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        if (queue.isNotEmpty()) TextButton(onClear) { Text("Clear") }
    }
    if (queue.isEmpty()) Text("Nothing yet. Press and hold a video, or tap the three dots under it, to play it next or add it here.", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
    val list = rememberLazyListState(); val byId = queue.associateBy { it.video!! }
    val rows = rememberReorder(list, remember(queue) { queue.map { it.video!! } }, onMove)
    LazyColumn(Modifier.fillMaxWidth(), list) {
        items(rows.order.mapNotNull(byId::get), { it.video!! }) { v ->
            val id = v.video!!
            Row(rows.row(this, id).fillMaxWidth().clickable(onClickLabel = "Play") { onPlay(id) }.padding(start = 4.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                Box(rows.handle(id).size(44.dp), Alignment.Center) { Icon(Icons.Rounded.DragHandle, "Move", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                Box(Modifier.width(104.dp)) { Thumbnail(v.copy(badge = null), null) }
                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(v.name(), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    v.line()?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                IconButton({ onRemove(id) }) { Icon(Icons.Rounded.Close, "Remove", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}
