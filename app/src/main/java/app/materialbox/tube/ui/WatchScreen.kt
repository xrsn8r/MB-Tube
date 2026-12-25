package app.materialbox.tube.ui

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.compose.ContentFrame
import app.materialbox.tube.attempt
import app.materialbox.tube.core.CoreTrouble
import app.materialbox.tube.data.About
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Video
import app.materialbox.tube.data.YouTube
import app.materialbox.tube.data.trouble
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

data class WatchState(val about: About? = null, val playing: Boolean = false, val loading: Boolean = true, val lengthMs: Long = 0, val trouble: String? = null)

@OptIn(UnstableApi::class)
class WatchModel(context: Context, private val youtube: YouTube, http: OkHttpClient, private val id: String) : ViewModel() {
    private val from = OkHttpDataSource.Factory(http)
    val player = ExoPlayer.Builder(context.applicationContext).setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true).setHandleAudioBecomingNoisy(true).build()
    private val _state = MutableStateFlow(WatchState())
    val state: StateFlow<WatchState> = _state
    private var retried = false

    init {
        player.addListener(object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) { _state.value = _state.value.copy(playing = p.isPlaying, loading = p.playbackState == Player.STATE_BUFFERING, lengthMs = p.duration.takeIf { it != C.TIME_UNSET } ?: 0) }
            override fun onPlayerError(e: PlaybackException) {
                // Addresses run out after a few hours, and YouTube refuses some: ask for new ones once.
                if (retried) _state.value = _state.value.copy(loading = false, trouble = "This video stopped working. Try again.")
                else { retried = true; play(player.currentPosition) }
            }
        })
        play(0)
        viewModelScope.launch { attempt { youtube.about(id) }.onSuccess { _state.value = _state.value.copy(about = it) } }
    }

    fun again() { retried = false; play(player.currentPosition) }

    private fun play(at: Long) {
        _state.value = _state.value.copy(loading = true, trouble = null)
        viewModelScope.launch {
            attempt { source(youtube.video(id), from) }.fold({ player.setMediaSource(it, at); player.prepare(); player.play() }, { _state.value = _state.value.copy(loading = false, trouble = trouble(it)) })
        }
    }

    override fun onCleared() = player.release()
}

@OptIn(UnstableApi::class)
internal fun source(v: Video, from: OkHttpDataSource.Factory): MediaSource = v.play.run {
    if (kind == "manifest") return DashMediaSource.Factory(from).createMediaSource(DashManifestParser().parse("https://youtube.com/generated.mpd".toUri(), manifest.orEmpty().byteInputStream()))
    val item = MediaItem.fromUri(url ?: throw CoreTrouble("unplayable", "There's nothing to play"))
    when (kind) {
        "hls" -> HlsMediaSource.Factory(from)
        "dash" -> DashMediaSource.Factory(from)
        "file" -> ProgressiveMediaSource.Factory(from)
        else -> throw CoreTrouble("unplayable", "Update MB Tube to play this video")
    }.createMediaSource(item)
}

@Composable
fun WatchScreen(id: String, title: String, onVideo: (Item) -> Unit) {
    val container = LocalAppContainer.current; val context = LocalContext.current
    val model = viewModel(key = id) { WatchModel(context, container.youtube, container.http, id) }
    val s by model.state.collectAsStateWithLifecycle()
    LifecycleStartEffect(model) { onStopOrDispose { model.player.pause() } }
    val view = LocalView.current
    LaunchedEffect(s.playing) { view.keepScreenOn = s.playing }
    Watch(s, title, model.player, model::again, onVideo)
}

@Composable
internal fun Watch(s: WatchState, title: String, player: Player?, onAgain: () -> Unit, onVideo: (Item) -> Unit) {
    val wide = LocalConfiguration.current.run { screenWidthDp > screenHeightDp }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.background(Color.Black)) { Stage(s, player, onAgain, if (wide) Modifier.fillMaxSize() else Modifier.statusBarsPadding().fillMaxWidth().aspectRatio(16f / 9)) }
        if (!wide) LazyColumn(Modifier.fillMaxSize(), contentPadding = bottomPadding(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            item("about") { Details(s.about, title) }
            val next = videos(s.about?.next.orEmpty())
            if (next.isNotEmpty()) item("next") { Text("Up next", Modifier.padding(horizontal = Edge), style = MaterialTheme.typography.titleLarge) }
            videoCards(next, onVideo)
        }
    }
}

@Composable
private fun Details(a: About?, title: String) = Column(Modifier.padding(horizontal = Edge).padding(top = 16.dp), Arrangement.spacedBy(12.dp)) {
    Text(a?.title ?: title, style = MaterialTheme.typography.titleLarge)
    if (a == null) return@Column
    Text(listOfNotNull(a.views, a.published, a.likes?.let { "$it likes" }).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        AsyncImage(a.authorImage, null, Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentScale = ContentScale.Crop)
        Column { Text(a.author.orEmpty(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); a.subscribers?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
    }
    if (!a.description.isNullOrBlank()) {
        var open by remember { mutableStateOf(false) }
        Text(a.description, Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { open = !open }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = if (open) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Stage(s: WatchState, player: Player?, onAgain: () -> Unit, modifier: Modifier) = Box(modifier) {
    var controls by remember { mutableStateOf(true) }
    var touched by remember { mutableLongStateOf(0L) }
    ContentFrame(player, Modifier.fillMaxSize())
    Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) { controls = !controls; touched++ })
    LaunchedEffect(controls, s.playing, touched) { if (controls && s.playing) { delay(3_000); controls = false } }
    if (s.trouble != null) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))) { Problem(s.trouble, onAgain) }
    else if (s.loading) LoadingIndicator(Modifier.align(Alignment.Center).size(56.dp), Color.White)
    else AnimatedVisibility(controls, Modifier.fillMaxSize(), fadeIn(), fadeOut()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))) {
            FilledIconButton({ if (s.playing) player?.pause() else player?.play(); touched++ }, Modifier.align(Alignment.Center).size(72.dp)) { Icon(if (s.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (s.playing) "Pause" else "Play", Modifier.size(36.dp)) }
            if (player != null && s.lengthMs > 0) Seek(player, s, Modifier.align(Alignment.BottomCenter)) { touched++ }
        }
    }
}

@Composable
private fun Seek(player: Player, s: WatchState, modifier: Modifier, onTouch: () -> Unit) = Row(modifier.fillMaxWidth().padding(horizontal = Edge), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    var at by remember { mutableLongStateOf(player.currentPosition) }
    var drag by remember { mutableFloatStateOf(-1f) }
    LaunchedEffect(s.playing) { do { at = player.currentPosition; delay(500) } while (s.playing) }
    val shown = if (drag >= 0) (drag * s.lengthMs).toLong() else at
    Text(clock(shown), color = Color.White, style = MaterialTheme.typography.labelMedium)
    Slider((shown.toFloat() / s.lengthMs).coerceIn(0f, 1f), { drag = it; onTouch() }, Modifier.weight(1f), onValueChangeFinished = { at = (drag * s.lengthMs).toLong(); player.seekTo(at); drag = -1f })
    Text(clock(s.lengthMs), color = Color.White, style = MaterialTheme.typography.labelMedium)
}

internal fun clock(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }
