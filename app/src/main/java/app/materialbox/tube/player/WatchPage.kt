package app.materialbox.tube.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.scale
import app.materialbox.tube.data.Comments
import app.materialbox.tube.data.Download
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.Save
import app.materialbox.tube.data.age
import app.materialbox.tube.data.line
import app.materialbox.tube.ui.Edge
import app.materialbox.tube.ui.Face
import app.materialbox.tube.ui.FollowButton
import app.materialbox.tube.ui.LineGap
import app.materialbox.tube.ui.Open
import app.materialbox.tube.ui.PartTitle
import app.materialbox.tube.ui.Small
import app.materialbox.tube.ui.Thumbnail
import app.materialbox.tube.ui.Toggle
import app.materialbox.tube.ui.bottomPadding
import app.materialbox.tube.ui.name
import app.materialbox.tube.ui.number
import app.materialbox.tube.ui.part
import app.materialbox.tube.ui.rememberPowerSave
import app.materialbox.tube.ui.veil
import app.materialbox.tube.ui.videoLines
import app.materialbox.tube.ui.videos
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.materials.HazeMaterials
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

/**
 * Everything below the player. What the video is, its channel, the buttons and the comments stay put; what to watch next
 * scrolls under them. Opened comments take its place. In a [low] window all of it scrolls.
 */
@Composable
internal fun WatchPage(
    s: PlayState, watched: Map<String, Prefs.Place>, /** Opens one of the sheets. */ onSheet: (Sheet) -> Unit, onVideo: (Item) -> Unit, onNext: () -> Unit, onStay: () -> Unit, modifier: Modifier = Modifier,
    /** Whether its channel is followed; null when that isn't known. */ following: Boolean? = null, onFollow: () -> Unit = {}, onChannel: () -> Unit = {},
    /** Null without an account. */ onLike: ((Int) -> Unit)? = null, onShare: () -> Unit = {}, queue: List<Item> = emptyList(),
    comments: Comments? = null, reading: Boolean = false, onRead: (Boolean) -> Unit = {}, low: Boolean = false,
    /** What the download button says. */ download: String = "Download", /** Null hides the switch. */ autoplay: Boolean? = null, onAutoplay: (Boolean) -> Unit = {},
) {
    val list = rememberLazyListState()
    LaunchedEffect(s.item?.video) { list.scrollToItem(0) }
    val head = @Composable {
        Heading(s) { onSheet(Sheet.ABOUT) }
        Maker(s, following, onFollow, onChannel)
        Actions(s, onLike, onShare, download, onSheet)
        if (s.countdown != null && s.next != null) NextCard(s.next, s.countdown, onNext, onStay, Modifier.fillMaxWidth().padding(horizontal = Edge).padding(bottom = Gap))
    }
    val card = @Composable { size: Modifier -> comments?.let { CommentsCard(it, reading, onRead, size.padding(horizontal = Edge)) } }
    Column(modifier.fillMaxSize()) {
        if (!low) { head(); card(if (reading) Modifier.weight(1f, fill = false) else Modifier.padding(bottom = Gap)) }
        else if (reading) card(Modifier.weight(1f, fill = false))
        if (!reading) LazyColumn(Modifier.fillMaxWidth().weight(1f), list, contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding().calculateBottomPadding()), verticalArrangement = Arrangement.spacedBy(LineGap)) {
            if (low) item("head") { Column { head(); card(Modifier) } }
            if (queue.isNotEmpty()) item("queue") { QueueRow(queue) { onSheet(Sheet.QUEUE) } }
            val next = videos(s.about?.next.orEmpty())
            if (next.isNotEmpty()) item("next") { PartTitle("Up next", Modifier.padding(bottom = 2.dp)) { if (autoplay != null) Row(Modifier.clip(CircleShape).toggleable(autoplay, role = Role.Switch, onValueChange = onAutoplay).padding(start = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Small("Autoplay"); Toggle(autoplay, null, Modifier.scale(0.75f)) } } }
            videoLines(next, watched, onVideo)
        }
    }
}

