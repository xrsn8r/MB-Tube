package app.materialbox.tube.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.materialbox.tube.AppContainer
import app.materialbox.common.attempt
import app.materialbox.tube.data.Account
import app.materialbox.tube.data.Code
import app.materialbox.tube.data.Day
import app.materialbox.tube.data.Download
import app.materialbox.tube.data.Downloads
import app.materialbox.tube.data.GroupPages
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.SignIn
import app.materialbox.tube.data.YouTube
import app.materialbox.tube.data.byDay
import app.materialbox.tube.data.playable
import app.materialbox.tube.data.seenDaysAgo
import app.materialbox.tube.data.trouble
import app.materialbox.tube.lineUpList
import app.materialbox.tube.player.sizeName
import coil3.compose.AsyncImage
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** What the account has. */
data class YouState(val history: List<Item> = emptyList(), val lists: List<Item> = emptyList(), val loading: Boolean = false, val trouble: String? = null)

class YouModel(private val app: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(YouState())
    val state: StateFlow<YouState> = _state
    private var job: Job? = null
    private var whose: Account? = null

    /** Again each time the page is opened, since it changes with every video. What was there stays until then. */
    fun load(me: Account?) {
        job?.cancel()
        if (me?.name != whose?.name || me?.about != whose?.about) _state.value = YouState()
        whose = me
        if (me == null) return
        _state.value = _state.value.copy(loading = true, trouble = null)
        job = viewModelScope.launch {
            val lists = launch { attempt { app.youtube.playlists() }.onSuccess { g -> _state.value = _state.value.copy(lists = g.items.filter { it.video == null && it.page != null }.distinctBy { it.page }) }.onFailure { _state.value = _state.value.copy(trouble = trouble(it)) } }
            attempt { app.youtube.history() }.onSuccess { g -> _state.value = _state.value.copy(history = g.playable().distinctBy { it.video }.take(20)) }.onFailure { _state.value = _state.value.copy(trouble = trouble(it)) }
            lists.join(); _state.value = _state.value.copy(loading = false)
        }
    }
}

/** The address of a playlist's page. YouTube puts "VL" before the playlist's own name. */
internal val Item.page: String? get() = channel?.takeIf { it.startsWith("VL") } ?: playlist?.let { if (it.startsWith("VL")) it else "VL$it" } ?: channel?.takeIf { it.startsWith("FE") }

@Composable
fun YouScreen(onVideo: (Item) -> Unit, onList: (title: String, id: String?) -> Unit, onDownloads: () -> Unit, onSettings: () -> Unit) {
    val container = LocalAppContainer.current; val accounts = container.accounts; val model = viewModel { YouModel(container) }
    val all by accounts.all.collectAsStateWithLifecycle(); val me by accounts.me.collectAsStateWithLifecycle(); val signIn by accounts.signIn.collectAsStateWithLifecycle()
    val s by model.state.collectAsStateWithLifecycle(); val here by container.history.state.collectAsStateWithLifecycle(); val watched by container.prefs.watched.collectAsStateWithLifecycle()
    var choosing by remember { mutableStateOf(false) }
    LaunchedEffect(me?.name, me?.about) { model.load(me) }
    You(me, signIn, if (me == null) s.copy(history = here.take(20)) else s.copy(history = s.history.knownFrom(here)), watched, accounts::start, accounts::stop, { choosing = true }, onVideo, onList, onDownloads, onSettings) { model.load(me) }
    if (choosing && me != null) GlassSheet({ choosing = false }) { AccountChoices(all, { accounts.use(it); choosing = false }) { accounts.signOut(); choosing = false } }
}

/** YouTube doesn't say when something was watched, but this phone knows it of what was watched here. */
internal fun List<Item>.knownFrom(here: List<Item>): List<Item> { val times = here.associate { it.video to it.seen }; return map { it.copy(seen = times[it.video]) } }

