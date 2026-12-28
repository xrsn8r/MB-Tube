package app.materialbox.tube.ui

import android.os.StatFs
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.materialbox.tube.data.Download
import app.materialbox.tube.data.Downloads
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.bytesName
import app.materialbox.tube.player.SavedSheet
import app.materialbox.tube.player.part
import app.materialbox.tube.player.status
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Everything that's saved on the phone, and what's on its way. */
@Composable
fun DownloadsScreen(onVideo: (Item) -> Unit, onBack: () -> Unit) {
    val container = LocalAppContainer.current; val context = LocalContext.current; val downloads = container.downloads
    val all by downloads.all.collectAsStateWithLifecycle(); val got by downloads.got.collectAsStateWithLifecycle(); val waiting by downloads.waiting.collectAsStateWithLifecycle(); val watched by container.prefs.watched.collectAsStateWithLifecycle()
    val history by container.history.state.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<String?>(null) }; var clearing by remember { mutableStateOf(false) }
    val free by produceState(0L, all) { value = withContext(Dispatchers.IO) { runCatching { StatFs(context.filesDir.path).availableBytes }.getOrDefault(0) } }
    // Once it's over, a video has no place to carry on from any more.
    val over = remember(all, watched, history) { val seen = history.mapTo(HashSet()) { it.video }; all.filter { it.done && it.id in seen && it.id !in watched } }
    DownloadList(all, got, waiting, watched, onVideo, { open = it.id }, onBack, free, over, { clearing = true }) { if (it.paused) downloads.again(it.id) else downloads.pause(it.id) }
    all.firstOrNull { it.id == open }?.let { SavedSheet(it, downloads) { open = null } }
    if (clearing) GlassSheet({ clearing = false }) {
        Column(Modifier.padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 24.dp), Arrangement.spacedBy(12.dp)) {
            Text("Remove what you've watched?", style = MaterialTheme.typography.titleLarge)
            over.take(6).forEach { Text(it.item.name(), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            if (over.size > 6) Text("And ${over.size - 6} more", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { MainButton("Remove ${over.size}", { over.forEach { downloads.remove(it.id) }; clearing = false }); QuietButton("Cancel", { clearing = false }) }
        }
    }
}

/** What's ready first, then what's on its way. */
@Composable
internal fun DownloadList(
    all: List<Download>, got: Map<String, Long>, waiting: Boolean, watched: Map<String, Prefs.Place>, onVideo: (Item) -> Unit, onMore: (Download) -> Unit, onBack: () -> Unit,
    free: Long = 0, over: List<Download> = emptyList(), onClear: () -> Unit = {}, onPause: (Download) -> Unit = {},
) {
    val list = rememberLazyListState(); val (ready, coming) = remember(all) { all.partition { it.done } }
    if (all.isEmpty()) KeepLight() else LitBy((ready.firstOrNull() ?: coming.first()).item.image)
    GlassPage({ PageHead("Downloads", onBack) }, list) { top ->
        if (all.isEmpty()) return@GlassPage Box(Modifier.fillMaxSize().padding(32.dp), Alignment.Center) { Text("Nothing downloaded yet. Open a video and press Download.", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center) }
        val first = remember(all) { all.lastOrNull { it.going }?.id }
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = pagePadding(top), verticalArrangement = Arrangement.spacedBy(LineGap)) {
            item("room") { Room(ready.sumOf { it.bytes }, over.sumOf { it.bytes }, free, onClear) }
            if (ready.isNotEmpty()) item("ready") { PartTitle("Ready") { Small("${ready.size}") } }
            items(ready, { it.id }) { d ->
                VideoLine(d.item, d.item.part(watched), under = listOfNotNull(d.item.told().first, d.status(null, false, false)).joinToString("\n"), onLong = { onMore(d) }, end = { IconButton({ onMore(d) }) { Icon(Icons.Rounded.MoreVert, "Options for ${d.item.title}", tint = MaterialTheme.colorScheme.onSurfaceVariant) } }) { onVideo(d.item) }
            }
            if (coming.isNotEmpty()) item("coming") { PartTitle("On its way") }
            items(coming, { it.id }) { d ->
                Column {
                    VideoLine(d.item, null, under = d.status(got[d.id], waiting, d.id == first), trouble = d.trouble != null, onLong = { onMore(d) }, end = {
                        if (d.trouble != null) IconButton({ onMore(d) }) { Icon(Icons.Rounded.MoreVert, "Options for ${d.item.title}") }
                        else IconButton({ onPause(d) }) { Icon(if (d.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (d.paused) "Go on with ${d.item.title}" else "Pause ${d.item.title}") }
                    }) { if (d.trouble == null) onVideo(d.item) else onMore(d) }
                    d.part(got[d.id])?.takeIf { d.trouble == null && (d.id == first || d.paused) }?.let { p -> Box(Modifier.padding(horizontal = Edge).padding(top = 2.dp, bottom = 6.dp).fillMaxWidth().height(4.dp).background(veil(), CircleShape)) { Box(Modifier.fillMaxWidth(p).fillMaxHeight().background(glowColour(), CircleShape)) } }
                }
            }
        }
    }
}

/** How much room the downloads take, and how much there is. */
@Composable
private fun Room(used: Long, over: Long, free: Long, onClear: () -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = Edge).padding(bottom = 4.dp).clip(MaterialTheme.shapes.extraLarge).background(veil(0.1f)).padding(horizontal = 18.dp, vertical = 16.dp), Arrangement.spacedBy(12.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) { Text(if (used > 0) bytesName(used) else "0 MB", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall); if (free > 0) Small("${bytesName(free)} free") }
    val glow = glowColour(); val soft = MaterialTheme.colorScheme.onSurfaceVariant; val rest = veil()
    // What's been watched is shown apart, as it can go.
    val parts = listOf(used - over to glow, over to soft, free to rest).filter { it.first > 0 }; val whole = parts.sumOf { it.first }.coerceAtLeast(1)
    Row(Modifier.fillMaxWidth().height(10.dp), Arrangement.spacedBy(4.dp)) { parts.forEach { (n, colour) -> Box(Modifier.weight((n.toFloat() / whole).coerceAtLeast(0.02f)).fillMaxHeight().background(colour, CircleShape)) } }
    if (over > 0) Row(verticalAlignment = Alignment.CenterVertically) { Small("Watched ones take ${bytesName(over)}.", Modifier.weight(1f, fill = false)); SmallLink("Clear them", onClear) }
}
