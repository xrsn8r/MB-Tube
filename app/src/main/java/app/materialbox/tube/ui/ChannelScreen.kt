package app.materialbox.tube.ui

import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.materialbox.tube.AppContainer
import app.materialbox.common.attempt
import app.materialbox.tube.data.About
import app.materialbox.tube.data.Channel
import app.materialbox.tube.data.Group
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.NewVideos
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.Profile
import app.materialbox.tube.data.ProfileAbout
import app.materialbox.tube.data.ProfilePage
import app.materialbox.tube.data.Subscriptions
import app.materialbox.tube.data.playable
import app.materialbox.tube.data.trouble
import coil3.compose.AsyncImage
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What one tab shows. */
data class TabState(val page: ProfilePage = ProfilePage(), val loading: Boolean = true, val trouble: String? = null)

data class ChannelState(
    /** Null until it's known. */ val id: String? = null, val profile: Profile? = null, val tab: Int = 0, val tabs: Map<Int, TabState> = emptyMap(),
    /** What's looked for in this channel, instead of a tab. */ val sought: String? = null, val found: TabState = TabState(),
    val about: ProfileAbout? = null, val loading: Boolean = true, val trouble: String? = null,
) {
    val shown: TabState get() = if (sought != null) found else tabs[tab] ?: TabState()
}

class ChannelModel(private val app: AppContainer, private val channel: Channel) : ViewModel() {
    private val _state = MutableStateFlow(ChannelState())
    val state: StateFlow<ChannelState> = _state
    private val jobs = HashMap<Int, Job>()

    init { load() }

    fun load() {
        _state.update { it.copy(loading = true, trouble = null) }
        viewModelScope.launch {
            // Its page tells which channel it is.
            val page = if (channel.known) null else attempt { app.youtube.page(channel.id) }.getOrElse { e -> _state.update { it.copy(loading = false, trouble = trouble(e)) }; return@launch }
            val id = if (channel.known) channel.id else page!!.items.firstNotNullOfOrNull { i -> i.channel?.takeIf(Subscriptions.ID::matches) }
            _state.update { it.copy(id = id) }
            if (id != null) { if (!channel.known) app.subscriptions.learn(channel.copy(id = id)); app.subscriptions.saw(id) } else app.subscriptions.saw(channel.id)
            attempt { if (id == null) plain(listOf(page!!.copy(title = "Videos"))) else attempt { app.youtube.profile(id) }.getOrElse { e -> attempt { plain(app.youtube.channel(id)) }.getOrElse { throw e } } }.fold(
                { p ->
                    _state.update { it.copy(profile = p, tab = 0, tabs = p.first?.let { f -> mapOf(0 to TabState(f, loading = false)) }.orEmpty(), loading = false, trouble = if (p.tabs.isEmpty()) "There are no videos here" else null) }
                    if (id != null) p.image?.let { app.subscriptions.picture(id, it) }
                },
                { e -> _state.update { it.copy(loading = false, trouble = trouble(e)) } },
            )
        }
    }

    /** The core's own list of a channel's videos, for when YouTube's page can't be had. */
    private fun plain(all: List<Group>): Profile {
        val parts = all.filter { it.playable().isNotEmpty() && !it.title.isNullOrBlank() }.distinctBy { it.title }
        lists = parts.associate { it.title!! to it.asPage() }
        return Profile(tabs = parts.map { Profile.Tab(it.title!!, "") }, first = parts.firstOrNull()?.asPage())
    }
    private var lists: Map<String, ProfilePage> = emptyMap()
    private fun Group.asPage() = ProfilePage(items = playable(), next = list?.let { "$LIST$it" })

    fun tab(n: Int) { _state.update { it.copy(tab = n, sought = null) }; if (_state.value.tabs[n]?.takeIf { it.trouble == null } == null) fetch(n) { t -> lists[t.title] ?: app.youtube.profileTab(_state.value.id!!, t.key) } }

