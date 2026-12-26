package app.materialbox.tube.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.materialbox.tube.data.Channel
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.NewsState
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.Subscriptions
import app.materialbox.tube.data.YouTube
import app.materialbox.tube.data.trouble
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SubscriptionsScreen(onVideo: (Item) -> Unit, onChannel: (Channel) -> Unit) {
    val container = LocalAppContainer.current; val subs = container.subscriptions; val context = LocalContext.current
    val channels by subs.all.collectAsStateWithLifecycle(); val news by subs.news.collectAsStateWithLifecycle(); val s by subs.state.collectAsStateWithLifecycle()
    val watched by container.prefs.watched.collectAsStateWithLifecycle()
    val me by container.accounts.me.collectAsStateWithLifecycle()
    var said by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { subs.refresh() }
    LaunchedEffect(said) { if (said != null) { delay(4_000); said = null } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) container.scope.launch {
            val found = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)!!.use(Subscriptions::read) }.getOrDefault(emptyList()) }
            val new = subs.add(found)
            said = if (found.isEmpty()) "There were no subscriptions in that file" else if (new == 0) "You already had all of them" else "Added $new channel${if (new == 1) "" else "s"}"
            if (new > 0) subs.refresh(manual = true)
        }
    }
    Subscribed(channels, news.videos, s, said, watched, { pick.launch(arrayOf("*/*")) }, { subs.refresh(manual = true) }, onVideo, onChannel, signedIn = me != null, onMore = subs::more)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun Subscribed(channels: List<Channel>, videos: List<Item>, s: NewsState, said: String?, watched: Map<String, Prefs.Place>, onImport: () -> Unit, onRefresh: () -> Unit, onVideo: (Item) -> Unit, onChannel: (Channel) -> Unit, signedIn: Boolean = false, onMore: () -> Unit = {}) = GlassPage({
    Row(Modifier.fillMaxWidth().padding(start = Edge, end = 8.dp, top = 12.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Subscriptions", Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground)
        if (channels.isNotEmpty() && !signedIn) IconButton(onImport) { Icon(Icons.Rounded.FileOpen, "Add from a file", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    said?.let { Text(it, Modifier.padding(horizontal = Edge, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
}) { top ->
    if (channels.isEmpty() && !signedIn) return@GlassPage Column(Modifier.fillMaxSize().padding(top = top).padding(32.dp).padding(bottomPadding()), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Text("Follow channels without an account", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text("Tap Subscribe under a video or on a channel's page. Your channels stay on this phone. Or sign in under You to see the ones you have.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Text("Without signing in, you can export your YouTube subscriptions at takeout.google.com and open the file here. A NewPipe export works too.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        FilledTonalButton(onImport) { Text("Open a file") }
    }
    val list = rememberLazyListState()
    if (signedIn) WhenNearEnd(list, videos.size, onMore)
    Pulled(s.loading && videos.isNotEmpty(), onRefresh, top) {
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = pagePadding(top), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            if (channels.isNotEmpty()) item("channels") {
                LazyRow(contentPadding = PaddingValues(horizontal = 8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    items(channels, { it.id }) { c ->
                        Column(Modifier.width(84.dp).clip(MaterialTheme.shapes.large).clickable { onChannel(c) }.padding(8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                            Face(c.title, c.image, 56.dp); Text(c.title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            if (s.trouble != null) item("trouble") { Text(s.trouble, Modifier.padding(horizontal = Edge), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (videos.isEmpty() && s.loading) item("loading") { Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { LoadingIndicator() } }
            if (signedIn && videos.isEmpty() && !s.loading && s.trouble == null) item("none") { Text("Nothing new from your channels", Modifier.padding(horizontal = Edge, vertical = 24.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            videoCards(videos, watched, onVideo)
        }
    }
}