/** What's been watched, split by day, each only once. Those on top that don't say when were watched elsewhere, after the ones here: today. */
internal fun daysOf(history: List<Item>): List<Pair<Day?, List<Item>>> {
    val days = byDay(history) { it.seenDaysAgo() }
    return if (days.size < 2) days else days.groupBy({ it.first ?: Day.TODAY }, { it.second }).map { (day, those) -> day to those.flatten() }
}

/** What to carry on with first, then the playlists and the history. */
@Composable
internal fun You(me: Account?, signIn: SignIn, s: YouState, watched: Map<String, Prefs.Place>, onSignIn: () -> Unit, onStop: () -> Unit, onAccount: () -> Unit, onVideo: (Item) -> Unit, onList: (String, String?) -> Unit, onDownloads: () -> Unit = {}, onSettings: () -> Unit = {}, onAgain: () -> Unit) {
    val list = rememberLazyListState(); val open = remember(s.history, watched) { s.history.firstOrNull { v -> v.part(watched).let { it != null && it < 0.95f } } }
    LitBy((open ?: s.history.firstOrNull())?.image)
    GlassPage({
        Row(Modifier.fillMaxWidth().padding(horizontal = Edge).padding(top = 8.dp, bottom = 6.dp).heightIn(min = 52.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            if (me == null) Text("You", Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge)
            else Row(Modifier.weight(1f).clip(CircleShape).clickable(onClickLabel = "Switch or sign out", onClick = onAccount), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Face(me.name, me.image, 48.dp)
                Column { Text("Hi, ${me.name.trim().substringBefore(' ')}", style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis); me.about?.let { Small(it) } }
            }
            RoundButton(Icons.Rounded.Download, "Downloads", onDownloads); RoundButton(Icons.Rounded.Settings, "Settings", onSettings)
        }
    }, list) { top ->
        val days = remember(s.history, open) { daysOf(s.history.filter { it.video != open?.video }) }
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = pagePadding(top), verticalArrangement = Arrangement.spacedBy(LineGap)) {
            if (open != null) item("open") { CarryOn(open, open.part(watched) ?: 0f, watched[open.video]) { onVideo(open) } }
            if (me == null) item("account") { SigningIn(signIn, onSignIn, onStop) }
            if (s.lists.isNotEmpty()) item("lists") {
                Column(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(10.dp)) {
                    PartTitle("Playlists")
                    LazyRow(contentPadding = PaddingValues(horizontal = Edge), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(s.lists, { it.page!! }) { l -> Pile(l) { onList(l.title, l.page) } } }
                }
            }
            if (s.history.isNotEmpty()) item("history") { PartTitle("History") { SmallLink("See all") { onList("History", null) } } }
            days.forEach { (day, those) ->
                if (day != null) item("day $day") { DayName(day) }
                videoLines(those, watched, onVideo)
            }
            if (s.trouble != null) item("trouble") {
                Column(Modifier.padding(horizontal = Edge, vertical = 12.dp), Arrangement.spacedBy(12.dp)) { Text(s.trouble, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); QuietButton("Try again", onAgain) }
            } else if (s.loading && s.lists.isEmpty()) loadingMore()
        }
    }
}

@Composable
internal fun DayName(day: Day) = Text(day.label, Modifier.padding(start = Edge, top = 8.dp, bottom = 2.dp).semantics { heading() }, MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleSmall)

/** The last video that isn't finished. */
@Composable
private fun CarryOn(v: Item, part: Float, place: Prefs.Place?, onClick: () -> Unit) {
    val menu = LocalItemMenu.current; val left = place?.let { it.lengthMs - it.atMs } ?: (v.durationMs * (1 - part)).toLong()
    Box(Modifier.fillMaxWidth().padding(horizontal = Edge).padding(bottom = 8.dp).clip(MaterialTheme.shapes.extraLarge).combinedClickable(onClickLabel = "Carry on watching", onLongClickLabel = "More", onLongClick = { menu(v) }, onClick = onClick)) {
        Thumbnail(v.copy(badge = null), null, RectangleShape)
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f)))).padding(start = 18.dp, end = 18.dp, top = 48.dp, bottom = 30.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Text(v.name(), color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                timeLeft(left)?.let { Text(it, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium) }
            }
            Box(Modifier.size(52.dp).background(Color.White, CircleShape), Alignment.Center) { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(30.dp), Color.Black) }
        }
        WatchedLine(part, Modifier.align(Alignment.BottomCenter).padding(horizontal = 18.dp, vertical = 14.dp))
    }
}

