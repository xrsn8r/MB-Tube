package app.materialbox.tube.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.materialbox.tube.data.Channel
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.line
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.drop

internal val Edge = 16.dp
@Composable internal fun bottomPadding() = PaddingValues(bottom = 24.dp + LocalBottomSpace.current + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())

@Composable
internal fun Problem(text: String, ink: Color = MaterialTheme.colorScheme.onSurfaceVariant, onAgain: () -> Unit) = Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = ink, textAlign = TextAlign.Center)
    QuietButton("Try again", onAgain)
}

/** A video over the whole width. [face] is its channel, when that's known. */
@Composable
internal fun BigCard(v: Item, watched: Map<String, Prefs.Place>, face: Channel? = null, onVideo: (Item) -> Unit) {
    val menu = LocalItemMenu.current
    Column(Modifier.fillMaxWidth().padding(horizontal = Edge).clip(MaterialTheme.shapes.large).combinedClickable(onLongClickLabel = "More", onLongClick = { menu(v) }) { onVideo(v) }) {
        Thumbnail(v, v.part(watched))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (face != null) Box(Modifier.padding(start = 4.dp, end = 8.dp)) { Face(face.title, face.image, 38.dp) }
            Column(Modifier.weight(1f).padding(start = 4.dp, top = 10.dp, bottom = 10.dp), Arrangement.spacedBy(2.dp)) {
                Text(v.name(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                v.line()?.let { Small(it) }
            }
            IconButton({ menu(v) }) { Icon(Icons.Rounded.MoreVert, "More for ${v.title}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** One of two beside each other. */
@Composable
internal fun HalfCard(v: Item, watched: Map<String, Prefs.Place>, modifier: Modifier, onVideo: (Item) -> Unit) {
    val menu = LocalItemMenu.current
    Column(modifier.clip(MaterialTheme.shapes.large).combinedClickable(onLongClickLabel = "More", onLongClick = { menu(v) }) { onVideo(v) }) {
        Thumbnail(v, v.part(watched)); Words(v, Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 6.dp))
    }
}

/** A video as one line of a list. Pressing and holding it opens what can be done with it. */
@Composable
internal fun VideoLine(v: Item, part: Float?, modifier: Modifier = Modifier, under: String? = null, trouble: Boolean = false, onLong: (() -> Unit)? = null, end: (@Composable () -> Unit)? = null, onVideo: (Item) -> Unit) {
    val menu = LocalItemMenu.current
    Row(
        modifier.fillMaxWidth().padding(horizontal = Edge - 8.dp).clip(RoundedCornerShape(24.dp)).combinedClickable(onLongClickLabel = "More", onLongClick = onLong ?: { menu(v) }) { onVideo(v) }.padding(horizontal = 8.dp, vertical = 6.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.width(148.dp)) { Thumbnail(v, part, RoundedCornerShape(16.dp)) }
        if (under == null) Words(v, Modifier.weight(1f)) else Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Text(v.name(), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(under, color = if (trouble) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        end?.invoke()
    }
}

/** What it's called, who made it, and how it's doing. */
@Composable
internal fun Words(v: Item, modifier: Modifier) = Column(modifier, Arrangement.spacedBy(2.dp)) {
    val (maker, facts) = v.told(); val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Text(v.name(), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
    maker?.let { Text(it, color = soft, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    facts?.let { Text(it, color = soft, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

/** Its channel, then the rest. YouTube gives both in one line, which starts with the views on a channel's own page. */
internal fun Item.told(): Pair<String?, String?> {
    val parts = line()?.split(" \u00b7 ") ?: return null to null
    return if (parts.size < 2 || FACT.containsMatchIn(parts[0])) null to parts.joinToString(" \u00b7 ") else parts[0] to parts.drop(1).joinToString(" \u00b7 ")
}
private val FACT = Regex("^[\\d.,]+ ?[KMB]? (views?|watching|waiting)\\b", RegexOption.IGNORE_CASE)

/** The rest of a list, a line each. */
internal fun LazyListScope.videoLines(videos: List<Item>, watched: Map<String, Prefs.Place>, onVideo: (Item) -> Unit) = items(videos, { it.video!! }) { v -> VideoLine(v, v.part(watched), onVideo = onVideo) }

/** The first video big, the others a line each. */
internal fun LazyListScope.bigThenLines(videos: List<Item>, watched: Map<String, Prefs.Place>, faces: Map<String, Channel> = emptyMap(), onVideo: (Item) -> Unit) {
    val first = videos.firstOrNull() ?: return
    item(first.video) { BigCard(first, watched, faces[first.channel], onVideo) }
    videoLines(videos.drop(1), watched, onVideo)
}

internal val LineGap = 4.dp

internal fun LazyListScope.loadingMore() = item("loading") { Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { Spinner() } }

/** How far it was watched, here or, for someone who's signed in, anywhere. */
internal fun Item.part(here: Map<String, Prefs.Place>): Float? = here[video]?.part ?: watched.takeIf { it in 1..100 }?.let { it / 100f }

@Composable
internal fun Thumbnail(v: Item, watched: Float?, shape: Shape = MaterialTheme.shapes.large) = Box(Modifier.fillMaxWidth().aspectRatio(16f / 9).clip(shape).background(veil(0.08f))) {
    AsyncImage(v.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    // Over YouTube's own, which stays when DeArrow has none ready.
    v.betterImage()?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    if (!v.badge.isNullOrBlank()) Text(v.badge, Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = if (watched != null) 16.dp else 8.dp).background(Color.Black.copy(alpha = 0.65f), CircleShape).padding(horizontal = 9.dp, vertical = 3.dp), Color.White, style = MaterialTheme.typography.labelMedium)
    if (watched != null) WatchedLine(watched, Modifier.align(Alignment.BottomCenter).padding(9.dp))
}

/** How far a video was watched, over its picture. Always the light tone, which can be seen on any. */
@Composable
internal fun WatchedLine(part: Float, modifier: Modifier) {
    val glow = LocalPageLight.current?.tones?.glow?.takeIf { LocalDarkTheme.current } ?: Color.White
    Box(modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f))) { Box(Modifier.fillMaxWidth(part).fillMaxHeight().background(glow, CircleShape)) }
}

fun clock(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }

/** A channel's picture, or its first letter. */
@Composable
internal fun Face(name: String, image: String?, size: Dp) = Box(Modifier.size(size).clip(CircleShape).background(veil(0.16f)), Alignment.Center) {
    if (image == null) Text(name.trim().take(1).uppercase(), color = MaterialTheme.colorScheme.onSurface, style = if (size > 60.dp) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge)
    else AsyncImage(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
}

/** White until it's followed. */
@Composable
internal fun FollowButton(following: Boolean, modifier: Modifier = Modifier, height: Dp = 44.dp, onClick: () -> Unit) = if (following) QuietButton("Subscribed", onClick, modifier, height = height) else MainButton("Subscribe", onClick, modifier, height = height)