    private fun fetch(n: Int, how: suspend (Profile.Tab) -> ProfilePage) {
        val t = _state.value.profile?.tabs?.getOrNull(n) ?: return
        put(n) { TabState(it.page.copy(shelves = emptyList(), items = emptyList(), next = null)) }
        jobs.remove(n)?.cancel()
        jobs[n] = viewModelScope.launch {
            attempt { how(t) }.fold({ p -> put(n) { TabState(p.copy(orders = p.orders.ifEmpty { it.page.orders }), loading = false) } }, { e -> put(n) { it.copy(loading = false, trouble = trouble(e)) } })
        }
    }

    /** The tab in another order. */
    fun order(key: String) { val n = _state.value.tab; put(n) { it.copy(page = it.page.copy(orders = it.page.orders.map { o -> o.copy(on = o.key == key) })) }; fetch(n) { app.youtube.profileMore(key) } }

    fun more() {
        val s = _state.value; val now = s.shown; val key = now.page.next ?: return
        if (now.loading || now.trouble != null) return
        val n = if (s.sought != null) FOUND else s.tab
        put(n) { it.copy(loading = true) }
        jobs[n] = viewModelScope.launch {
            // A list that broke off just ends.
            val p = attempt { if (key.startsWith(LIST)) app.youtube.more(key.removePrefix(LIST)).asPage() else app.youtube.profileMore(key) }.getOrElse { ProfilePage() }
            put(n) { it.copy(page = it.page + p, loading = false) }
        }
    }

    fun seek(text: String?) {
        jobs.remove(FOUND)?.cancel(); val key = _state.value.profile?.search
        _state.update { it.copy(sought = text, found = TabState(loading = !text.isNullOrBlank())) }
        if (text.isNullOrBlank() || key == null) return
        jobs[FOUND] = viewModelScope.launch { attempt { app.youtube.profileTab(_state.value.id!!, key, text) }.fold({ p -> put(FOUND) { TabState(p, loading = false) } }, { e -> put(FOUND) { TabState(loading = false, trouble = trouble(e)) } }) }
    }

    fun again() { val s = _state.value; when { s.profile == null || s.profile.tabs.isEmpty() -> load(); s.sought != null -> seek(s.sought); else -> tab(s.tab) } }

    fun about() { val key = _state.value.profile?.more ?: return; if (_state.value.about == null) viewModelScope.launch { attempt { app.youtube.profileAbout(key) }.onSuccess { a -> _state.update { it.copy(about = a) } } } }

    private fun put(n: Int, what: (TabState) -> TabState) = _state.update { if (n == FOUND) it.copy(found = what(it.found)) else it.copy(tabs = it.tabs + (n to what(it.tabs[n] ?: TabState()))) }

    private companion object { const val FOUND = -1; const val LIST = "list:" }
}

/** What can be done on a channel's page. */
internal class ChannelDo(
    val onFollow: () -> Unit = {}, val onBell: () -> Unit = {}, val onTab: (Int) -> Unit = {}, val onOrder: (String) -> Unit = {}, val onMore: () -> Unit = {}, val onAgain: () -> Unit = {}, val onAbout: () -> Unit = {}, val onSeek: (String?) -> Unit = {},
    val open: Open = Open(), val onBack: () -> Unit = {},
)

