package app.materialbox.tube.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.materialbox.tube.data.Download
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.bytesName
import app.materialbox.tube.player.SavedSheet
import app.materialbox.tube.player.part
import app.materialbox.tube.player.status

/** Everything that's saved on the phone, and what's on its way. */
@Composable
fun DownloadsScreen(onVideo: (Item) -> Unit, onBack: () -> Unit) {
    val container = LocalAppContainer.current; val downloads = container.downloads
    val all by downloads.all.collectAsStateWithLifecycle(); val got by downloads.got.collectAsStateWithLifecycle(); val waiting by downloads.waiting.collectAsStateWithLifecycle(); val watched by container.prefs.watched.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<String?>(null) }
    DownloadList(all, got, waiting, watched, onVideo, { open = it.id }, onBack)
    all.firstOrNull { it.id == open }?.let { SavedSheet(it, downloads) { open = null } }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DownloadList(all: List<Download>, got: Map<String, Long>, waiting: Boolean, watched: Map<String, Prefs.Place>, onVideo: (Item) -> Unit, onMore: (Download) -> Unit, onBack: () -> Unit) = GlassPage({
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = Edge, top = 12.dp, bottom = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
        Text("Downloads", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        all.filter { it.done }.sumOf { it.bytes }.takeIf { it > 0 }?.let { Text(bytesName(it), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
    }
}) { top ->
    if (all.isEmpty()) return@GlassPage Box(Modifier.fillMaxSize().padding(Edge), Alignment.Center) { Text("Nothing downloaded yet. Open a video and press Download.", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    val first = remember(all) { all.lastOrNull { !it.done && it.trouble == null }?.id }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = pagePadding(top), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(all, { it.id }) { d ->
            Row(Modifier.fillMaxWidth().padding(start = Edge, end = 4.dp).clip(MaterialTheme.shapes.large).clickable { if (d.trouble == null) onVideo(d.item) else onMore(d) }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Box(Modifier.width(144.dp)) { Thumbnail(d.item, d.item.part(watched)) }
                Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                    Text(d.item.name(), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(d.status(got[d.id], waiting, d.id == first), style = MaterialTheme.typography.bodySmall, color = if (d.trouble != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                    if (!d.done && d.trouble == null && d.id == first) d.part(got[d.id])?.let { p -> LinearWavyProgressIndicator({ p }, Modifier.fillMaxWidth()) }
                }
                IconButton({ onMore(d) }) { Icon(Icons.Rounded.MoreVert, "Options for ${d.item.title}") }
            }
        }
    }
}
