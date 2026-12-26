package app.materialbox.tube.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.materialbox.tube.AppContainer
import app.materialbox.tube.attempt
import app.materialbox.tube.data.Channel
import app.materialbox.tube.data.Group
import app.materialbox.tube.data.GroupPages
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.Subscriptions
import app.materialbox.tube.data.line
import app.materialbox.tube.data.playable
import app.materialbox.tube.data.trouble
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class ChannelState(/** Null until it's known. */ val id: String? = null, val card: Item? = null, val parts: List<Group> = emptyList(), val loading: Boolean = true, val trouble: String? = null)

class ChannelModel(private val app: AppContainer, private val channel: Channel) : ViewModel() {
    private val _state = MutableStateFlow(ChannelState())
    val state: StateFlow<ChannelState> = _state
    private val streams = HashMap<String?, Stream>()

    init { load() }
    fun load() {
        _state.value = _state.value.copy(loading = true, trouble = null)
        viewModelScope.launch {
            // Its page tells which channel it is.
            val page = if (channel.known) null else attempt { app.youtube.page(channel.id) }.getOrElse { _state.value = _state.value.copy(loading = false, trouble = trouble(it)); return@launch }
            val id = if (channel.known) channel.id else page!!.items.firstNotNullOfOrNull { i -> i.channel?.takeIf(Subscriptions.ID::matches) }
            _state.value = _state.value.copy(id = id)
            if (id != null) { if (!channel.known) app.subscriptions.learn(channel.copy(id = id)); app.subscriptions.saw(id); launch { card(id) } } else app.subscriptions.saw(channel.id)
            attempt { if (id == null) listOf(page!!.copy(title = "Videos")) else app.youtube.channel(id) }.fold(
                // Only parts with videos in them can be shown.
                { all -> val parts = all.filter { it.playable().isNotEmpty() && !it.title.isNullOrBlank() }.distinctBy { it.title }; _state.value = _state.value.copy(parts = parts, loading = false, trouble = if (parts.isEmpty()) "There are no videos here" else null) },
                { _state.value = _state.value.copy(loading = false, trouble = trouble(it)) },
            )
        }
    }
    private suspend fun card(id: String) { attempt { app.youtube.card(id, channel.title) }.getOrNull()?.let { c -> _state.value = _state.value.copy(card = c); c.image?.let { app.subscriptions.picture(id, it) } } }
    fun of(part: Group) = streams.getOrPut(part.title) { Stream(viewModelScope) { GroupPages(app.youtube) { listOf(part) } } }
}

@Composable
fun ChannelScreen(channel: Channel, onVideo: (Item) -> Unit, onBack: () -> Unit) {
    val container = LocalAppContainer.current; val model = viewModel(key = channel.id) { ChannelModel(container, channel) }
    val s by model.state.collectAsStateWithLifecycle(); val following by container.subscriptions.all.collectAsStateWithLifecycle(); val watched by container.prefs.watched.collectAsStateWithLifecycle()
    var part by rememberSaveable { mutableIntStateOf(0) }
    val stream = s.parts.getOrNull(part)?.let(model::of); val videos = stream?.state?.collectAsStateWithLifecycle()?.value ?: StreamState(loading = true)
    LaunchedEffect(stream) { stream?.start() }
    val whole = channel.copy(id = s.id ?: channel.id, image = channel.image ?: s.card?.image)
    ChannelPage(whole, s, part, videos, following.any { it.id == whole.id }, watched, { container.subscriptions.toggle(whole) }, { part = it }, { stream?.more() }, model::load, onVideo, onBack)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ChannelPage(channel: Channel, s: ChannelState, part: Int, videos: StreamState, following: Boolean, watched: Map<String, Prefs.Place>, onFollow: () -> Unit, onPart: (Int) -> Unit, onMore: () -> Unit, onAgain: () -> Unit, onVideo: (Item) -> Unit, onBack: () -> Unit) = GlassPage({
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = Edge, top = 12.dp, bottom = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
        Face(channel.title, channel.image, 56.dp)
        Column(Modifier.weight(1f)) {
            Text(channel.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            s.card?.line()?.let { Text(it.substringAfter(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        if (channel.known) FollowButton(following, onFollow)
    }
    if (s.parts.size > 1) Picks(s.parts.map { it.title!! }, part, onPart)
}) { top ->
    val list = remember(part) { LazyListState() }
    WhenNearEnd(list, videos.videos.size, onMore)
    when {
        s.trouble != null -> Problem(s.trouble, onAgain = onAgain)
        videos.videos.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator() }
        else -> LazyColumn(Modifier.fillMaxSize(), list, contentPadding = pagePadding(top), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            videoCards(videos.videos, watched, onVideo)
            if (videos.loading) item("loading") { Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { LoadingIndicator() } }
        }
    }
}
