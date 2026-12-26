package app.materialbox.tube.player

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.materialbox.tube.data.Download
import app.materialbox.tube.data.Downloads
import app.materialbox.tube.data.bytesName
import app.materialbox.tube.ui.GlassSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** How much of it there is, or null when that isn't known yet. */
internal fun Download.part(got: Long?): Float? = if (done) 1f else if (got == null || bytes <= 0) null else (got.toFloat() / bytes).coerceIn(0f, 1f)

/** How it's going, in a few words. */
internal fun Download.status(got: Long?, waiting: Boolean, first: Boolean): String = when {
    done -> "${sizeName(size)} \u00b7 ${bytesName(bytes)}"
    trouble != null -> trouble
    waiting -> "Waiting for a connection"
    !first -> "Waiting its turn"
    got == null || bytes <= 0 -> "Starting\u2026"
    else -> "${(part(got)!! * 100).toInt()}% of ${bytesName(bytes)}"
}

/** What the button under a video says. */
@Composable
internal fun downloadLabel(downloads: Downloads, id: String?): String {
    val all by downloads.all.collectAsStateWithLifecycle(); val got by downloads.got.collectAsStateWithLifecycle()
    val d = all.firstOrNull { it.id == id } ?: return "Download"
    return if (d.done) "Downloaded" else if (d.trouble != null) "Download failed" else d.part(got[d.id])?.let { "${(it * 100).toInt()}%" } ?: "Waiting"
}

/** The sizes to save the open video in or, once it's saved or on its way, how that's going. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DownloadSheet(s: PlayState, downloads: Downloads, onDismiss: () -> Unit) {
    val item = s.item ?: return; val context = LocalContext.current
    val all by downloads.all.collectAsStateWithLifecycle(); val mine = all.firstOrNull { it.id == item.video }
    if (mine != null) return SavedSheet(mine, downloads, onDismiss)
    // Without it the download still works, but there's no notification to see it by.
    val asking = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val streams by produceState<Streams?>(null, s.video) { value = s.video?.let { v -> withContext(Dispatchers.Default) { streamsOf(v) } } }
    GlassSheet(onDismiss) {
        val found = streams
        if (found == null || found.sizes.isEmpty()) {
            Text("Download", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
            Text(if (found == null) "Waiting for the video\u2026" else "YouTube doesn't offer this video in a form that can be saved.", Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        } else Choices("Download", found.sizes.map { p ->
            Choice(sizeName(p.size!!), false, found.bytes(p).takeIf { it > 0 }?.let { "About ${bytesName(it)}" }) {
                if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) runCatching { asking.launch(Manifest.permission.POST_NOTIFICATIONS) }
                downloads.add(item.copy(title = s.about?.title ?: item.title), p.size, s.about, s.segments)
            }
        }, onDismiss)
    }
}

/** A video that's saved or on its way, and the way to remove it. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SavedSheet(d: Download, downloads: Downloads, onDismiss: () -> Unit) {
    val got by downloads.got.collectAsStateWithLifecycle(); val waiting by downloads.waiting.collectAsStateWithLifecycle(); val all by downloads.all.collectAsStateWithLifecycle()
    val first = remember(all) { all.lastOrNull { !it.done && it.trouble == null }?.id }
    GlassSheet(onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 24.dp), Arrangement.spacedBy(12.dp)) {
            Text(d.item.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(d.status(got[d.id], waiting, d.id == first).let { if (d.done) "On this phone \u00b7 $it" else it }, color = if (d.trouble != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            if (!d.done && d.trouble == null) d.part(got[d.id])?.let { p -> LinearWavyProgressIndicator({ p }, Modifier.fillMaxWidth()) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (d.trouble != null) Button({ downloads.again(d.id) }) { Text("Try again") }
                FilledTonalButton({ onDismiss(); downloads.remove(d.id) }) { Text(if (d.done) "Remove download" else "Stop and remove") }
            }
        }
    }
}
