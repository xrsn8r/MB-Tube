package app.materialbox.tube.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.materialbox.tube.data.Channel
import app.materialbox.tube.data.Day
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Kind
import app.materialbox.tube.data.NewsState
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.Subscriptions
import app.materialbox.tube.data.YouTube
import app.materialbox.tube.data.byDay
import app.materialbox.tube.data.daysAgo
import app.materialbox.tube.data.trouble
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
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

/** The newest first, split by day: the latest big, the rest a line each. */
@Composable
internal fun Subscribed(channels: List<Channel>, videos: List<Item>, s: NewsState, said: String?, watched: Map<String, Prefs.Place>, onImport: () -> Unit, onRefresh: () -> Unit, onVideo: (Item) -> Unit, onChannel: (Channel) -> Unit, signedIn: Boolean = false, onMore: () -> Unit = {}, seen: Map<String, String> = emptyMap(), kind: Kind = Kind.ALL, onKind: (Kind) -> Unit = {}, onAll: () -> Unit = {}, shorts: Boolean = true) {
    val list = rememberLazyListState(); var picking by rememberSaveable { mutableStateOf(kind != Kind.ALL) }
    // Without an account there's nothing but videos and what's live now, so only what there is can be picked.
    @Suppress("NAME_SHADOWING") val kind = if (kind == Kind.SHORTS && !shorts) Kind.ALL else kind
    val kinds = Kind.entries.filter { k -> (shorts || k != Kind.SHORTS) && (k == Kind.ALL || k == kind || signedIn || videos.any(k.has)) }
    val shown = remember(videos, kind, shorts) { videos.filter { kind.has(it) && (shorts || !it.short) } }
    LitBy(shown.firstOrNull()?.image)
    GlassPage({
        PageHead("Subscriptions") {
            if (channels.isNotEmpty() && !signedIn) RoundButton(Icons.Rounded.FileOpen, "Add from a file", onImport)
            if (videos.isNotEmpty() && kinds.size > 1) RoundButton(Icons.Rounded.Tune, "What to show", { picking = !picking; if (!picking) onKind(Kind.ALL) }, on = picking)
        }
        AnimatedVisibility(picking && videos.isNotEmpty() && kinds.size > 1) { Picks(kinds.map { it.label }, kinds.indexOf(kind)) { onKind(kinds[it]) } }
        said?.let { Text(it, Modifier.padding(horizontal = Edge, vertical = 4.dp), glowColour(), style = MaterialTheme.typography.bodyMedium) }
    }, list) { top ->
        if (channels.isEmpty() && !signedIn) return@GlassPage Column(Modifier.fillMaxSize().padding(top = top).padding(32.dp).padding(bottomPadding()), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Text("Follow channels without an account", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text("Tap Subscribe under a video or on a channel's page. Your channels stay on this phone. Or sign in under You to see the ones you have.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Text("Without signing in, you can export your YouTube subscriptions at takeout.google.com and open the file here. A NewPipe export works too.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            QuietButton("Open a file", onImport)
        }
        // Something rare could be asked for forever.
        if (signedIn && (kind == Kind.ALL || videos.size < 200)) WhenNearEnd(list, videos.size, onMore)
        val days = remember(shown) { byDay(shown) { it.daysAgo() } }; val faces = remember(channels) { channels.associateBy { it.id } }
        Pulled(s.loading && videos.isNotEmpty(), onRefresh, top) {
            LazyColumn(Modifier.fillMaxSize(), list, contentPadding = pagePadding(top), verticalArrangement = Arrangement.spacedBy(LineGap)) {
                if (channels.isNotEmpty()) item("channels") { ChannelStrip(channels, remember(videos, shorts) { if (shorts) videos else videos.filter { !it.short } }, seen, onChannel, onAll) }
                if (s.trouble != null) item("trouble") { Text(s.trouble, Modifier.padding(horizontal = Edge, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (videos.isEmpty() && s.loading) item("loading") { Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { Spinner() } }
                if (shown.isEmpty() && !s.loading && s.trouble == null && (signedIn || videos.isNotEmpty())) item("none") { Text(if (kind == Kind.ALL) "Nothing new from your channels" else if (kind == Kind.TODAY) "Nothing new today" else "No ${if (kind == Kind.LIVE) "live videos" else kind.label} from your channels right now", Modifier.padding(horizontal = Edge, vertical = 24.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                days.forEachIndexed { n, (day, those) ->
                    if (day != null) item("day $day") { PartTitle(day.label, Modifier.padding(bottom = 4.dp)) { if (day == Day.TODAY) Small("${those.size} new") } }
                    if (n == 0) bigThenLines(those, watched, faces, onVideo) else videoLines(those, watched, onVideo)
                }
            }
        }
    }
}

/** The channels that have something new come first, with a ring until their page is opened. */
@Composable
private fun ChannelStrip(channels: List<Channel>, videos: List<Item>, seen: Map<String, String>, onChannel: (Channel) -> Unit, onAll: () -> Unit) {
    val fresh = remember(channels, videos) { Subscriptions.fresh(channels, videos) }; val rings = remember(fresh, videos, seen) { Subscriptions.unseen(fresh, videos, seen) }
    val order = remember(channels, fresh) { channels.sortedByDescending { it.id in fresh } }
    LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = Edge - 6.dp)) {
        items(order.take(STRIP), { it.id }) { c -> Named(c.title, { onChannel(c) }) { RingedFace(c, c.id in rings, 64.dp) } }
        item("all") { Named("All", onAll) { Box(Modifier.padding(4.dp).size(56.dp).background(veil(), CircleShape), Alignment.Center) { Icon(Icons.AutoMirrored.Rounded.ArrowForward, null) } } }
    }
}
/** With hundreds of channels, "All" has to stay in reach. */
private const val STRIP = 24

@Composable
private fun Named(name: String, onClick: () -> Unit, face: @Composable () -> Unit) = Column(Modifier.width(78.dp).clip(MaterialTheme.shapes.large).clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
    face(); Text(name, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun RingedFace(c: Channel, ring: Boolean, size: Dp) = Box(Modifier.size(size).then(if (ring) Modifier.semantics { contentDescription = "New" }.border(2.5.dp, glowColour(), CircleShape) else Modifier), Alignment.Center) { Face(c.title, c.image, size - 8.dp) }

/** Every channel, by name. */
@Composable
fun ChannelsScreen(onChannel: (Channel) -> Unit, onBack: () -> Unit) {
    val subs = LocalAppContainer.current.subscriptions
    val channels by subs.all.collectAsStateWithLifecycle(); val news by subs.news.collectAsStateWithLifecycle(); val seen by subs.seen.collectAsStateWithLifecycle()
    AllChannels(channels, remember(channels, news, seen) { Subscriptions.unseen(Subscriptions.fresh(channels, news.videos), news.videos, seen) }, subs::toggle, onChannel, onBack)
}

@Composable
internal fun AllChannels(channels: List<Channel>, dots: Set<String>, onFollow: (Channel) -> Unit, onChannel: (Channel) -> Unit, onBack: () -> Unit) {
    val list = rememberLazyListState(); KeepLight()
    GlassPage({ PageHead("Channels", onBack) { Small("${channels.size}") } }, list) { top ->
        // What's unfollowed stays until the page is left, so a wrong tap can be undone.
        var all by remember { mutableStateOf(channels) }
        LaunchedEffect(channels) { all = (all.map { o -> channels.firstOrNull { it.id == o.id || it.title == o.title } ?: o } + channels).distinctBy { it.id }.sortedBy { it.title.lowercase() } }
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = pagePadding(top)) {
            items(all, { it.id }) { c ->
                Row(Modifier.fillMaxWidth().padding(horizontal = Edge - 8.dp).clip(RoundedCornerShape(24.dp)).clickable { onChannel(c) }.padding(8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    RingedFace(c, c.id in dots, 56.dp)
                    Text(c.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (c.known) FollowButton(channels.any { it.id == c.id }, height = 40.dp) { onFollow(c) }
                }
            }
        }
    }
}
