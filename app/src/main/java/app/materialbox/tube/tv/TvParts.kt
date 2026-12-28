package app.materialbox.tube.tv

import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import app.materialbox.tube.attempt
import app.materialbox.tube.data.Channel
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.id
import app.materialbox.tube.ui.Face
import app.materialbox.tube.ui.LocalPageLight
import app.materialbox.tube.ui.PageLight
import app.materialbox.tube.ui.PictureColours
import app.materialbox.tube.ui.Thumbnail
import app.materialbox.tube.ui.name
import app.materialbox.tube.ui.part
import app.materialbox.tube.ui.told
import coil3.compose.AsyncImage
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What a TV may cut off at its edges. */
internal val TvSide = 32.dp
internal val TvTop = 27.dp

/**
 * What the remote is on grows a little and gets a light outline, and with [glow] shines in the page's colour. The shine is
 * a few outlines instead of a blur, which a TV box is too slow for.
 */
@Composable
internal fun Modifier.tvFocus(shape: Shape = MaterialTheme.shapes.large, scale: Float = 1.06f, glow: Boolean = false, onFocus: (Boolean) -> Unit = {}, onClick: () -> Unit): Modifier {
    var focused by remember { mutableStateOf(false) }
    val on by animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 700f), label = "focus")
    val light = LocalPageLight.current.takeIf { glow }; val outline = MaterialTheme.colorScheme.onSurface
    val click by rememberUpdatedState(onClick)
    return this
        .graphicsLayer { val s = 1f + (scale - 1f) * on; scaleX = s; scaleY = s }
        .then(if (light != null) Modifier.drawBehind { if (on > 0.02f) shine(shape, light.now.glow, on.coerceAtMost(1f)) } else Modifier)
        .onFocusChanged { focused = it.isFocused; onFocus(it.isFocused) }
        .then(if (focused) Modifier.border(3.dp, outline, shape) else Modifier)
        .clip(shape)
        // OK on the remote. Here, above what has focus, so the press always arrives.
        .onKeyEvent { e -> (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter).also { if (it && e.type == KeyEventType.KeyUp) click() } }
        .semantics(mergeDescendants = true) { role = Role.Button; onClick(label = null) { click(); true } }
        // Not a clickable: with a touch screen or an air mouse that couldn't be reached with the arrows.
        .focusable()
        .pointerInput(Unit) { detectTapGestures { click() } }
}

private fun DrawScope.shine(shape: Shape, colour: Color, on: Float) {
    val outline = shape.createOutline(size, layoutDirection, this)
    for (n in 1..5) drawOutline(outline, colour.copy(alpha = 0.13f * on), style = Stroke((n * 6).dp.toPx()))
}

/** A pill for the remote. It turns white when it has focus. */
@Composable
internal fun TvButton(text: String, icon: ImageVector? = null, main: Boolean = false, on: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }; val c = MaterialTheme.colorScheme
    val back = if (focused) c.onSurface else Color.White.copy(alpha = if (main || on) 0.3f else 0.13f); val ink = if (focused) c.surface else c.onSurface
    Row(modifier.semantics { selected = on }.tvFocus(CircleShape, 1.05f, onFocus = { focused = it }, onClick = onClick).background(back, CircleShape).padding(horizontal = 20.dp, vertical = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        if (icon != null) Icon(icon, null, Modifier.size(20.dp), ink)
        Text(text, color = ink, style = MaterialTheme.typography.titleSmall, maxLines = 1)
    }
}

internal val CardWidth = 200.dp

