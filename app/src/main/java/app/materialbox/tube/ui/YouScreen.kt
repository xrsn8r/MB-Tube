package app.materialbox.tube.ui

import app.materialbox.tube.lineUpList
import androidx.compose.material3.FilledTonalButton
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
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
import app.materialbox.tube.attempt
import app.materialbox.tube.data.Account
import app.materialbox.tube.data.GroupPages
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.SignIn
import app.materialbox.tube.data.playable
import app.materialbox.tube.data.trouble
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YouScreen(onVideo: (Item) -> Unit, onList: (title: String, id: String?) -> Unit, onDownloads: () -> Unit) {
    val saved by LocalAppContainer.current.downloads.all.collectAsStateWithLifecycle()
    val container = LocalAppContainer.current; val accounts = container.accounts; val model = viewModel { YouModel(container) }
    val all by accounts.all.collectAsStateWithLifecycle(); val me by accounts.me.collectAsStateWithLifecycle(); val signIn by accounts.signIn.collectAsStateWithLifecycle()
    val s by model.state.collectAsStateWithLifecycle(); val here by container.history.state.collectAsStateWithLifecycle(); val watched by container.prefs.watched.collectAsStateWithLifecycle()
    var choosing by remember { mutableStateOf(false) }
    LaunchedEffect(me?.name, me?.about) { model.load(me) }
    You(me, signIn, if (me == null) s.copy(history = here.take(20)) else s, watched, accounts::start, accounts::stop, { choosing = true }, onVideo, onList, saved.map { it.item }, onDownloads) { model.load(me) }
    if (choosing && me != null) GlassSheet({ choosing = false }) { AccountChoices(all, { accounts.use(it); choosing = false }) { accounts.signOut(); choosing = false } }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun You(me: Account?, signIn: SignIn, s: YouState, watched: Map<String, Prefs.Place>, onSignIn: () -> Unit, onStop: () -> Unit, onAccount: () -> Unit, onVideo: (Item) -> Unit, onList: (String, String?) -> Unit, saved: List<Item> = emptyList(), onDownloads: () -> Unit = {}, onAgain: () -> Unit) = GlassPage({
    Row(Modifier.fillMaxWidth().padding(start = Edge, end = Edge, top = 12.dp, bottom = 8.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) { Text("You", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground) }
}) { top ->
    LazyColumn(Modifier.fillMaxSize(), contentPadding = pagePadding(top), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        item("account") { if (me == null) SigningIn(signIn, onSignIn, onStop) else AccountRow(me, onAccount) }
        if (saved.isNotEmpty()) item("saved") { VideoRow("Downloads", saved.take(20), watched, onDownloads, onVideo) }
        if (s.history.isNotEmpty()) item("history") { VideoRow("History", s.history, watched, { onList("History", null) }, onVideo) }
        if (s.lists.isNotEmpty()) {
            item("lists") { Text("Playlists", Modifier.padding(horizontal = Edge), style = MaterialTheme.typography.titleLarge) }
            items(s.lists, { "list " + it.page }) { l ->
                Row(Modifier.fillMaxWidth().padding(horizontal = Edge).clip(MaterialTheme.shapes.large).clickable { onList(l.title, l.page) }, Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    Box(Modifier.width(136.dp)) { Thumbnail(l, null) }
                    Text(l.title, Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (s.trouble != null) item("trouble") {
            Column(Modifier.padding(horizontal = Edge)) { Text(s.trouble, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); TextButton(onAgain) { Text("Try again") } }
        } else if (s.loading && s.lists.isEmpty()) item("loading") { Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { LoadingIndicator() } }
    }
}

/** A title with some videos beside each other. */
@Composable
private fun VideoRow(title: String, videos: List<Item>, watched: Map<String, Prefs.Place>, onAll: () -> Unit, onVideo: (Item) -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = Edge, end = 4.dp), verticalAlignment = Alignment.CenterVertically) { Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge); TextButton(onAll) { Text("See all") } }
        LazyRow(contentPadding = PaddingValues(horizontal = Edge), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(videos, { it.video!! }) { v ->
                Column(Modifier.width(200.dp).clip(MaterialTheme.shapes.large).clickable { onVideo(v) }, Arrangement.spacedBy(6.dp)) {
                    Thumbnail(v, v.part(watched))
                    Text(v.name(), Modifier.padding(horizontal = 4.dp).padding(bottom = 4.dp), style = MaterialTheme.typography.titleSmall, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }

@Composable
private fun AccountRow(me: Account, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().padding(horizontal = Edge).clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClickLabel = "Switch or sign out", onClick = onClick).padding(16.dp),
    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) { Who(me, Modifier.weight(1f)); Icon(Icons.Rounded.UnfoldMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }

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
            Row(Modifier.fillMaxWidth().clip(CircleShape).background(if (a.on) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f) else Color.Transparent).clickable(role = Role.RadioButton) { onUse(n) }.semantics { selected = a.on }.padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Who(a, Modifier.weight(1f)); if (a.on) Icon(Icons.Rounded.Check, null)
            }
        }
    }
    TextButton(onSignOut, Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) { Text("Sign out") }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SigningIn(s: SignIn, onStart: () -> Unit, onStop: () -> Unit) = Column(
    Modifier.fillMaxWidth().padding(horizontal = Edge).clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(20.dp), Arrangement.spacedBy(12.dp),
) {
    val context = LocalContext.current
    @Composable fun quiet(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (s.code != null) {
        Text("Enter this code", style = MaterialTheme.typography.titleLarge)
        quiet("Open youtube.com/activate, pick your account and enter the code. Then come back here.")
        Text(s.code, Modifier.fillMaxWidth().padding(vertical = 8.dp), MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Button({
            context.getSystemService(Context.CLIPBOARD_SERVICE).let { (it as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Code", s.code.replace(" ", "-"))) }
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, "https://www.youtube.com/activate".toUri())) }
        }, Modifier.fillMaxWidth()) { Text("Copy the code and open YouTube") }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { quiet("Waiting for YouTube…") }; TextButton(onStop) { Text("Cancel") } }
    } else {
        Text("Sign in to YouTube", style = MaterialTheme.typography.titleLarge)
        quiet("Get your own recommendations, subscriptions, playlists and history, and like and save videos. You sign in on YouTube's own page, so MB Tube never sees your password.")
        quiet("What you watch here is added to your YouTube history. You can turn that off in Settings.")
        s.trouble?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
        Button(onStart, enabled = !s.asking) { Text(if (s.asking) "Getting a code…" else "Sign in") }
    }
}

class ListModel(app: AppContainer, id: String?) : ViewModel() {
    val stream = Stream(viewModelScope) { GroupPages(app.youtube) { if (id == null) listOf(app.youtube.history()) else app.youtube.playlist(id) } }
}

/** A playlist, or everything that was watched when there's no [id]. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ListScreen(title: String, id: String?, onVideo: (Item) -> Unit, onBack: () -> Unit) {
    val container = LocalAppContainer.current; val model = viewModel(key = "list $id") { ListModel(container, id) }
    val me by container.accounts.me.collectAsStateWithLifecycle(); val here by container.history.state.collectAsStateWithLifecycle(); val watched by container.prefs.watched.collectAsStateWithLifecycle()
    val own = id == null && me == null
    LaunchedEffect(own) { if (!own) model.stream.start() }
    val s by model.stream.state.collectAsStateWithLifecycle()
    VideoList(title, if (own) StreamState(here, more = false) else s, watched, model.stream::more, model.stream::refresh, onVideo, onBack, if (id == null) null else ({ val all = s.videos; container.playing.playAll(all); if (s.more) container.lineUpList(id, all.mapTo(HashSet()) { it.video }) }))
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun VideoList(title: String, s: StreamState, watched: Map<String, Prefs.Place>, onMore: () -> Unit, onAgain: () -> Unit, onVideo: (Item) -> Unit, onBack: () -> Unit, /** Plays the whole list. */ onAll: (() -> Unit)? = null) = GlassPage({
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = Edge, top = 12.dp, bottom = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (onAll != null && s.videos.isNotEmpty()) FilledTonalButton(onAll) { Text("Play all") }
    }
}) { top ->
    val list = rememberLazyListState(); WhenNearEnd(list, s.videos.size, onMore)
    when {
        s.videos.isEmpty() && s.trouble != null -> Problem(s.trouble, onAgain = onAgain)
        s.videos.isEmpty() && !s.loading && !s.more -> Box(Modifier.fillMaxSize().padding(Edge), Alignment.Center) { Text("There are no videos here", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        s.videos.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator() }
        else -> LazyColumn(Modifier.fillMaxSize(), list, contentPadding = pagePadding(top), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            videoCards(s.videos, watched, onVideo)
            if (s.loading) item("loading") { Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { LoadingIndicator() } }
        }
    }
}
