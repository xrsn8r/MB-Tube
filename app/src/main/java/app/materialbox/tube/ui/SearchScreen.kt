package app.materialbox.tube.ui

import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Handyman
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.materialbox.common.attempt
import app.materialbox.tube.data.Channel
import app.materialbox.tube.data.Group
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Look
import app.materialbox.tube.data.News
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.YouTube
import app.materialbox.tube.data.line
import app.materialbox.tube.data.trouble
import com.materialkolor.hct.Hct
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

data class SearchState(val text: String = "", val tags: List<String> = emptyList(), val results: List<Item>? = null, val channels: List<Item> = emptyList(), val more: String? = null, val loading: Boolean = false, val trouble: String? = null)

class SearchModel(private val youtube: YouTube) : ViewModel() {
    private val _state = MutableStateFlow(SearchState())
    val state: StateFlow<SearchState> = _state
    private var job: Job? = null

    fun type(text: String) {
        _state.value = SearchState(text)
        job?.cancel()
        if (text.isNotBlank()) job = viewModelScope.launch { delay(250); attempt { youtube.tags(text.trim()) }.onSuccess { _state.value = _state.value.copy(tags = it) } }
    }

    fun search(text: String = _state.value.text) {
        if (text.isBlank()) return
        job?.cancel(); _state.value = SearchState(text, loading = true)
        job = viewModelScope.launch {
            _state.value = attempt { youtube.search(text.trim()) }.fold({ g -> SearchState(text, results = videos(g), channels = channels(g).take(3), more = g.lastOrNull { it.list != null }?.list) }, { SearchState(text, trouble = trouble(it)) })
        }
    }

    fun more() {
        val s = _state.value; val list = s.more ?: return
        if (s.loading) return
        _state.value = s.copy(loading = true)
        job = viewModelScope.launch {
            _state.value = attempt { youtube.more(list) }.fold({ g -> s.copy(results = (s.results.orEmpty() + videos(listOf(g))).distinctBy { it.video }, more = g.list) }, { s.copy(more = null) })
        }
    }
}

/** Everything playable, once each. */
internal fun videos(groups: List<Group>) = groups.flatMap { it.items }.filter { it.video != null }.distinctBy { it.video }

internal fun channels(groups: List<Group>) = groups.flatMap { it.items }.filter { it.video == null && it.playlist == null && it.channel != null }.distinctBy { it.channel }

@Composable
fun SearchScreen(onVideo: (Item) -> Unit, onChannel: (Channel) -> Unit, onTopic: (Topic) -> Unit) {
    val container = LocalAppContainer.current; val context = LocalContext.current
    val model = viewModel { SearchModel(container.youtube) }
    val s by model.state.collectAsStateWithLifecycle(); val lately by container.searches.state.collectAsStateWithLifecycle()
    val watched by container.prefs.watched.collectAsStateWithLifecycle()
    val look = { text: String -> val t = text.trim(); if (t.isNotEmpty()) container.searches.change { l -> (listOf(t) + l.filter { !it.equals(t, ignoreCase = true) }).take(30) }; model.search(text) }
    val listen = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(look) }
    val speak = { runCatching { listen.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)) }.onFailure { context.say("This phone has no speech recognition") }; Unit }
    Search(s, model::type, look, model::more, watched, onVideo, onChannel, lately, { container.searches.change { emptyList() } }, onTopic, speak)
}