/** The title and how it's doing. All of it opens the details. */
@Composable
private fun Heading(s: PlayState, onMore: () -> Unit) = Column(Modifier.fillMaxWidth().clickable(enabled = s.about != null, onClickLabel = "Show details", onClick = onMore).padding(horizontal = Edge).padding(top = 14.dp, bottom = 6.dp), Arrangement.spacedBy(4.dp)) {
    val a = s.about; val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Text(s.name(), style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (a == null) Small(s.item?.line().orEmpty())
    else Row {
        listOfNotNull(a.views.number()?.let { if (it.last().isLetter() && ' ' in it) it else "$it views" }, a.age()).joinToString(" \u00b7 ").takeIf { it.isNotEmpty() }?.let { Text("$it \u00b7 ", color = soft, style = MaterialTheme.typography.bodyMedium, maxLines = 1) }
        Text("more", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Who made it. */
@Composable
private fun Maker(s: PlayState, following: Boolean?, onFollow: () -> Unit, onChannel: () -> Unit) {
    val a = s.about?.takeIf { it.author != null } ?: return Spacer(Modifier.height(56.dp))
    Row(Modifier.fillMaxWidth().padding(horizontal = Edge).heightIn(min = 56.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clip(CircleShape).clickable(enabled = following != null, onClickLabel = "Open the channel", onClick = onChannel), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Face(a.author!!, a.authorImage, 42.dp)
            Column { Text(a.author, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis); a.subscribers.number()?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1) } }
        }
        if (following != null) FollowButton(following, height = 42.dp, onClick = onFollow)
    }
}

/** Everything that can be done with it, in one row. */
@Composable
private fun Actions(s: PlayState, onLike: ((Int) -> Unit)?, onShare: () -> Unit, download: String, onSheet: (Sheet) -> Unit) = Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Edge).padding(top = 4.dp, bottom = Gap), Arrangement.spacedBy(8.dp)) {
    val a = s.about; val likes = a?.likes.number()
    if (a != null && (onLike != null || likes != null)) Act(if (a.liked == 1) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp, likes, if (onLike == null) "$likes likes" else if (a.liked == 1) "Liked" else "Like", a.liked == 1, onLike?.let { { it(if (a.liked == 1) 0 else 1) } })
    if (a != null && (onLike != null || s.dislikes != null)) Act(if (a.liked == 2) Icons.Rounded.ThumbDown else Icons.Outlined.ThumbDown, s.dislikes, if (s.dislikes != null) "${s.dislikes} dislikes" else if (a.liked == 2) "Disliked" else "Dislike", a.liked == 2, onLike?.let { { it(if (a.liked == 2) 0 else 2) } })
    if (onLike != null) Act(Icons.AutoMirrored.Rounded.PlaylistAdd, "Save") { onSheet(Sheet.SAVE) }
    if (!s.live) Act(if (download == "Downloaded") Icons.Rounded.DownloadDone else Icons.Rounded.Download, download) { onSheet(Sheet.DOWNLOAD) }
    Act(Icons.Rounded.Share, "Share", onClick = onShare)
    Act(Icons.Rounded.MoreHoriz, null, "More") { onSheet(Sheet.MORE) }
}

/** A button with a word or a number. White when it's [on], and only something to read without [onClick]. */
@Composable
private fun Act(icon: ImageVector, text: String?, says: String? = null, on: Boolean = false, onClick: (() -> Unit)?) {
    val c = MaterialTheme.colorScheme; val fill by animateColorAsState(if (on) c.onSurface else veil(), label = "fill"); val ink by animateColorAsState(if (on) c.surface else c.onSurface, label = "ink")
    Row(
        Modifier.height(40.dp).clip(CircleShape).background(fill).then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .then(if (says != null) Modifier.semantics { contentDescription = says } else Modifier).padding(horizontal = 14.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) { Icon(icon, null, Modifier.size(20.dp), ink); if (text != null) Text(text, color = ink, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
}

/** What was lined up, and the first of it. */
@Composable
private fun QueueRow(queue: List<Item>, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().padding(horizontal = Edge).clip(MaterialTheme.shapes.large).background(watchSurface()).clickable(onClickLabel = "Open the queue", onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, null)
    Column(Modifier.weight(1f)) { Text("Queue \u00b7 ${queue.size}", style = MaterialTheme.typography.titleSmall); Text(queue.first().name(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

/** Between what stays put and what scrolls away under it. */
private val Gap = 12.dp

/** What comes next, over the fullscreen picture, which keeps playing. */
@Composable
internal fun NextOverlay(motion: PlayerMotion, haze: HazeState, next: List<Item>, watched: Map<String, Prefs.Place>, onVideo: (Item) -> Unit) {
    val shown = motion.reveal.value
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown }.background(Color.Black.copy(alpha = 0.3f)).pointerInput(Unit) { detectTapGestures { motion.closeOverlay() } }) {
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().risen(shown).frosted(haze).padding(vertical = 20.dp), Arrangement.spacedBy(12.dp)) {
            Text("Up next", Modifier.padding(horizontal = 32.dp), Color.White, style = MaterialTheme.typography.titleLarge)
            LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 32.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                items(next, { it.video!! }) { v ->
                    Column(Modifier.width(220.dp).clip(MaterialTheme.shapes.large).clickable { onVideo(v) }, Arrangement.spacedBy(6.dp)) {
                        Thumbnail(v, v.part(watched))
                        Text(v.name(), Modifier.padding(horizontal = 4.dp).padding(bottom = 4.dp), Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** Moved by placing it, not by drawing it elsewhere, so the glass always blurs what's really behind it. */
private fun Modifier.risen(shown: Float) = layout { measurable, constraints ->
    val it = measurable.measure(constraints)
    layout(it.width, it.height) { it.place(0, ((1f - shown) * it.height).roundToInt()) }
}

/** The glass of the player's sheets, dark over any picture. Plain and darker in Battery Saver. */
@Composable
private fun Modifier.frosted(haze: HazeState): Modifier {
    val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    return clip(shape)
        .then(if (rememberPowerSave()) Modifier.background(Color.Black.copy(alpha = 0.75f)) else Modifier.hazeBlur(HazeInput.Sources(haze), HazeMaterials.regular(Color(0xFF1A1A1A))))
        .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.2f), Color.Transparent)), shape)
}
