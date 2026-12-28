package app.materialbox.tube.tv

import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.materialbox.tube.data.Channel
import app.materialbox.tube.data.Community
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.SignIn
import app.materialbox.tube.data.Subscriptions
import app.materialbox.tube.data.YouTube
import app.materialbox.tube.data.id
import app.materialbox.tube.data.line
import app.materialbox.tube.player.video
import app.materialbox.tube.ui.ChannelModel
import app.materialbox.tube.ui.Face
import app.materialbox.tube.ui.Home
import app.materialbox.tube.ui.HomeModel
import app.materialbox.tube.ui.ListModel
import app.materialbox.tube.ui.LitBy
import app.materialbox.tube.ui.LocalAppContainer
import app.materialbox.tube.ui.LocalPageLight
import app.materialbox.tube.ui.Open
import app.materialbox.tube.ui.Search
import app.materialbox.tube.ui.SearchModel
import app.materialbox.tube.ui.Spinner
import app.materialbox.tube.ui.Subscribed
import app.materialbox.tube.ui.Topic
import app.materialbox.tube.ui.WhenNearEnd
import app.materialbox.tube.ui.You
import app.materialbox.tube.ui.YouModel
import app.materialbox.tube.ui.glowColour
import app.materialbox.tube.ui.lit
import app.materialbox.tube.ui.name
import app.materialbox.tube.ui.page
import app.materialbox.tube.ui.part
import app.materialbox.tube.ui.timeLeft
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private const val CARRY_ON = "Carry on watching"

/** Rows of videos under the one the remote is on. */
@Composable
internal fun TvHome(model: HomeModel, go: TvGo) {
    val container = LocalAppContainer.current; val light = LocalPageLight.current; val place = LocalTvPlace.current
    val watched by container.prefs.watched.collectAsStateWithLifecycle(); val history by container.history.state.collectAsStateWithLifecycle()
    val news by container.subscriptions.news.collectAsStateWithLifecycle(); val choices by container.prefs.choices.collectAsStateWithLifecycle()
    val streams = Topic.entries.map { t -> t to model.of(t).state.collectAsStateWithLifecycle().value }
    LaunchedEffect(Unit) { model.of(Topic.YOU).start(); container.subscriptions.refresh() }
    val rows = remember(history, watched, news, streams, choices.shorts) {
        fun List<Item>.fit() = if (choices.shorts) this else filter { !it.short }
        listOf(Line(CARRY_ON, history.filter { it.video in watched }.take(20))) +
            streams.flatMap { (t, s) -> listOf(Line(t.label, s.videos.fit(), t)) + if (t == Topic.YOU) listOf(Line("New from your channels", news.videos.fit().take(30))) else emptyList() }
    }
    val shown = rows.filter { it.videos.isNotEmpty() }
    var focused by remember { mutableStateOf<Item?>(null) }; val first = shown.firstOrNull()
    // The app opens on the first video. Its colour is there at once, the words follow a moment later.
    LaunchedEffect(first?.videos?.firstOrNull()?.video) { first?.let { r -> if (focused == null || place?.settling == true) focused = r.videos[0]; place?.startAt(TvPlace.id(r.title, r.videos[0].id)) } }
    LaunchedEffect(focused) { focused?.image?.let { light?.picture = it } }
    var told by remember { mutableStateOf<Item?>(null) }; LaunchedEffect(focused) { if (told != null) delay(150); told = focused }

    val you = streams.first().second
    if (first == null) {
        if (you.trouble != null) TvMessage("Couldn't load Home", you.trouble, "Try again") { model.of(Topic.YOU).refresh() } else Box(Modifier.fillMaxSize(), Alignment.Center) { if (you.loading || you.more) Spinner() else Text("YouTube has nothing here right now") }
        return
    }
    val list = rememberLazyListState(); val scope = rememberCoroutineScope()
    // Rows come in one after the other. Until a key is pressed the page stays at its top.
    var moved by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(moved) { if (!moved) snapshotFlow { list.firstVisibleItemIndex }.collect { if (it > 0) list.requestScrollToItem(0) } }
    // The other topics are only asked for once someone goes down.
    LaunchedEffect(moved, you.loading) { if (moved || !you.loading) Topic.entries.drop(1).forEach { model.of(it).start(); delay(300) } }
    Column(Modifier.fillMaxSize()) {
        About(told, watched, Modifier.height(196.dp))
        BoxWithConstraints(Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalBringIntoViewSpec provides StayPut) {
                LazyColumn(Modifier.fillMaxSize().onPreviewKeyEvent { moved = true; false }, list, contentPadding = PaddingValues(bottom = (maxHeight - 240.dp).coerceAtLeast(60.dp))) {
                    itemsIndexed(shown, { _, r -> r.title }) { i, r ->
                        TvRow(r.title, r.videos, { it.id }, Modifier.padding(bottom = 8.dp), onRowFocus = { scope.launch { list.animateScrollToItem(i) } }, onNearEnd = { r.topic?.let { model.of(it).more() } }) { v ->
                            TvVideoCard(v, v.part(watched), Modifier.width(CardWidth), onFocus = { focused = v }) { go.video(v) }
                        }
                    }
                }
            }
        }
    }
}

