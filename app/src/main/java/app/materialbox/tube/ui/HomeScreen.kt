package app.materialbox.tube.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.materialbox.tube.attempt
import app.materialbox.tube.data.Group
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.YouTube
import app.materialbox.tube.data.trouble
import coil3.compose.AsyncImage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class SearchState(val text: String = "", val tags: List<String> = emptyList(), val results: List<Item>? = null, val more: String? = null, val loading: Boolean = false, val trouble: String? = null)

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
            _state.value = attempt { youtube.search(text.trim()) }.fold({ g -> SearchState(text, results = videos(g), more = g.lastOrNull { it.list != null }?.list) }, { SearchState(text, trouble = trouble(it)) })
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

@Composable
fun HomeScreen(onVideo: (Item) -> Unit, onSettings: () -> Unit) {
    val container = LocalAppContainer.current
    val model = viewModel { SearchModel(container.youtube) }
    val s by model.state.collectAsStateWithLifecycle()
    val watched by container.prefs.watched.collectAsStateWithLifecycle()
    Home(s, model::type, model::search, model::more, watched, onVideo, onSettings)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun Home(s: SearchState, onType: (String) -> Unit, onSearch: (String) -> Unit, onMore: () -> Unit, watched: Map<String, Prefs.Place>, onVideo: (Item) -> Unit, onSettings: () -> Unit) = Column(Modifier.fillMaxSize().statusBarsPadding()) {
    val focus = LocalFocusManager.current
    Row(Modifier.fillMaxWidth().padding(start = Edge, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("MB Tube", Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground)
        IconButton(onSettings) { Icon(Icons.Rounded.Settings, "Settings", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    TextField(
        s.text, onType, Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 12.dp), singleLine = true, shape = CircleShape,
        placeholder = { Text("Search YouTube") }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = if (s.text.isEmpty()) null else { { IconButton({ onType("") }) { Icon(Icons.Rounded.Close, "Clear") } } },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); onSearch(s.text) }),
        colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    )
    val list = rememberLazyListState()
    LaunchedEffect(s.more) { if (s.more != null) snapshotFlow { list.layoutInfo.run { totalItemsCount > 0 && (visibleItemsInfo.lastOrNull()?.index ?: 0) >= totalItemsCount - 6 } }.collect { if (it) onMore() } }
    when {
        s.results != null -> LazyColumn(Modifier.fillMaxSize(), list, contentPadding = bottomPadding(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            videoCards(s.results, watched, onVideo)
            if (s.loading) item("loading") { Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { LoadingIndicator() } }
            if (s.results.isEmpty()) item("none") { Text("Nothing found", Modifier.padding(horizontal = Edge), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        s.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator() }
        s.trouble != null -> Problem(s.trouble) { onSearch(s.text) }
        s.tags.isNotEmpty() -> LazyColumn(Modifier.fillMaxSize(), contentPadding = bottomPadding()) {
            items(s.tags) { tag ->
                Row(Modifier.fillMaxWidth().clickable { focus.clearFocus(); onSearch(tag) }.padding(horizontal = Edge + 16.dp, vertical = 14.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant); Text(tag, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        else -> Box(Modifier.fillMaxSize().padding(Edge), Alignment.Center) { Text("Find something to watch", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

internal val Edge = 16.dp
@Composable internal fun bottomPadding() = PaddingValues(bottom = 24.dp + LocalMiniSpace.current + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())

@Composable
internal fun Problem(text: String, ink: Color = MaterialTheme.colorScheme.onSurfaceVariant, onAgain: () -> Unit) = Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = ink, textAlign = TextAlign.Center)
    FilledTonalButton(onAgain) { Text("Try again") }
}

/** [watched]: how far videos were watched here before. */
internal fun LazyListScope.videoCards(videos: List<Item>, watched: Map<String, Prefs.Place>, onVideo: (Item) -> Unit) = items(videos, { it.video!! }) { v ->
    Column(Modifier.fillMaxWidth().padding(horizontal = Edge).clip(MaterialTheme.shapes.large).clickable { onVideo(v) }) {
        Thumbnail(v, watched[v.video]?.part)
        Column(Modifier.padding(horizontal = 4.dp, vertical = 10.dp), Arrangement.spacedBy(2.dp)) {
            Text(v.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!v.about.isNullOrBlank()) Text(v.about, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun Thumbnail(v: Item, watched: Float?) = Box(Modifier.fillMaxWidth().aspectRatio(16f / 9).clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
    AsyncImage(v.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    if (!v.badge.isNullOrBlank()) Text(v.badge, Modifier.align(Alignment.BottomEnd).padding(8.dp).background(Color.Black.copy(alpha = 0.7f), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp), Color.White, style = MaterialTheme.typography.labelMedium)
    if (watched != null) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color.Black.copy(alpha = 0.5f))) { Box(Modifier.fillMaxWidth(watched).fillMaxHeight().background(MaterialTheme.colorScheme.primary)) }
}

fun clock(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }
