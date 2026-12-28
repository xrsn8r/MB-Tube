@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package app.materialbox.tube.tv

import app.materialbox.tube.player.sizeName
import app.materialbox.tube.data.id
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.materialbox.tube.data.Channel
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Part
import app.materialbox.tube.data.YouTube
import app.materialbox.tube.data.age
import app.materialbox.tube.player.Choice
import app.materialbox.tube.player.PlayState
import app.materialbox.tube.player.Playing
import app.materialbox.tube.player.PreviewStrip
import app.materialbox.tube.player.SeekLine
import app.materialbox.tube.player.Sheet
import app.materialbox.tube.player.Sleep
import app.materialbox.tube.player.chapterAt
import app.materialbox.tube.player.choicesOf
import app.materialbox.tube.player.speedName
import app.materialbox.tube.ui.LitBy
import app.materialbox.tube.ui.LocalAppContainer
import app.materialbox.tube.ui.Spinner
import app.materialbox.tube.ui.Thumbnail
import app.materialbox.tube.ui.clock
import app.materialbox.tube.ui.name
import app.materialbox.tube.ui.part
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter

/** A jump that's being chosen with the remote. */
internal data class TvSeek(val from: Long, val to: Long, val sent: Boolean = false) {
    companion object {
        /** One more press: ten seconds, and up to a minute the longer the button is held ([repeat]). */
        fun step(now: TvSeek?, position: Long, length: Long, forward: Boolean, repeat: Int): TvSeek {
            val step = 10_000L * (1 + repeat / 4).coerceAtMost(6); val at = now?.to ?: position
            return TvSeek(if (now == null || now.sent) at else now.from, (at + if (forward) step else -step).coerceIn(0, (length - 1_000).coerceAtLeast(0)))
        }
    }
}

/** The picture straight on the screen, which costs a TV box the least. */
@Composable
internal fun TvPicture(playing: Playing) {
    val player by playing.player.collectAsStateWithLifecycle()
    AndroidView(
        { c -> PlayerView(c).apply { useController = false; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT; isFocusable = false; descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS } },
        Modifier.fillMaxSize(), onRelease = { it.player = null }, update = { it.player = player },
    )
}

private enum class Over { NOTHING, CONTROLS, CHOICES, MORE, COMMENTS;
    /** Whether it has the remote to itself, over the controls. */
    val list get() = this > CONTROLS
}

/**
 * For the remote. While nothing is over the video: OK pauses, left and right go back and forward (hold to go faster), up
 * and down bring the controls. Back takes away what's on top, and then closes the video.
 */
