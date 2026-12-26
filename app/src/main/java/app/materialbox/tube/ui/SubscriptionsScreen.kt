package app.materialbox.tube.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.materialbox.tube.data.Channel
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Kind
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
fun SubscriptionsScreen(onVideo: (Item) -> Unit, onChannel: (Channel) -> Unit, onAll: () -> Unit) {
    val container = LocalAppContainer.current; val subs = container.subscriptions; val context = LocalContext.current
    val channels by subs.all.collectAsStateWithLifecycle(); val news by subs.news.collectAsStateWithLifecycle(); val s by subs.state.collectAsStateWithLifecycle()
    val watched by container.prefs.watched.collectAsStateWithLifecycle()
    val me by container.accounts.me.collectAsStateWithLifecycle()
    val seen by subs.seen.collectAsStateWithLifecycle(); var kind by rememberSaveable { mutableStateOf(Kind.ALL) }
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
    Subscribed(channels, news.videos, s, said, watched, { pick.launch(arrayOf("*/*")) }, { subs.refresh(manual = true) }, onVideo, onChannel, signedIn = me != null, onMore = subs::more, seen = seen, kind = kind, onKind = { kind = it }, onAll = onAll, shorts = container.prefs.choices.collectAsStateWithLifecycle().value.shorts)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun Subscribed(channels: List<Channel>, videos: List<Item>, s: NewsState, said: String?, watched: Map<String, Prefs.Place>, onImport: () -> Unit, onRefresh: () -> Unit, onVideo: (Item) -> Unit, onChannel: (Channel) -> Unit, signedIn: Boolean = false, onMore: () -> Unit = {}, seen: Map<String, String> = emptyMap(), kind: Kind = Kind.ALL, onKind: (Kind) -> Unit = {}, onAll: () -> Unit = {}, shorts: Boolean = true) = GlassPage({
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
    // Without an account there's nothing but videos and what's live now, so only what there is can be picked.
    @Suppress("NAME_SHADOWING") val kind = if (kind == Kind.SHORTS && !shorts) Kind.ALL else kind
    val kinds = Kind.entries.filter { k -> (shorts || k != Kind.SHORTS) && (k == Kind.ALL || k == kind || signedIn || videos.any(k.has)) }
    val shown = remember(videos, kind, shorts) { videos.filter { kind.has(it) && (shorts || !it.short) } }
    // Something rare could be asked for forever.
    if (signedIn && (kind == Kind.ALL || videos.size < 200)) WhenNearEnd(list, videos.size, onMore)
    Pulled(s.loading && videos.isNotEmpty(), onRefresh, top) {
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = pagePadding(top), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            if (channels.isNotEmpty()) item("channels") { ChannelStrip(channels, remember(videos, shorts) { if (shorts) videos else videos.filter { !it.short } }, seen, onChannel, onAll) }
            if (videos.isNotEmpty() && kinds.size > 1) item("kinds") { Picks(kinds.map { it.label }, kinds.indexOf(kind)) { onKind(kinds[it]) } }
            if (s.trouble != null) item("trouble") { Text(s.trouble, Modifier.padding(horizontal = Edge), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (videos.isEmpty() && s.loading) item("loading") { Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { LoadingIndicator() } }
            if (shown.isEmpty() && !s.loading && s.trouble == null && (signedIn || videos.isNotEmpty())) item("none") { Text(if (kind == Kind.ALL) "Nothing new from your channels" else if (kind == Kind.TODAY) "Nothing new today" else "No ${if (kind == Kind.LIVE) "live videos" else kind.label} from your channels right now", Modifier.padding(horizontal = Edge, vertical = 24.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            videoCards(shown, watched, onVideo)
        }
    }
}

/** The channels that have something new come first, with a dot until their page is opened. */
@Composable
private fun ChannelStrip(channels: List<Channel>, videos: List<Item>, seen: Map<String, String>, onChannel: (Channel) -> Unit, onAll: () -> Unit) {
    val fresh = remember(channels, videos) { Subscriptions.fresh(channels, videos) }; val dots = remember(fresh, videos, seen) { Subscriptions.unseen(fresh, videos, seen) }
    val order = remember(channels, fresh) { channels.sortedByDescending { it.id in fresh } }
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f).fadingEnd(), contentPadding = PaddingValues(start = 8.dp, end = 24.dp)) {
            items(order, { it.id }) { c ->
                Column(Modifier.width(88.dp).clip(MaterialTheme.shapes.large).clickable { onChannel(c) }.padding(8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                    DottedFace(c, c.id in dots, 68.dp)
                    Text(c.title, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        TextButton(onAll, Modifier.padding(end = 4.dp)) { Text("All") }
    }
}

@Composable
private fun DottedFace(c: Channel, dot: Boolean, size: Dp) = Box(if (dot) Modifier.semantics { contentDescription = "New" } else Modifier) {
    Face(c.title, c.image, size)
    if (dot) Box(Modifier.align(Alignment.BottomEnd).size(20.dp).background(MaterialTheme.colorScheme.background, CircleShape).padding(3.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
}

private fun Modifier.fadingEnd() = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent(); drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), size.width - 24.dp.toPx(), size.width), blendMode = BlendMode.DstIn)
}

/** Every channel, by name. */
@Composable
fun ChannelsScreen(onChannel: (Channel) -> Unit, onBack: () -> Unit) {
    val subs = LocalAppContainer.current.subscriptions
    val channels by subs.all.collectAsStateWithLifecycle(); val news by subs.news.collectAsStateWithLifecycle(); val seen by subs.seen.collectAsStateWithLifecycle()
    AllChannels(channels, remember(channels, news, seen) { Subscriptions.unseen(Subscriptions.fresh(channels, news.videos), news.videos, seen) }, subs::toggle, onChannel, onBack)
}

@Composable
internal fun AllChannels(channels: List<Channel>, dots: Set<String>, onFollow: (Channel) -> Unit, onChannel: (Channel) -> Unit, onBack: () -> Unit) = GlassPage({
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = Edge, top = 12.dp, bottom = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
        Text("Channels", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
        Text("${channels.size}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}) { top ->
    // What's unfollowed stays until the page is left, so a wrong tap can be undone.
    var all by remember { mutableStateOf(channels) }
    LaunchedEffect(channels) { all = (all.map { o -> channels.firstOrNull { it.id == o.id || it.title == o.title } ?: o } + channels).distinctBy { it.id }.sortedBy { it.title.lowercase() } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = pagePadding(top)) {
        items(all, { it.id }) { c ->
            Row(Modifier.fillMaxWidth().clickable { onChannel(c) }.padding(horizontal = Edge, vertical = 10.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                DottedFace(c, c.id in dots, 48.dp)
                Text(c.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (c.known) FollowButton(channels.any { it.id == c.id }) { onFollow(c) }
            }
        }
    }
}
