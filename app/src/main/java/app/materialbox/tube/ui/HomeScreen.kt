package app.materialbox.tube.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.materialbox.tube.AppContainer
import app.materialbox.tube.attempt
import app.materialbox.tube.data.ForYou
import app.materialbox.tube.data.GroupPages
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Pages
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.Recommended
import app.materialbox.tube.data.YouTube
import app.materialbox.tube.data.trouble
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** What Home can show. YouTube gives the topics to everyone; "For you" is made here. */
enum class Topic(val label: String, val id: String?) { YOU("For you", null), GAMING("Gaming", "gaming"), NEWS("News", "news"), SPORTS("Sports", "sports"), LIVE("Live", "live") }

data class StreamState(val videos: List<Item> = emptyList(), val loading: Boolean = false, /** Pulled down, with the old ones still there. */ val refreshing: Boolean = false, val more: Boolean = true, val trouble: String? = null)

/** An endless list of videos, a page at a time. */
class Stream(private val scope: CoroutineScope, private val make: () -> Pages) {
    private val _state = MutableStateFlow(StreamState())
    val state: StateFlow<StreamState> = _state
    private var pages: Pages? = null; private var job: Job? = null

    fun start() { if (pages == null) load(fresh = true) }
    fun more() { val s = _state.value; if (!s.loading && !s.refreshing && s.more && s.trouble == null) load(fresh = false) }
    fun refresh() { load(fresh = true) }
    /** From nothing: what was there is somebody else's. */
    fun again() { if (pages != null) { job?.cancel(); _state.value = StreamState(); load(fresh = true) } }

    private fun load(fresh: Boolean) {
        job?.cancel()
        val from = if (fresh) make().also { pages = it } else pages ?: return
        val before = _state.value
        _state.value = before.copy(loading = !fresh || before.videos.isEmpty(), refreshing = fresh && before.videos.isNotEmpty(), trouble = null)
        job = scope.launch {
            _state.value = attempt { from.next() }.fold(
                { StreamState(((if (fresh) emptyList() else before.videos) + it).distinctBy { v -> v.video }, more = it.isNotEmpty()) },
                // What's there stays; a list that broke off just ends.
                { StreamState(before.videos, more = false, trouble = if (before.videos.isEmpty()) trouble(it) else null) },
            )
        }
    }
}

class HomeModel(private val app: AppContainer) : ViewModel() {
    private val streams = Topic.entries.associateWith { t ->
        Stream(viewModelScope) { if (t.id != null) GroupPages(app.youtube) { app.youtube.topic(t.id) } else if (app.accounts.me.value != null) Recommended(app.youtube) { own() } else own() }
    }
    private fun own() = ForYou(app.youtube, app.history.state.value.let { h -> h.take(2) + h.drop(2).take(18).shuffled() + h.drop(20) }, app.subscriptions.news.value.videos)

    // Someone else's Home, or the phone's own again.
    init { viewModelScope.launch { app.accounts.me.map { it?.name to it?.about }.distinctUntilChanged().drop(1).collect { of(Topic.YOU).again() } } }
    fun of(topic: Topic) = streams.getValue(topic)
}

@Composable
fun HomeScreen(onVideo: (Item) -> Unit, onSettings: () -> Unit) {
    val container = LocalAppContainer.current; val model = viewModel { HomeModel(container) }
    var topic by rememberSaveable { mutableStateOf(Topic.YOU) }
    val stream = model.of(topic); val s by stream.state.collectAsStateWithLifecycle()
    val watched by container.prefs.watched.collectAsStateWithLifecycle()
    LaunchedEffect(stream) { stream.start() }
    val choices by container.prefs.choices.collectAsStateWithLifecycle()
    Home(topic, s, watched, { topic = it }, stream::more, stream::refresh, onVideo, onSettings, choices.shorts)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun Home(topic: Topic, s: StreamState, watched: Map<String, Prefs.Place>, onTopic: (Topic) -> Unit, onMore: () -> Unit, onRefresh: () -> Unit, onVideo: (Item) -> Unit, onSettings: () -> Unit, shorts: Boolean = true) = GlassPage({
    Row(Modifier.fillMaxWidth().padding(start = Edge, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("MB Tube", Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground)
        IconButton(onSettings) { Icon(Icons.Rounded.Settings, "Settings", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    Picks(Topic.entries.map { it.label }, topic.ordinal) { onTopic(Topic.entries[it]) }
}) { top ->
    val list = remember(topic) { LazyListState() }; val shown = remember(s.videos, shorts) { if (shorts) s.videos else s.videos.filter { !it.short } }
    WhenNearEnd(list, s.videos.size, onMore)
    when {
        s.videos.isEmpty() && s.trouble != null -> Problem(s.trouble, onAgain = onRefresh)
        shown.isEmpty() && !s.loading && !s.more -> Problem("YouTube has nothing here right now", onAgain = onRefresh)
        s.videos.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator() }
        else -> Pulled(s.refreshing, onRefresh, top) {
            LazyColumn(Modifier.fillMaxSize(), list, contentPadding = pagePadding(top), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                videoCards(shown, watched, onVideo)
                if (s.loading || shown.isEmpty()) item("loading") { Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { LoadingIndicator() } }
            }
        }
    }
}

/** Pulling down refreshes. The sign for it comes out from under the header, which is [top] high. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Pulled(refreshing: Boolean, onRefresh: () -> Unit, top: Dp, content: @Composable BoxScope.() -> Unit) {
    val pull = rememberPullToRefreshState()
    PullToRefreshBox(refreshing, onRefresh, Modifier.fillMaxSize(), pull, indicator = { Indicator(pull, refreshing, Modifier.align(Alignment.TopCenter).padding(top = top)) }, content = content)
}

/** A row of choices, one of which is on. */
@Composable
internal fun Picks(labels: List<String>, on: Int, onPick: (Int) -> Unit) = Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Edge, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
    labels.forEachIndexed { n, label -> FilterChip(n == on, { onPick(n) }, { Text(label) }, shape = CircleShape) }
}

/** Asks for more before the end is reached, once for each [size]. */
@Composable
internal fun WhenNearEnd(list: LazyListState, size: Int, onMore: () -> Unit) = LaunchedEffect(list, size) {
    if (size > 0) snapshotFlow { list.layoutInfo.run { totalItemsCount > 0 && (visibleItemsInfo.lastOrNull()?.index ?: 0) >= totalItemsCount - 6 } }.collect { if (it) onMore() }
}