private data class Line(val title: String, val videos: List<Item>, val topic: Topic? = null)

/** A row that gets focus goes to the top, and nothing else moves the page: small nudges would leave the row above cut in half. */
private val StayPut = object : BringIntoViewSpec { override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f }

@Composable
private fun About(v: Item?, watched: Map<String, Prefs.Place>, modifier: Modifier) = Column(modifier.fillMaxWidth().padding(start = TvSide, top = TvTop, bottom = 12.dp), Arrangement.spacedBy(8.dp, Alignment.Bottom)) {
    if (v == null) return@Column
    Text(v.name(), Modifier.width(460.dp), style = MaterialTheme.typography.headlineMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
    val left = watched[v.video]?.let { timeLeft(it.lengthMs - it.atMs) }; val line = v.line()
    if (left != null || line != null) Text(listOfNotNull(left, line).joinToString("  \u00b7  "), Modifier.width(460.dp), (LocalPageLight.current?.tones?.glow ?: MaterialTheme.colorScheme.primary).takeIf { left != null } ?: MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Lights the page by the video the remote is on. */
@Composable
private fun rememberLighting(): (Item) -> Unit { val light = LocalPageLight.current; return remember(light) { { v -> v.image?.let { light?.picture = it } } } }

@Composable
internal fun TvSubscriptions(go: TvGo) {
    val container = LocalAppContainer.current; val subs = container.subscriptions; val lit = rememberLighting()
    val channels by subs.all.collectAsStateWithLifecycle(); val news by subs.news.collectAsStateWithLifecycle(); val s by subs.state.collectAsStateWithLifecycle(); val watched by container.prefs.watched.collectAsStateWithLifecycle()
    val choices by container.prefs.choices.collectAsStateWithLifecycle(); val videos = remember(news, choices.shorts) { if (choices.shorts) news.videos else news.videos.filter { !it.short } }
    LaunchedEffect(Unit) { subs.refresh() }
    if (channels.isEmpty() && videos.isEmpty()) return if (s.loading) Box(Modifier.fillMaxSize(), Alignment.Center) { Spinner() } else TvMessage("You don't follow any channels yet", s.trouble ?: "Open a channel from Search or a video and pick Subscribe, or sign in under You to get yours from YouTube.")
    val list = rememberLazyListState(); if (videos.isNotEmpty()) WhenNearEnd(list, videos.size) { subs.more() }
    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(top = TvTop, bottom = 40.dp)) {
        item("title") { TvTitle("Subscriptions") }
        if (channels.isNotEmpty()) item("channels") { TvRow("Your channels", channels, { it.id }, Modifier.padding(bottom = 12.dp)) { c -> TvFace(c) { go.channel(c) } } }
        if (videos.isNotEmpty()) item("newest") { Part("Newest") }
        tvGrid("news", videos, watched, lit, go.video)
        if (s.loading) item("loading") { Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { Spinner() } }
    }
}

@Composable private fun Part(text: String) = Text(text, Modifier.padding(start = TvSide, top = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)

@Composable
internal fun TvSearch(go: TvGo) {
    val container = LocalAppContainer.current; val model = viewModel { SearchModel(container.youtube) }; val s by model.state.collectAsStateWithLifecycle()
    val before by container.searches.state.collectAsStateWithLifecycle(); val watched by container.prefs.watched.collectAsStateWithLifecycle(); val focus = LocalFocusManager.current; val lit = rememberLighting()
    // Whoever searched is taken to what was found; the suggestion they pressed is gone by then.
    var searched by remember { mutableStateOf(false) }; val first = remember { FocusRequester() }
    LaunchedEffect(s.results) { if (searched && !(s.results.isNullOrEmpty() && s.channels.isEmpty())) { searched = false; first.take() } }
    fun search(text: String) { if (text.isNotBlank()) { searched = true; container.searches.change { l -> (listOf(text.trim()) + l.filter { !it.equals(text.trim(), ignoreCase = true) }).take(30) }; model.search(text) } }
    var kept by remember { mutableStateOf(emptyList<String>()) }
    val list = rememberLazyListState(); s.results?.let { WhenNearEnd(list, it.size, model::more) }
    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(top = TvTop, bottom = 40.dp)) {
        item("box") {
            TvTitle("Search")
            // Focus isn't put here, as that would open the keyboard.
            TextField(
                s.text, model::type, placeholder = { Text("Videos and channels") }, leadingIcon = { Icon(Icons.Rounded.Search, null) }, singleLine = true, shape = CircleShape,
                colors = TextFieldDefaults.colors(focusedContainerColor = Color.White.copy(alpha = 0.2f), unfocusedContainerColor = Color.White.copy(alpha = 0.13f), focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions { search(s.text); defaultKeyboardAction(ImeAction.Done) },
                // Down always leaves the box; some remotes would only move the cursor.
                modifier = Modifier.padding(start = TvSide, end = TvSide, bottom = 16.dp).width(560.dp).onPreviewKeyEvent { it.key == Key.DirectionDown && it.type == KeyEventType.KeyDown && focus.moveFocus(FocusDirection.Down) },
            )
        }
        // They stay while it searches, so the remote does too.
        val ideas = if (s.loading) kept else (if (s.text.isBlank()) before else s.tags).also { kept = it }
        if (s.results == null && ideas.isNotEmpty()) items(ideas.take(12), { "idea|$it" }) { t -> TvButton(t, if (s.text.isBlank()) Icons.Rounded.History else Icons.Rounded.Search, modifier = Modifier.padding(start = TvSide, bottom = 8.dp)) { search(t) } }
        s.trouble?.let { item("trouble") { Column(Modifier.padding(horizontal = TvSide), Arrangement.spacedBy(12.dp)) { Text(it); TvButton("Try again") { search(s.text) } } } }
        if (s.channels.isNotEmpty()) item("channels") { TvRow("Channels", s.channels, { it.id }, Modifier.padding(bottom = 8.dp)) { c -> TvFace(Channel(c.channel!!, c.title, c.image), if (c === s.channels[0]) Modifier.focusRequester(first) else Modifier) { go.channel(Channel(c.channel, c.title, c.image)) } } }
        s.results?.let { if (it.isEmpty() && s.channels.isEmpty()) item("none") { Text("Nothing found for \u201c${s.text}\u201d", Modifier.padding(horizontal = TvSide)) } else { item("videos") { Part("Videos") }; tvGrid("found", it, watched, lit, go.video, first = first.takeIf { s.channels.isEmpty() }) } }
        if (s.loading) item("loading") { Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { Spinner() } }
    }
}

@Composable
internal fun TvYou(go: TvGo) {
    val container = LocalAppContainer.current; val model = viewModel { YouModel(container) }; val s by model.state.collectAsStateWithLifecycle(); val lit = rememberLighting()
    val me by container.accounts.me.collectAsStateWithLifecycle(); val all by container.accounts.all.collectAsStateWithLifecycle(); val signIn by container.accounts.signIn.collectAsStateWithLifecycle()
    val here by container.history.state.collectAsStateWithLifecycle(); val watched by container.prefs.watched.collectAsStateWithLifecycle()
    LaunchedEffect(me?.name, me?.about) { model.load(me) }
    var leaving by remember { mutableStateOf(false) }
    val history = if (me != null && s.history.isNotEmpty()) s.history else here.take(80)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = TvTop, bottom = 40.dp)) {
        item("who") {
            val m = me
            if (m == null) SigningIn(signIn, container.accounts::start, container.accounts::stop)
            else Row(Modifier.padding(start = TvSide, end = TvSide, bottom = 16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                Face(m.name, m.image, 64.dp)
                Column { Text(m.name, style = MaterialTheme.typography.headlineSmall); m.about?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) } }
                Spacer(Modifier.weight(1f))
                all.forEachIndexed { i, a -> if (!a.on) TvButton("Use ${a.name}") { container.accounts.use(i) } }
                TvButton(if (leaving) "Press again to sign out" else "Sign out") { if (leaving) container.accounts.signOut(); leaving = !leaving }
            }
        }
        if (s.lists.isNotEmpty()) item("lists") { TvRow("Playlists", s.lists, { it.id }, Modifier.padding(bottom = 8.dp)) { l -> TvListCard(l, Modifier.width(CardWidth)) { go.list(l.title, l.page) } } }
        if (history.isNotEmpty()) { item("history") { Part("Watch history") }; tvGrid("history", history, watched, lit, go.video) }
        s.trouble?.takeIf { me != null }?.let { item("trouble") { Text(it, Modifier.padding(horizontal = TvSide), MaterialTheme.colorScheme.onSurfaceVariant) } }
    }
}