@Composable
internal fun TvPlayer(playing: Playing, signedIn: Boolean, picture: @Composable (Playing) -> Unit, onChannel: (Channel) -> Unit, onExit: () -> Unit) {
    val s by playing.state.collectAsStateWithLifecycle(); val at by playing.at.collectAsStateWithLifecycle(); val queue by playing.queue.collectAsStateWithLifecycle()
    val view = LocalView.current; val item = s.item
    LitBy(item?.image)
    DisposableEffect(playing) { playing.seen = true; playing.large = true; playing.watch(); onDispose { view.keepScreenOn = false } }
    LaunchedEffect(s.playing) { view.keepScreenOn = s.playing }
    // Closed from outside, by the sleep timer or another app.
    LaunchedEffect(item == null) { if (item == null) onExit() }

    var over by remember { mutableStateOf(Over.CONTROLS) }; var presses by remember { mutableIntStateOf(0) }; var sheet by remember { mutableStateOf(Sheet.QUALITY) }; var seek by remember { mutableStateOf<TvSeek?>(null) }
    // Kept here, as the controls go away while a list is open.
    val knobs = remember { Sheet.entries.associateWith { FocusRequester() } }; val talk = remember { FocusRequester() }
    val comments = remember(item?.video, s.about?.comments) { s.about?.comments?.let(playing::comments) }
    val root = remember { FocusRequester() }; val play = remember { FocusRequester() }; val action = remember { FocusRequester() }
    /** The button that opened what's on top, to go back to. */
    var from by remember { mutableStateOf<FocusRequester?>(null) }
    val segment = s.segment; val asks = s.countdown != null && s.next != null; val broken = s.trouble != null
    // While something is wrong, or the video is over, there's nothing to hide the controls for.
    val offers = segment != null || asks
    fun show() { from = null; over = Over.CONTROLS; presses++ }
    fun hide() { over = Over.NOTHING }
    LaunchedEffect(over, presses, s.playing, seek) { if (over == Over.CONTROLS && s.playing && seek == null) { delay(5_000); hide() } }
    LaunchedEffect(s.ended, asks) { if (s.ended && !asks) show() else if (asks) hide() }
    // The next video may start while the comments of this one are open.
    LaunchedEffect(comments == null) { if (comments == null && over == Over.COMMENTS) hide() }
    LaunchedEffect(over, offers, asks, broken, item?.video) {
        if (over.list) return@LaunchedEffect
        val to = if (broken || over == Over.NOTHING && offers) action else if (over == Over.CONTROLS) from ?: play else root
        to.take()
    }
    // It jumps a moment after the last press, or at once with OK.
    LaunchedEffect(seek) {
        val to = seek ?: return@LaunchedEffect
        if (!to.sent) { delay(700); seek = to.copy(sent = true) } else { playing.seekTo(to.to); delay(300); seek = null }
    }
    fun step(forward: Boolean, repeat: Int) { if (!s.live && s.lengthMs > 0) seek = TvSeek.step(seek, playing.position, s.lengthMs, forward, repeat) }
    fun settle() = seek?.takeIf { !it.sent }?.let { seek = it.copy(sent = true) } != null
    var said by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(playing) { playing.notices.collect { said = it } }
    LaunchedEffect(said) { if (said != null) { delay(2_500); said = null } }

    BackHandler {
        when {
            seek?.sent == false -> seek = null
            over.list -> { over = Over.CONTROLS; presses++ }
            broken -> onExit()
            asks -> { playing.stay(); show() }
            over == Over.CONTROLS && !s.ended -> hide()
            segment != null -> playing.keep()
            else -> onExit()
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black).focusRequester(root).focusable().onPreviewKeyEvent { e ->
            val down = e.type == KeyEventType.KeyDown; val held = e.nativeKeyEvent.repeatCount; val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
            fun does(what: () -> Unit): Boolean { if (down) what(); return true }
            when (e.key) {
                Key.MediaPlayPause -> return@onPreviewKeyEvent does { if (held == 0) { playing.toggle(); show() } }
                Key.MediaPlay -> return@onPreviewKeyEvent does { playing.play() }
                Key.MediaPause, Key.MediaStop -> return@onPreviewKeyEvent does { playing.pause(); show() }
                Key.MediaFastForward -> return@onPreviewKeyEvent does { step(true, held) }
                Key.MediaRewind -> return@onPreviewKeyEvent does { step(false, held) }
                Key.MediaNext -> return@onPreviewKeyEvent does { if (held == 0) playing.next() }
                Key.MediaPrevious -> return@onPreviewKeyEvent does { if (held == 0) playing.previous() }
            }
            if (ok && down && settle()) return@onPreviewKeyEvent true
            if (over != Over.NOTHING || broken) { if (down) presses++; return@onPreviewKeyEvent false }
            // The buttons for a marked part and for the next video hear OK themselves.
            if (offers && (ok || asks && (e.key == Key.DirectionLeft || e.key == Key.DirectionRight))) return@onPreviewKeyEvent false
            when {
                ok -> does { if (held == 0) { playing.toggle(); show() } }
                e.key == Key.DirectionLeft -> does { step(false, held) }
                e.key == Key.DirectionRight -> does { step(true, held) }
                e.key == Key.DirectionUp || e.key == Key.DirectionDown -> does { show() }
                else -> false
            }
        },
    ) {
        picture(playing)
        if (s.loading && !s.ended && !broken) Spinner(Modifier.align(Alignment.Center).size(64.dp))
        AnimatedVisibility((over == Over.CONTROLS || over == Over.NOTHING && seek != null) && !broken, enter = fadeIn(), exit = fadeOut()) {
            Controls(s, seek?.to ?: at, seek != null, playing, signedIn, buttons = over == Over.CONTROLS, play, knobs, talk, from, onStep = ::step, onSheet = { it, button -> from = button; sheet = it; over = Over.CHOICES }, onMore = { from = it; over = Over.MORE }, onComments = if (comments == null) null else ({ from = it; over = Over.COMMENTS }), onChannel)
        }
        // Over the video, or over the controls when those are there.
        if (!broken && !over.list) Row(Modifier.align(Alignment.BottomEnd).padding(end = TvSide, bottom = if (over == Over.CONTROLS) 190.dp else TvTop + 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            if (asks) NextCard(s.next!!, s.countdown!!, action, { playing.next() }) { playing.stay(); show() }
            else if (segment != null) TvButton("Skip ${Part.of(segment.kind)?.skipped ?: "this part"}", Icons.Rounded.FastForward, main = true, modifier = Modifier.focusRequester(action)) { playing.skip() }
        }
        if (broken) Column(Modifier.align(Alignment.Center).widthIn(max = 560.dp).background(Color.Black.copy(alpha = 0.8f), MaterialTheme.shapes.extraLarge).padding(28.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
            Text(s.trouble!!, color = Color.White, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { TvButton("Try again", main = true, modifier = Modifier.focusRequester(action)) { playing.again() }; TvButton("Close", onClick = onExit) }
        }
        if (over == Over.CHOICES) choicesOf(sheet, s, at, playing)?.let { (title, all) -> ChoicePanel(title, all) { over = Over.CONTROLS; presses++ } }
        if (over == Over.COMMENTS) comments?.let { TvComments(it) }
        if (over == Over.MORE) MoreVideos(remember(s.about, queue) { (queue + listOfNotNull(s.about?.upNext) + s.about?.next.orEmpty().flatMap { it.items }).filter { it.video != null && !it.short && it.video != item?.video }.distinctBy { it.video }.take(30) }) { v -> hide(); playing.open(v) }
        said?.let { Text(it, Modifier.align(Alignment.TopCenter).padding(top = TvTop).background(Color.Black.copy(alpha = 0.75f), CircleShape).padding(horizontal = 18.dp, vertical = 10.dp), Color.White, style = MaterialTheme.typography.titleSmall) }
    }
}

@Composable
private fun Controls(
    s: PlayState, at: Long, seeking: Boolean, playing: Playing, signedIn: Boolean, /** Without them it's only the line, while someone goes back or forward. */ buttons: Boolean, play: FocusRequester, knobs: Map<Sheet, FocusRequester>, talk: FocusRequester, back: FocusRequester?,
    onStep: (Boolean, Int) -> Unit, onSheet: (Sheet, FocusRequester) -> Unit, onMore: (FocusRequester) -> Unit, onComments: ((FocusRequester) -> Unit)?, onChannel: (Channel) -> Unit,
) = Box(Modifier.fillMaxSize().drawBehind { drawRect(Brush.verticalGradient((if (buttons) 0.35f else 0.55f) to Color.Transparent, 1f to Color.Black.copy(alpha = 0.92f))) }, Alignment.BottomStart) {
    val length = s.lengthMs; val chapters = s.about?.chapters.orEmpty(); val chapter = chapterAt(chapters, at)
    Column(Modifier.fillMaxWidth().padding(start = TvSide, end = TvSide, bottom = TvTop)) {
        if (seeking) PreviewStrip(s.video?.previews, at, length, chapter?.title, large = true, Modifier.fillMaxWidth().padding(bottom = 12.dp))
        else {
            Text(s.name(), Modifier.widthIn(max = 640.dp), Color.White, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            listOfNotNull(s.about?.author, s.about?.views, s.about?.age()).joinToString("  \u00b7  ").ifEmpty { null }?.let { Text(it, Modifier.padding(top = 4.dp), Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodyMedium) }
            Spacer(Modifier.height(8.dp))
        }
        if (s.live) Text("Live", Modifier.padding(vertical = 8.dp), Color.White, style = MaterialTheme.typography.labelLarge)
        else {
            var focused by remember { mutableStateOf(false) }
            // With the remote on the line, left and right move along it.
            Box(Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }.onKeyEvent { e -> (e.key == Key.DirectionLeft || e.key == Key.DirectionRight).also { if (it && e.type == KeyEventType.KeyDown) onStep(e.key == Key.DirectionRight, e.nativeKeyEvent.repeatCount) } }.focusable(buttons)) {
                SeekLine(s, if (length > 0) (at.toFloat() / length).coerceIn(0f, 1f) else 0f, seeking || focused, {}, playing::seekTo, Modifier.fillMaxWidth())
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                val small = MaterialTheme.typography.labelLarge
                Text(listOfNotNull(clock(at), chapter?.title.takeIf { !seeking }).joinToString("  \u00b7  "), Modifier.weight(1f), Color.White, style = small, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(clock(length), color = Color.White.copy(alpha = 0.75f), style = small)
            }
        }
        if (!buttons) return@Column
        Row(Modifier.padding(top = 12.dp).focusRestorer(back ?: play).focusGroup(), Arrangement.spacedBy(12.dp), Alignment.Top) {
            Knob(if (s.ended) Icons.Rounded.Replay else if (s.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (s.ended) "Play again" else if (s.playing) "Pause" else "Play", play, main = true) { playing.toggle() }
            if (playing.hasPrevious) Knob(Icons.Rounded.SkipPrevious, "Previous") { playing.previous() }
            if (s.next != null) Knob(Icons.Rounded.SkipNext, "Next") { playing.next() }
            Spacer(Modifier.width(8.dp))
            @Composable fun sheet(kind: Sheet, icon: ImageVector, label: String) { val r = knobs.getValue(kind); Knob(icon, label, r) { onSheet(kind, r) } }
            if (s.offer.sizes.isNotEmpty()) sheet(Sheet.QUALITY, Icons.Rounded.HighQuality, s.offer.showing?.let(::sizeName) ?: "Quality")
            if (s.offer.subtitles.isNotEmpty()) sheet(Sheet.SUBTITLES, Icons.Rounded.ClosedCaption, "Subtitles")
            if (s.offer.audio.size > 1) sheet(Sheet.AUDIO, Icons.Rounded.Translate, "Language")
            if (!s.live) sheet(Sheet.SPEED, Icons.Rounded.Speed, if (s.speed == 1f) "Speed" else speedName(s.speed))
            if (chapters.isNotEmpty()) sheet(Sheet.CHAPTERS, Icons.AutoMirrored.Rounded.List, "Chapters")
            sheet(Sheet.SLEEP, Icons.Rounded.Bedtime, "Sleep timer")
            Spacer(Modifier.width(8.dp))
            val liked = s.about?.liked
            if (signedIn && liked != null) Knob(if (liked == 1) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp, if (liked == 1) "Liked" else "Like") { playing.like(if (liked == 1) 0 else 1) }
            s.maker?.let { id -> Knob(Icons.Rounded.Person, s.about?.author ?: "Channel") { onChannel(Channel(id, s.about?.author.orEmpty(), s.about?.authorImage)) } }
            onComments?.let { open -> Knob(Icons.AutoMirrored.Rounded.Comment, "Comments", talk) { open(talk) } }
            val more = knobs.getValue(Sheet.MORE); Knob(Icons.Rounded.VideoLibrary, "More videos", more) { onMore(more) }
        }
    }
}

/** A round button that says what it does while the remote is on it. */
@Composable
private fun Knob(icon: ImageVector, label: String, focus: FocusRequester = remember { FocusRequester() }, main: Boolean = false, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Layout({
        Box(Modifier.size(52.dp).focusRequester(focus).tvFocus(CircleShape, 1.08f, onFocus = { focused = it }, onClick = onClick).background(Color.White.copy(alpha = if (focused) 1f else if (main) 0.3f else 0.16f), CircleShape), Alignment.Center) { Icon(icon, label, Modifier.size(26.dp), if (focused) Color.Black else Color.White) }
        Text(if (focused) label else "", color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }) { (button, name), _ ->
        // The name may be wider than the button, without pushing the others away.
        val b = button.measure(Constraints()); val n = name.measure(Constraints(maxWidth = 180.dp.roundToPx()))
        layout(b.width, b.height + 26.dp.roundToPx()) { b.place(0, 0); n.place((if (main) 0 else (b.width - n.width) / 2), b.height + 8.dp.roundToPx()) }
    }
}

@Composable
private fun NextCard(v: Item, left: Int, focus: FocusRequester, onPlay: () -> Unit, onStay: () -> Unit) = Row(Modifier.width(480.dp).background(Color.Black.copy(alpha = 0.8f), MaterialTheme.shapes.extraLarge).padding(16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    Box(Modifier.width(168.dp)) { Thumbnail(v, null) }
    Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
        Text("Up next in $left", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelLarge)
        Text(v.name(), color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { TvButton("Play now", main = true, modifier = Modifier.focusRequester(focus), onClick = onPlay); TvButton("Stay", onClick = onStay) }
    }
}

/** A list at the side, so the video stays in view. It opens on what's in use. */
@Composable
private fun BoxScope.ChoicePanel(title: String, all: List<Choice>, onDone: () -> Unit) {
    val open = remember { all.indexOfFirst { it.on }.coerceAtLeast(0) }; val list = rememberLazyListState((open - 2).coerceAtLeast(0)); val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.take() }
    Column(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(380.dp).background(Color.Black.copy(alpha = 0.88f)).focusProperties { onExit = { cancelFocusChange() } }.focusGroup().padding(start = 20.dp, end = TvSide, top = TvTop)) {
        Text(title, Modifier.padding(bottom = 8.dp), Color.White, style = MaterialTheme.typography.titleLarge)
        LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(4.dp, 4.dp, 4.dp, 40.dp)) {
            itemsIndexed(all) { i, c -> TvChoice(c.label, c.about, c.on, if (i == open) Modifier.focusRequester(focus) else Modifier) { c.pick(); onDone() } }
        }
    }
}

/** One of a list, with a check when it's the one in use. */
@Composable
internal fun TvChoice(name: String, about: String?, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }; val ink = if (focused) Color.Black else Color.White
    Row(
        modifier.fillMaxWidth().semantics { selected = on }.tvFocus(MaterialTheme.shapes.large, 1.02f, onFocus = { focused = it }, onClick = onClick)
            .background(Color.White.copy(alpha = if (focused) 1f else if (on) 0.2f else 0.08f)).padding(horizontal = 18.dp, vertical = 11.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, color = ink, style = MaterialTheme.typography.titleSmall)
            about?.let { Text(it, color = ink.copy(alpha = 0.72f), style = MaterialTheme.typography.bodySmall) }
        }
        if (on) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), ink)
    }
}

/** What's in the queue and what goes with this video, over its lower half. */
@Composable
private fun BoxScope.MoreVideos(videos: List<Item>, onVideo: (Item) -> Unit) {
    val focus = remember { FocusRequester() }; val prefs = LocalAppContainer.current.prefs; val watched by prefs.watched.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { focus.take() }
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(0f to Color.Transparent, 0.35f to Color.Black.copy(alpha = 0.85f), 1f to Color.Black)).focusProperties { onExit = { cancelFocusChange() } }.focusGroup().padding(top = 80.dp, bottom = TvTop)) {
        if (videos.isEmpty()) Text("YouTube has nothing next to this video", Modifier.padding(horizontal = TvSide, vertical = 24.dp).focusRequester(focus).focusable(), Color.White)
        else TvRow("More videos", videos, { it.id }) { v -> TvVideoCard(v, v.part(watched), Modifier.width(CardWidth), if (v === videos[0]) Modifier.focusRequester(focus) else Modifier) { onVideo(v) } }
    }
}