/** The box is at the bottom, by the thumb. Before anything's typed there's what was looked for before, and topics. */
@Composable
internal fun Search(
    s: SearchState, onType: (String) -> Unit, onSearch: (String) -> Unit, onMore: () -> Unit, watched: Map<String, Prefs.Place>, onVideo: (Item) -> Unit, onChannel: (Channel) -> Unit,
    lately: List<String> = emptyList(), onForget: () -> Unit = {}, onTopic: (Topic) -> Unit = {}, onSpeak: () -> Unit = {},
) {
    val focus = LocalFocusManager.current; val list = rememberLazyListState()
    if (s.results?.isNotEmpty() == true) LitBy(s.results.first().image) else KeepLight()
    val look = { text: String -> focus.clearFocus(); onSearch(text) }
    LaunchedEffect(s.text, s.results == null) { list.scrollToItem(0) }
    LaunchedEffect(s.more) { if (s.more != null) snapshotFlow { list.layoutInfo.run { totalItemsCount > 0 && (visibleItemsInfo.lastOrNull()?.index ?: 0) >= totalItemsCount - 6 } }.collect { if (it) onMore() } }
    Box(Modifier.fillMaxSize()) {
        GlassPage({ PageHead("Search") }, list) { top ->
            val room = pagePadding(top).let { PaddingValues(top = it.calculateTopPadding(), bottom = it.calculateBottomPadding() + BoxHeight) }
            when {
                s.results != null -> LazyColumn(Modifier.fillMaxSize(), list, contentPadding = room, verticalArrangement = Arrangement.spacedBy(LineGap)) {
                    items(s.channels, { "channel " + it.channel }) { c -> ChannelRow(c) { onChannel(Channel(c.channel!!, c.title, c.image)) } }
                    bigThenLines(s.results, watched, onVideo = onVideo)
                    if (s.loading) loadingMore()
                    if (s.results.isEmpty() && s.channels.isEmpty()) item("none") { Text("Nothing found", Modifier.padding(horizontal = Edge), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                s.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { Spinner() }
                s.trouble != null -> Problem(s.trouble) { onSearch(s.text) }
                s.text.isNotBlank() -> LazyColumn(Modifier.fillMaxSize(), list, contentPadding = room) { items(s.tags) { Suggestion(Icons.Rounded.Search, it, { look(it) }) { onType(it) } } }
                else -> LazyColumn(Modifier.fillMaxSize(), list, contentPadding = room, verticalArrangement = Arrangement.spacedBy(LineGap)) {
                    if (lately.isNotEmpty()) {
                        item("lately") { PartTitle("Lately") { SmallLink("Clear", onForget) } }
                        items(lately.take(5), { "lately $it" }) { Suggestion(Icons.Rounded.History, it, { look(it) }) { onType(it) } }
                    }
                    item("around") { PartTitle("Look around", Modifier.padding(bottom = 6.dp)) }
                    items(Around.entries.chunked(2), { it[0].name }) { two ->
                        Row(Modifier.padding(horizontal = Edge).padding(bottom = 8.dp), Arrangement.spacedBy(12.dp)) { two.forEach { a -> AroundTile(a, Modifier.weight(1f)) { if (a.topic != null) onTopic(a.topic) else look(a.label) } } }
                    }
                }
            }
        }
        val typing = WindowInsets.ime.asPaddingValues().calculateBottomPadding(); val rest = LocalBottomSpace.current + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        TextField(
            s.text, onType, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = Edge).padding(bottom = maxOf(typing, rest) + 10.dp).border(1.dp, veil(0.16f), CircleShape), singleLine = true, shape = CircleShape,
            placeholder = { Text("Videos and channels") }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = { if (s.text.isEmpty()) IconButton(onSpeak) { Icon(Icons.Rounded.Mic, "Say it") } else IconButton({ onType("") }) { Icon(Icons.Rounded.Close, "Clear") } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { look(s.text) }),
            colors = barTint(LocalPageLight.current).let { TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, focusedContainerColor = it, unfocusedContainerColor = it, cursorColor = glowColour()) },
        )
    }
}

/** What the search box takes from the page. */
private val BoxHeight = 72.dp

/** Places to look without a word: YouTube's topics, and two searches. */
internal enum class Around(val label: String, val topic: Topic?, val hue: Double, val icon: ImageVector) {
    GAMING("Gaming", Topic.GAMING, 265.0, Icons.Rounded.SportsEsports), NEWS("News", Topic.NEWS, 45.0, Icons.Rounded.Newspaper),
    SPORTS("Sports", Topic.SPORTS, 75.0, Icons.Rounded.SportsSoccer), LIVE("Live", Topic.LIVE, 15.0, Icons.Rounded.Sensors),
    MAKING("Making things", null, 110.0, Icons.Rounded.Handyman), OUTDOORS("Outdoors", null, 195.0, Icons.Rounded.Landscape),
}

@Composable
private fun AroundTile(a: Around, modifier: Modifier, onClick: () -> Unit) {
    val dark = LocalDarkTheme.current
    val (from, to, mark) = remember(a, dark) { (if (dark) listOf(24.0, 38.0, 60.0) else listOf(90.0, 82.0, 62.0)).map { Color(Hct.from(a.hue, 40.0, it).toInt()) } }
    Box(modifier.height(92.dp).clip(MaterialTheme.shapes.large).background(Brush.linearGradient(listOf(from, to))).clickable(role = Role.Button, onClick = onClick)) {
        Icon(a.icon, null, Modifier.align(Alignment.CenterEnd).offset(x = 14.dp, y = 6.dp).size(88.dp).rotate(-12f), mark.copy(alpha = 0.55f))
        Text(a.label, Modifier.align(Alignment.BottomStart).padding(14.dp), style = MaterialTheme.typography.titleMedium)
    }
}

/** Something to look for. The arrow puts it in the box, to add to it. */
@Composable
private fun Suggestion(icon: ImageVector, text: String, onClick: () -> Unit, onTake: () -> Unit) = Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp).clip(CircleShape).clickable(onClick = onClick).padding(start = 14.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Icon(icon, null, tint = soft); Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    IconButton(onTake) { Icon(Icons.Rounded.NorthWest, "Put $text in the search box", Modifier.size(20.dp), soft) }
}

@Composable
private fun ChannelRow(c: Item, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().padding(horizontal = Edge).padding(bottom = 8.dp).clip(MaterialTheme.shapes.large).background(veil(0.1f)).clickable(onClick = onClick).padding(14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Face(c.title, c.image, 52.dp)
    Column { Text(c.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); c.line()?.let { Small(it) } }
}