/** Signing in goes on the phone; the TV only shows what to type there. */
@Composable
private fun SigningIn(s: SignIn, onStart: () -> Unit, onStop: () -> Unit) = Column(Modifier.padding(start = TvSide, end = TvSide, bottom = 20.dp).fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).background(Color.White.copy(alpha = 0.08f)).padding(24.dp), Arrangement.spacedBy(12.dp)) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    if (s.code != null) {
        Text("Open youtube.com/activate on your phone or computer, and enter", style = MaterialTheme.typography.bodyLarge, color = soft)
        Text(s.code, color = glowColour(), style = MaterialTheme.typography.displayMedium)
        Text("This page goes on by itself once you've picked your account.", style = MaterialTheme.typography.bodyMedium, color = soft)
    } else {
        Text("Sign in to YouTube", style = MaterialTheme.typography.headlineSmall)
        Text("Get your own recommendations, subscriptions, playlists and history. You sign in on YouTube's own page with your phone, so nothing has to be typed here.", Modifier.widthIn(max = 620.dp), soft, style = MaterialTheme.typography.bodyLarge)
        s.trouble?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
    }
    // One button all along, so the remote stays on it.
    TvButton(if (s.code != null) "Cancel" else if (s.asking) "Getting a code\u2026" else "Sign in", main = s.code == null) { if (s.code != null) onStop() else if (!s.asking) onStart() }
}