/** How much of a video is left, or null when that isn't known. */
internal fun timeLeft(ms: Long): String? { val minutes = (ms + 59_999) / 60_000; return if (ms <= 0) null else if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min left" else "$minutes min left" }

/** A playlist, with the edges of the videos under its first one. */
@Composable
private fun Pile(l: Item, onClick: () -> Unit) = Column(Modifier.width(150.dp).clip(MaterialTheme.shapes.large).clickable(onClick = onClick), Arrangement.spacedBy(2.dp)) {
    Box(Modifier.padding(top = 12.dp)) {
        Box(Modifier.matchParentSize().padding(horizontal = 18.dp).offset(y = (-12).dp).background(veil(0.12f), MaterialTheme.shapes.large)); Box(Modifier.matchParentSize().padding(horizontal = 9.dp).offset(y = (-6).dp).background(barTint(LocalPageLight.current), MaterialTheme.shapes.large))
        Box(Modifier.background(barTint(LocalPageLight.current), MaterialTheme.shapes.large)) { Thumbnail(l.copy(badge = null), null) }
    }
    Text(l.title, Modifier.padding(start = 2.dp, top = 8.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    (l.badge ?: l.about)?.takeIf { t -> t.any(Char::isDigit) }?.let { Text(if (it.all(Char::isDigit)) "$it videos" else it, Modifier.padding(start = 2.dp, bottom = 4.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

@Composable
private fun Who(a: Account, modifier: Modifier) = Row(modifier, Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    Face(a.name, a.image, 48.dp)
    Column { Text(a.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); a.about?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
}

/** One Google account can have several channels. */
@Composable
internal fun AccountChoices(all: List<Account>, onUse: (Int) -> Unit, onSignOut: () -> Unit) = Column {
    Text("Account", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
    LazyColumn(Modifier.padding(horizontal = 12.dp).weight(1f, fill = false)) {
        itemsIndexed(all) { n, a ->
            Row(Modifier.fillMaxWidth().clip(CircleShape).background(if (a.on) veil() else Color.Transparent).clickable(role = Role.RadioButton) { onUse(n) }.semantics { selected = a.on }.padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Who(a, Modifier.weight(1f)); if (a.on) Icon(Icons.Rounded.Check, null)
            }
        }
    }
    QuietButton("Sign out", onSignOut, Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
}

@Composable
private fun SigningIn(s: SignIn, onStart: () -> Unit, onStop: () -> Unit) = Column(
    Modifier.fillMaxWidth().padding(horizontal = Edge).padding(bottom = 8.dp).clip(MaterialTheme.shapes.extraLarge).background(veil(0.1f)).padding(20.dp), Arrangement.spacedBy(12.dp),
) {
    val context = LocalContext.current
    @Composable fun quiet(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (s.code != null) {
        Text("Enter this code", style = MaterialTheme.typography.titleLarge)
        quiet("Open youtube.com/activate, pick your account and enter the code. Then come back here.")
        Text(s.code, Modifier.fillMaxWidth().padding(vertical = 8.dp), glowColour(), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        MainButton("Copy the code and open YouTube", {
            context.getSystemService(Context.CLIPBOARD_SERVICE).let { (it as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Code", s.code.replace(" ", "-"))) }
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, "https://www.youtube.com/activate".toUri())) }
        }, Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { quiet("Waiting for YouTube…") }; QuietButton("Cancel", onStop) }
    } else {
        Text("Sign in to YouTube", style = MaterialTheme.typography.titleLarge)
        quiet("Get your own recommendations, subscriptions, playlists and history, and like and save videos. You sign in on YouTube's own page, so MB Tube never sees your password.")
        quiet("What you watch here is added to your YouTube history. You can turn that off in Settings.")
        s.trouble?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
        MainButton(if (s.asking) "Getting a code…" else "Sign in", onStart, enabled = !s.asking)
    }
}

class ListModel(app: AppContainer, id: String?) : ViewModel() {
    val stream = Stream(viewModelScope) { GroupPages(app.youtube) { if (id == null) listOf(app.youtube.history()) else topicOf(id)?.let { app.youtube.topic(it.id!!) } ?: app.youtube.playlist(id) } }
}

/** A topic opens as a list too, by this name. */
internal val Topic.asList get() = "topic:$id"
private fun topicOf(id: String?) = Topic.entries.firstOrNull { it.id != null && it.asList == id }

/** A playlist, a topic, or everything that was watched when there's no [id]. */
@Composable
fun ListScreen(title: String, id: String?, onVideo: (Item) -> Unit, onBack: () -> Unit) {
    val container = LocalAppContainer.current; val context = LocalContext.current; val model = viewModel(key = "list $id") { ListModel(container, id) }
    val me by container.accounts.me.collectAsStateWithLifecycle(); val here by container.history.state.collectAsStateWithLifecycle(); val watched by container.prefs.watched.collectAsStateWithLifecycle()
    val own = id == null && me == null
    LaunchedEffect(own) { if (!own) model.stream.start() }
    val s by model.stream.state.collectAsStateWithLifecycle(); var saving by remember { mutableStateOf<List<Item>?>(null) }
    if (id == null) return History(if (own) StreamState(here, more = false) else s.copy(videos = remember(s.videos, here) { s.videos.knownFrom(here) }), watched, model.stream::more, model.stream::refresh, onVideo, onBack)
    if (topicOf(id) != null) return VideoList(title, s, watched, model.stream::more, model.stream::refresh, onVideo, onBack)
    Playlist(title, s, watched, model.stream::more, model.stream::refresh, onVideo, onBack, { container.playing.playAll(s.videos); if (s.more) container.lineUpList(id, s.videos.mapTo(HashSet()) { it.video }) }, { container.playing.playAll(s.videos.shuffled()) }) { saving = s.videos.filter { !it.live && container.downloads.find(it.video) == null } }
    val choices by container.prefs.choices.collectAsStateWithLifecycle()
    saving?.let { all ->
        GlassSheet({ saving = null }) {
            Column(Modifier.padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 24.dp), Arrangement.spacedBy(16.dp)) {
                Text(if (all.isEmpty()) "All of these are downloads already" else "Download ${all.size} video${if (all.size == 1) "" else "s"}?", style = MaterialTheme.typography.titleLarge)
                if (all.isNotEmpty()) {
                    Text("One after another, in ${sizeName(container.largest())} or the closest there is." + if (choices.wifiOnly) " Only on Wi-Fi." else "", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { MainButton("Download", { all.asReversed().forEach { container.downloads.add(it, container.largest(), null, null) }; saving = null; context.say("They're on their way") }); QuietButton("Cancel", { saving = null }) }
                }
            }
        }
    }
}

/** What a list says when there's nothing in it yet; false once there is. */
@Composable
private fun nothing(s: StreamState, onAgain: () -> Unit): Boolean {
    if (s.videos.isNotEmpty()) return false
    if (s.trouble != null) Problem(s.trouble, onAgain = onAgain)
    else Box(Modifier.fillMaxSize().padding(Edge), Alignment.Center) { if (s.loading || s.more) Spinner() else Text("There are no videos here", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    return true
}

@Composable
internal fun VideoList(title: String, s: StreamState, watched: Map<String, Prefs.Place>, onMore: () -> Unit, onAgain: () -> Unit, onVideo: (Item) -> Unit, onBack: () -> Unit) {
    val list = rememberLazyListState(); LitBy(s.videos.firstOrNull()?.image)
    GlassPage({ PageHead(title, onBack) }, list) { top ->
        WhenNearEnd(list, s.videos.size, onMore)
        if (!nothing(s, onAgain)) LazyColumn(Modifier.fillMaxSize(), list, contentPadding = pagePadding(top), verticalArrangement = Arrangement.spacedBy(LineGap)) { bigThenLines(s.videos, watched, onVideo = onVideo); if (s.loading) loadingMore() }
    }
}

@Composable
internal fun History(s: StreamState, watched: Map<String, Prefs.Place>, onMore: () -> Unit, onAgain: () -> Unit, onVideo: (Item) -> Unit, onBack: () -> Unit) {
    val list = rememberLazyListState(); val days = remember(s.videos) { daysOf(s.videos) }; LitBy(s.videos.firstOrNull()?.image)
    GlassPage({ PageHead("History", onBack) }, list) { top ->
        WhenNearEnd(list, s.videos.size, onMore)
        if (!nothing(s, onAgain)) LazyColumn(Modifier.fillMaxSize(), list, contentPadding = pagePadding(top), verticalArrangement = Arrangement.spacedBy(LineGap)) {
            days.forEach { (day, those) -> if (day != null) item("day $day") { DayName(day) }; videoLines(those, watched, onVideo) }
            if (s.loading) loadingMore()
        }
    }
}

/** Like an album: its first picture melts into the page, with one big button and what there is to say about it. */
@Composable
internal fun Playlist(title: String, s: StreamState, watched: Map<String, Prefs.Place>, onMore: () -> Unit, onAgain: () -> Unit, onVideo: (Item) -> Unit, onBack: () -> Unit, onAll: () -> Unit, onShuffle: () -> Unit, onSave: () -> Unit) {
    val list = rememberLazyListState(); val cover = s.videos.firstOrNull(); LitBy(cover?.image)
    val past by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    GlassPage({ PageHead(title, onBack, named = past || cover == null, over = !past && cover != null) }, list) { top ->
        WhenNearEnd(list, s.videos.size, onMore)
        if (!nothing(s, onAgain)) LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = bottomPadding().calculateBottomPadding()), verticalArrangement = Arrangement.spacedBy(LineGap)) {
            item("cover") {
                Box(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    AsyncImage(cover!!.betterImage() ?: cover.image, null, Modifier.fillMaxWidth().height(top + 190.dp).melt(0.4f), contentScale = ContentScale.Crop)
                    Column(Modifier.padding(horizontal = 20.dp).padding(top = top + 116.dp), Arrangement.spacedBy(6.dp)) {
                        Text(title, style = MaterialTheme.typography.headlineLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Small(facts(s, watched))
                        Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                            MainButton("Play all", onAll, icon = Icons.Rounded.PlayArrow); RoundButton(Icons.Rounded.Shuffle, "Shuffle", onShuffle); RoundButton(Icons.Rounded.Download, "Download all", onSave)
                        }
                    }
                }
            }
            videoLines(s.videos, watched, onVideo); if (s.loading) loadingMore()
        }
    }
}

/** How many there are, how long that takes, and how many were started. */
internal fun facts(s: StreamState, watched: Map<String, Prefs.Place>): String {
    val all = s.videos; val more = if (s.more) "+" else ""; val minutes = all.sumOf { it.lengthMs() } / 60_000; val begun = all.count { it.part(watched) != null }
    return listOfNotNull(
        "${all.size}$more video${if (all.size == 1 && !s.more) "" else "s"}",
        if (minutes <= 0) null else if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min$more" else "$minutes min$more",
        if (begun > 0) "$begun watched" else null,
    ).joinToString(" \u00b7 ")
}

/** From its badge, such as 1:02:03, when YouTube doesn't give the length itself. */
internal fun Item.lengthMs(): Long = durationMs.takeIf { it > 0 } ?: badge?.takeIf { b -> ':' in b && b.all { it.isDigit() || it == ':' } }?.split(':')?.fold(0L) { sum, n -> sum * 60 + (n.toLongOrNull() ?: 0) }?.times(1000) ?: 0