@Composable
fun ChannelScreen(channel: Channel, onVideo: (Item) -> Unit, onChannel: (Channel) -> Unit, onList: (String, String) -> Unit, onBack: () -> Unit) {
    val container = LocalAppContainer.current; val model = viewModel(key = channel.id) { ChannelModel(container, channel) }
    val s by model.state.collectAsStateWithLifecycle(); val following by container.subscriptions.all.collectAsStateWithLifecycle(); val watched by container.prefs.watched.collectAsStateWithLifecycle()
    val whole = channel.copy(id = s.id ?: channel.id, title = s.profile?.title ?: channel.title, image = s.profile?.image ?: channel.image)
    val choices by container.prefs.choices.collectAsStateWithLifecycle(); val bells by container.bells.state.collectAsStateWithLifecycle()
    val rings = NewVideos.rings(choices.notify, bells, whole.id); val notifying = rememberNotifying()
    ChannelPage(whole, s, following.any { it.id == whole.id }, watched, ChannelDo({ container.subscriptions.toggle(whole) }, { notifying { container.newVideos.ring(whole.id, !rings) } }, model::tab, model::order, model::more, model::again, model::about, model::seek, Open(onVideo, onChannel, onList, container.playing::playAll), onBack), rings)
}

/** Its banner melts into a page of its colour. */
@Composable
internal fun ChannelPage(channel: Channel, s: ChannelState, following: Boolean, watched: Map<String, Prefs.Place>, on: ChannelDo, /** New videos are told about. */ rings: Boolean = false) {
    val list = rememberLazyListState(); val finds = rememberLazyListState(); var reading by rememberSaveable { mutableStateOf(false) }
    // Once its name and tabs have scrolled away, they stay at the top.
    val past by remember { derivedStateOf { list.firstVisibleItemIndex >= 1 } }
    val tabs = s.profile?.tabs.orEmpty(); val seeking = s.sought != null; val banner = s.profile?.banner
    LitBy(banner ?: channel.image)
    LaunchedEffect(s.tab, seeking) { if (list.firstVisibleItemIndex > 1) list.scrollToItem(1) }
    GlassPage({
        if (s.sought != null) Seek(s.sought, channel.title, on.onSeek) else PageHead(channel.title, on.onBack, named = past, over = !past && banner != null) {
            if (s.profile?.search != null) RoundButton(Icons.Rounded.Search, "Search this channel", { on.onSeek("") }, over = !past && banner != null)
        }
        if (past && !seeking && tabs.size > 1) Picks(tabs.map { it.title }, s.tab, on.onTab)
    }, if (seeking) finds else list) { top ->
        val t = s.shown; val now = if (seeking) finds else list; val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        WhenNearEnd(now, t.page.items.size + t.page.shelves.size, on.onMore)
        LazyColumn(Modifier.fillMaxSize(), now, contentPadding = if (seeking) pagePadding(top) else PaddingValues(bottom = bottomPadding().calculateBottomPadding()), verticalArrangement = Arrangement.spacedBy(LineGap)) {
            if (!seeking) {
                item("who") { Who(channel, s.profile, following, on.onFollow, rings, on.onBell, status, on.open.all?.takeIf { t.page.all().size > 1 }?.let { play -> { play(t.page.all().shuffled()) } }) { reading = true; on.onAbout() } }
                if (tabs.size > 1) item("tabs") { Picks(tabs.map { it.title }, s.tab, on.onTab) }
                if (t.page.orders.size > 1) item("orders") { Orders(t.page.orders, on.onOrder) }
            }
            val trouble = s.trouble ?: t.trouble
            when {
                trouble != null -> item("trouble") { Box(Modifier.fillParentMaxWidth().height(280.dp)) { Problem(trouble, onAgain = on.onAgain) } }
                s.loading || t.loading && t.page.empty -> item("loading") { Box(Modifier.fillMaxWidth().height(200.dp), Alignment.Center) { Spinner() } }
                t.page.empty -> if (s.sought?.isBlank() != true) item("none") { Box(Modifier.fillMaxWidth().height(200.dp), Alignment.Center) { Text(if (seeking) "Nothing found" else "There's nothing here", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                else -> { profilePage(t.page, watched, on.open); if (t.loading) loadingMore() }
            }
        }
    }
    if (reading) GlassSheet({ reading = false }) { AboutChannel(channel, s.profile, s.about) }
}

/** Every video on it, once. */
private fun ProfilePage.all() = (items + shelves.flatMap { it.items }).filter { it.video != null && !it.short && !it.live }.distinctBy { it.video }

/** The banner, the picture and who it is. */
@Composable
private fun Who(channel: Channel, p: Profile?, following: Boolean, onFollow: () -> Unit, rings: Boolean, onBell: () -> Unit, status: Dp, onShuffle: (() -> Unit)?, onAbout: () -> Unit) = Box(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
    if (p?.banner != null) AsyncImage(p.banner, null, Modifier.fillMaxWidth().height(status + 200.dp).melt(0.35f), contentScale = ContentScale.Crop)
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = status + if (p?.banner != null) 116.dp else 68.dp), Arrangement.spacedBy(6.dp)) {
        Face(channel.title, channel.image, 92.dp)
        Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Text(channel.title, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (p?.verified == true) Icon(Icons.Rounded.Verified, "Verified", Modifier.size(22.dp))
        }
        listOfNotNull(p?.handle, p?.subscribers, p?.videos).joinToString(" \u00b7 ").takeIf { it.isNotEmpty() }?.let { Small(it) }
        val words = p?.description?.lineSequence()?.firstOrNull { it.isNotBlank() }
        if (words != null) Row(Modifier.clip(MaterialTheme.shapes.small).clickable(onClickLabel = "About this channel", onClick = onAbout).padding(vertical = 2.dp)) {
            Text(words.trim(), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(" more", style = MaterialTheme.typography.labelLarge)
        }
        if (channel.known) Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            FollowButton(following, height = 48.dp, onClick = onFollow)
            if (following) RoundButton(if (rings) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsNone, if (rings) "Stop telling me about new videos" else "Tell me about new videos", onBell, on = rings)
            if (onShuffle != null) RoundButton(Icons.Rounded.Shuffle, "Shuffle", onShuffle)
            if (p?.link != null) RoundButton(Icons.Rounded.Link, "Links", onAbout)
        }
    }
}

@Composable
private fun Seek(text: String, name: String, onSeek: (String?) -> Unit) {
    var typed by rememberSaveable { mutableStateOf(text) }; val focus = LocalFocusManager.current; val field = remember { FocusRequester() }
    androidx.activity.compose.BackHandler { onSeek(null) }
    LaunchedEffect(Unit) { if (text.isEmpty()) field.requestFocus() }
    TextField(
        typed, { typed = it }, Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 12.dp).focusRequester(field), singleLine = true, shape = CircleShape,
        placeholder = { Text("Search $name", maxLines = 1, overflow = TextOverflow.Ellipsis) }, leadingIcon = { IconButton({ onSeek(null) }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to the channel") } },
        trailingIcon = if (typed.isEmpty()) null else { { IconButton({ typed = ""; onSeek(""); field.requestFocus() }) { Icon(Icons.Rounded.Close, "Clear") } } },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); onSeek(typed.trim()) }),
        colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, focusedContainerColor = veil(), unfocusedContainerColor = veil()),
    )
}

@Composable
private fun AboutChannel(channel: Channel, p: Profile?, a: ProfileAbout?) = Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp), Arrangement.spacedBy(20.dp)) {
    val links = LocalUriHandler.current
    Text(channel.title, style = MaterialTheme.typography.headlineSmall)
    (a?.description ?: p?.description)?.let { SelectionContainer { Text(it, style = MaterialTheme.typography.bodyLarge) } }
    if (!a?.links.isNullOrEmpty()) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        a.links.forEach { l ->
            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { if (l.url.startsWith("http")) runCatching { links.openUri(l.url) } }.padding(vertical = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                Icon(Icons.Rounded.Link, null, tint = glowColour())
                Column { Text(l.title, style = MaterialTheme.typography.titleSmall); Text(l.about, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
    val facts = listOfNotNull(p?.subscribers, p?.videos, a?.views, a?.joined, a?.country)
    if (facts.isNotEmpty()) Text(facts.joinToString("\n"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