/** Takes focus as soon as what it belongs to is there. */
internal suspend fun FocusRequester.take() { repeat(20) { delay(40); if (runCatching { requestFocus() }.getOrDefault(false)) return } }

/** Puts the remote on the first thing of a page that was just opened. */
@Composable
private fun rememberStart(ready: Boolean): FocusRequester {
    val first = remember { FocusRequester() }; val place = LocalTvPlace.current
    // Coming back from a video goes to that video instead.
    LaunchedEffect(ready) { if (ready && place?.settling != true) first.take() }
    return first
}

@Composable
internal fun TvVideos(title: String, id: String?, go: TvGo) {
    val container = LocalAppContainer.current; val model = viewModel(key = "tv list $id") { ListModel(container, id) }; val s by model.stream.state.collectAsStateWithLifecycle(); val watched by container.prefs.watched.collectAsStateWithLifecycle()
    LaunchedEffect(model) { model.stream.start() }
    LitBy(s.videos.firstOrNull()?.image); val lit = rememberLighting(); val list = rememberLazyListState(); WhenNearEnd(list, s.videos.size) { model.stream.more() }
    when {
        s.videos.isEmpty() && s.trouble != null -> return TvMessage(title, s.trouble, "Try again") { model.stream.refresh() }
        s.videos.isEmpty() && !s.loading && !s.more -> return TvMessage(title, "There are no videos here")
        s.videos.isEmpty() -> return Box(Modifier.fillMaxSize(), Alignment.Center) { Spinner() }
    }
    val first = rememberStart(true)
    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(top = TvTop, bottom = 40.dp)) {
        item("title") { TvTitle(title); if (id != null) TvButton("Play all", Icons.Rounded.PlayArrow, main = true, modifier = Modifier.padding(start = TvSide, bottom = 8.dp).focusRequester(first)) { go.video(s.videos[0]); container.playing.goOnWith(s.videos.drop(1)) } }
        tvGrid("list", s.videos, watched, lit, go.video)
        if (s.loading) item("loading") { Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { Spinner() } }
    }
}

