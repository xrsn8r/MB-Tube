package app.materialbox.tube.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.materialbox.tube.data.Channel
import app.materialbox.tube.data.Item
import app.materialbox.tube.player.MenuRow
import app.materialbox.tube.player.SaveSheet

/** Opens what can be done with a video in a list. */
internal val LocalItemMenu = staticCompositionLocalOf<(Item) -> Unit> { {} }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ItemMenu(v: Item, onChannel: (Channel) -> Unit, onDone: () -> Unit) {
    val app = LocalAppContainer.current; val context = LocalContext.current; val me by app.accounts.me.collectAsStateWithLifecycle(); var saving by remember(v) { mutableStateOf(false) }
    val id = v.video ?: return
    if (saving) return SaveSheet(id, onDone)
    val playing = app.playing.state.collectAsStateWithLifecycle().value.item != null
    GlassSheet(onDone) {
        Column(Modifier.padding(bottom = 16.dp)) {
            Text(v.name(), Modifier.padding(horizontal = 28.dp).padding(top = 8.dp, bottom = 12.dp), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (playing) MenuRow(Icons.AutoMirrored.Rounded.PlaylistPlay, "Play next") { app.playing.playNext(v); context.say("Plays next"); onDone() }
            MenuRow(Icons.AutoMirrored.Rounded.QueueMusic, if (playing) "Add to queue" else "Play") { app.playing.addToQueue(v); if (playing) context.say("Added to the queue"); onDone() }
            if (me != null) MenuRow(Icons.AutoMirrored.Rounded.PlaylistAdd, "Save to playlist") { saving = true }
            v.channel?.takeIf { it.startsWith("UC") }?.let { c -> MenuRow(Icons.Rounded.AccountCircle, "Go to channel") { onDone(); onChannel(Channel(c, "")) } }
            MenuRow(Icons.Rounded.Share, "Share") { onDone(); context.share("https://youtu.be/$id") }
        }
    }
}
