package app.materialbox.tube.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.materialbox.tube.attempt
import app.materialbox.tube.data.Save
import app.materialbox.tube.data.trouble
import app.materialbox.tube.ui.GlassSheet
import app.materialbox.tube.ui.LocalAppContainer
import kotlinx.coroutines.launch

/** The account's playlists, with a tick at the ones the video is in. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SaveSheet(video: String, onDismiss: () -> Unit) = GlassSheet(onDismiss) {
    val container = LocalAppContainer.current
    var lists by remember { mutableStateOf<List<Save>?>(null) }; var trouble by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(video) { attempt { container.youtube.saves(video) }.fold({ lists = it }, { trouble = trouble(it) }) }
    fun mark(id: String, on: Boolean) { lists = lists?.map { if (it.id == id) it.copy(on = on) else it } }
    Text("Save to", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
    trouble?.let { Text(it, Modifier.padding(horizontal = 24.dp, vertical = 8.dp), MaterialTheme.colorScheme.onSurfaceVariant) }
    val all = lists
    if (all == null) { if (trouble == null) Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { LoadingIndicator() } }
    else LazyColumn(Modifier.padding(horizontal = 12.dp).padding(bottom = 16.dp)) {
        items(all, { it.id }) { l ->
            Row(
                Modifier.fillMaxWidth().clip(CircleShape).toggleable(l.on, role = Role.Checkbox) { on ->
                    trouble = null; mark(l.id, on)
                    container.scope.launch { attempt { container.youtube.save(video, l.id, on) }.onFailure { mark(l.id, !on); trouble = trouble(it) } }
                }.padding(horizontal = 16.dp, vertical = 12.dp),
                Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
            ) { Checkbox(l.on, null); Text(l.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        if (all.isEmpty()) item { Text("You have no playlists yet", Modifier.padding(12.dp), MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