@Composable
internal fun TvChannel(channel: Channel, go: TvGo) {
    val container = LocalAppContainer.current; val model = viewModel(key = "tv ${channel.id}") { ChannelModel(container, channel) }; val s by model.state.collectAsStateWithLifecycle()
    val following by container.subscriptions.all.collectAsStateWithLifecycle(); val watched by container.prefs.watched.collectAsStateWithLifecycle(); val lit = rememberLighting()
    val p = s.profile; val whole = channel.copy(id = s.id ?: channel.id, title = p?.title ?: channel.title, image = p?.image ?: channel.image); val now = s.shown; val follows = following.any { it.id == whole.id }
    LitBy(p?.banner ?: whole.image)
    if (p == null) return if (s.trouble != null) TvMessage(whole.title, s.trouble, "Try again", model::load) else Box(Modifier.fillMaxSize(), Alignment.Center) { Spinner() }
    val first = rememberStart(true); val list = rememberLazyListState(); WhenNearEnd(list, now.page.items.size + now.page.shelves.size, model::more)
    fun open(v: Item) { v.page?.let { go.list(v.title, it) } }
    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(top = TvTop, bottom = 40.dp)) {
        item("head") {
            // Down from the button goes to the open tab. By itself it would go to the video that's right under it.
            val open = remember { FocusRequester() }
            Row(Modifier.padding(horizontal = TvSide), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
                Face(whole.title, whole.image, 84.dp)
                Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                    Text(whole.title, style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    listOfNotNull(p.handle, p.subscribers, p.videos).joinToString("  \u00b7  ").ifEmpty { null }?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
                }
                TvButton(if (follows) "Subscribed" else "Subscribe", main = !follows, modifier = Modifier.focusRequester(first).focusProperties { if (p.tabs.isNotEmpty()) down = open }) { container.subscriptions.toggle(whole) }
            }
            LazyRow(Modifier.padding(top = 12.dp).focusRestorer(open), contentPadding = PaddingValues(horizontal = TvSide, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // What a channel writes is for the phone.
                itemsIndexed(p.tabs) { i, t -> if (t.title !in setOf("Posts", "Community")) TvButton(t.title, on = i == s.tab, modifier = if (i == s.tab) Modifier.focusRequester(open) else Modifier) { model.tab(i) } }
            }
        }
        items(now.page.shelves.filter { it.items.any { v -> v.video != null || v.page != null } }.distinctBy { it.title to it.items.first().id }, { "shelf|${it.title}|${it.items.first().id}" }) { shelf ->
            TvRow(shelf.title ?: "Videos", shelf.items.filter { it.video != null || it.page != null }.distinctBy { it.id }, { it.id }) { v -> if (v.video != null) TvVideoCard(v, v.part(watched), Modifier.width(CardWidth), onFocus = { lit(v) }) { go.video(v) } else TvListCard(v, Modifier.width(CardWidth)) { open(v) } }
        }
        tvGrid("tab ${s.tab}", now.page.items.filter { it.video != null || it.page != null }, watched, lit, go.video, ::open)
        when { now.loading -> item("loading") { Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { Spinner() } }; now.trouble != null -> item("trouble") { Text(now.trouble, Modifier.padding(horizontal = TvSide)) } }
    }
}