/** A video: its picture, and what it's called underneath. */
@Composable
internal fun TvVideoCard(v: Item, part: Float?, modifier: Modifier = Modifier, focus: Modifier = Modifier, onFocus: () -> Unit = {}, onClick: () -> Unit) {
    ReadyColour(v.image)
    var focused by remember { mutableStateOf(false) }; val name = v.name()
    Column(modifier, Arrangement.spacedBy(8.dp)) {
        Box(focus.semantics { contentDescription = name }.tvFocus(glow = true, onFocus = { focused = it; if (it) onFocus() }, onClick = onClick)) { Thumbnail(v, part) }
        Column(Modifier.padding(horizontal = 4.dp).height(56.dp)) {
            val (maker, facts) = v.told()
            Text(name, color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (focused) 1f else 0.85f), style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            (maker ?: facts)?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/** A channel's face with its name. */
@Composable
internal fun TvFace(c: Channel, focus: Modifier = Modifier, onClick: () -> Unit) = Column(Modifier.width(104.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
    Box(focus.semantics { contentDescription = c.title }.tvFocus(CircleShape, 1.08f, glow = true, onClick = onClick)) { Face(c.title, c.image, 84.dp) }
    Text(c.title, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
}

/** A playlist as a card. */
@Composable
internal fun TvListCard(l: Item, modifier: Modifier = Modifier, onClick: () -> Unit) = Column(modifier, Arrangement.spacedBy(8.dp)) {
    Box(Modifier.semantics { contentDescription = l.title }.tvFocus(glow = true, onClick = onClick)) { Thumbnail(l, null) }
    Text(l.title, Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** A row that remembers which of its cards had focus. */
@Composable
internal fun <T> TvRow(title: String, items: List<T>, key: (T) -> Any, modifier: Modifier = Modifier, onRowFocus: () -> Unit = {}, onNearEnd: () -> Unit = {}, card: @Composable (T) -> Unit) {
    val place = LocalTvPlace.current; val list = rememberLazyListState(); val near by rememberUpdatedState(onNearEnd); val once = remember(items) { items.distinctBy(key) }
    LaunchedEffect(list, items.size) { snapshotFlow { (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= items.size - 4 }.collect { if (it && list.firstVisibleItemIndex > 0) near() } }
    Column(modifier.onFocusChanged { if (it.hasFocus) onRowFocus() }) {
        Text(title, Modifier.padding(start = TvSide, bottom = 6.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        CompositionLocalProvider(LocalBringIntoViewSpec provides JustEnough) {
            LazyRow(Modifier.focusRestorer(), list, contentPadding = PaddingValues(horizontal = TvSide, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                // A list can't have the same key twice, and YouTube does repeat itself.
                items(once, key) { Box(place?.card(TvPlace.id(title, key(it))) ?: Modifier) { card(it) } }
            }
        }
    }
}

/** Scrolls no further than needed, for a row in a page that doesn't follow focus itself. */
private val JustEnough = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val end = offset + size
        return if (offset >= 0 && end <= containerSize || offset < 0 && end > containerSize) 0f else if (abs(offset) < abs(end - containerSize)) offset else end - containerSize
    }
}

private const val ACROSS = 4

/** Videos in lines of four, which reads the same for the remote as one big grid. */
internal fun LazyListScope.tvGrid(name: String, videos: List<Item>, watched: Map<String, Prefs.Place>, onFocus: (Item) -> Unit, onVideo: (Item) -> Unit, onList: (Item) -> Unit = {}, /** Goes to the first one. */ first: FocusRequester? = null) =
    items(videos.chunked(ACROSS), { "$name|${it[0].id}" }) { line ->
        val place = LocalTvPlace.current
        Row(Modifier.padding(start = TvSide, end = TvSide, top = 8.dp, bottom = 8.dp), Arrangement.spacedBy(16.dp)) {
            line.forEach { v ->
                val at = Modifier.weight(1f).then(place?.card(TvPlace.id(name, v.id)) ?: Modifier)
                if (v.video != null) TvVideoCard(v, v.part(watched), at, if (first != null && v === videos[0]) Modifier.focusRequester(first) else Modifier, onFocus = { onFocus(v) }) { onVideo(v) } else TvListCard(v, at) { onList(v) }
            }
            repeat(ACROSS - line.size) { Spacer(Modifier.weight(1f)) }
        }
    }

@Composable
internal fun TvTitle(text: String, modifier: Modifier = Modifier) = Text(text, modifier.padding(start = TvSide, end = TvSide, bottom = 8.dp).semantics { heading() }, style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** Instead of a page that has nothing to show. */
@Composable
internal fun TvMessage(title: String, body: String? = null, action: String? = null, onAction: () -> Unit = {}) = Column(Modifier.fillMaxSize().padding(horizontal = 80.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
    Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
    if (body != null) Text(body, Modifier.widthIn(max = 520.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    if (action != null) TvButton(action, onClick = onAction)
}

/** Works out a picture's colour while its card is on the screen, one at a time, so it's there when the remote gets to it. */
@Composable
private fun ReadyColour(url: String?) {
    if (url == null || LocalPageLight.current == null) return
    val context = LocalContext.current
    LaunchedEffect(url) { oneAtATime.withLock { attempt { PictureColours.of(context, url) } } }
}
private val oneAtATime = Mutex()

/** Behind every page: its colour, and with [picture] that video across the top right, melting into it. */
@Composable
internal fun TvBackdrop(light: PageLight, picture: Boolean) {
    var shown by remember { mutableStateOf(light.picture) }
    // Running past videos doesn't load each one's large picture.
    LaunchedEffect(light.picture) { if (shown != null) delay(250); shown = light.picture }
    Box(Modifier.fillMaxSize().drawBehind {
        val t = light.now
        if (picture) drawRect(t.page) else {
            drawRect(Brush.verticalGradient(0f to t.page, 1f to t.foot))
            drawRect(Brush.radialGradient(0f to t.lit, 1f to t.lit.copy(alpha = 0f), center = Offset(size.width * 0.85f, 0f), radius = size.width * 0.62f))
        }
    }) {
        if (!picture) return@Box
        Crossfade(shown, Modifier.align(Alignment.TopEnd).fillMaxWidth(0.72f).fillMaxHeight(0.7f), tween(250), label = "backdrop") { u -> if (u != null) AsyncImage(u, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        Spacer(Modifier.fillMaxSize().drawBehind {
            val t = light.now
            drawRect(Brush.horizontalGradient(0.28f to t.page, 0.5f to t.page.copy(alpha = 0.72f), 0.8f to t.page.copy(alpha = 0.05f)))
            drawRect(Brush.verticalGradient(0.2f to t.page.copy(alpha = 0f), 0.48f to t.page.copy(alpha = 0.65f), 0.7f to t.page, 1f to t.foot))
        })
    }
}
