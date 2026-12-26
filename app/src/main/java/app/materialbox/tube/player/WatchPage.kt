package app.materialbox.tube.player

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import app.materialbox.tube.ui.name
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import app.materialbox.tube.ui.number
import app.materialbox.tube.data.age
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.outlined.Share
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.materialbox.tube.data.Comments
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.line
import app.materialbox.tube.ui.Edge
import app.materialbox.tube.ui.Face
import app.materialbox.tube.ui.FollowButton
import app.materialbox.tube.ui.Thumbnail
import app.materialbox.tube.ui.bottomPadding
import app.materialbox.tube.ui.part
import app.materialbox.tube.ui.rememberPowerSave
import app.materialbox.tube.ui.videoCards
import app.materialbox.tube.ui.videos
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.materials.HazeMaterials
import kotlin.math.roundToInt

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
) {
    val list = rememberLazyListState()
    LaunchedEffect(s.item?.video) { list.scrollToItem(0) }
    val head = @Composable {
        Heading(s) { onSheet(Sheet.ABOUT) }
        Actions(s, following, onFollow, onChannel, onLike, onShare) { onSheet(Sheet.MORE) }
        if (s.countdown != null && s.next != null) NextCard(s.next, s.countdown, onNext, onStay, Modifier.fillMaxWidth().padding(horizontal = Edge).padding(bottom = Gap))
    }
    val card = @Composable { size: Modifier -> comments?.let { CommentsCard(it, reading, onRead, size.padding(horizontal = Edge)) } }
    Column(modifier.fillMaxSize()) {
        if (!low) { head(); card(if (reading) Modifier.weight(1f, fill = false) else Modifier.padding(bottom = Gap)) }
        else if (reading) card(Modifier.weight(1f, fill = false))
        if (!reading) LazyColumn(Modifier.fillMaxWidth().weight(1f), list, contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding().calculateBottomPadding()), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            if (low) item("head") { Column { head(); card(Modifier) } }
            if (queue.isNotEmpty()) item("queue") { QueueRow(queue) { onSheet(Sheet.QUEUE) } }
            val next = videos(s.about?.next.orEmpty())
            if (next.isNotEmpty()) item("next") { Text("Up next", Modifier.padding(horizontal = Edge), style = MaterialTheme.typography.titleLarge) }
            videoCards(next, watched, onVideo)
        }
    }
}

/** The title, who made it and how it's doing. All of it opens the details. */
@Composable
private fun Heading(s: PlayState, onMore: () -> Unit) = Column(Modifier.fillMaxWidth().clickable(enabled = s.about != null, onClickLabel = "Show details", onClick = onMore).padding(horizontal = Edge).padding(top = 12.dp, bottom = 8.dp), Arrangement.spacedBy(4.dp)) {
    val a = s.about; val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Text(s.name(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (a == null) return@Column Text(s.item?.line().orEmpty(), style = MaterialTheme.typography.bodyMedium, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
    a.author?.let { Text(it, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        a.likes.number()?.let { Votes(Icons.Outlined.ThumbUp, "likes", it, soft) }
        s.dislikes?.let { Votes(Icons.Outlined.ThumbDown, "dislikes", it, soft) }
        for (t in listOfNotNull(a.views.number(), a.age())) Text(t, style = MaterialTheme.typography.bodyMedium, color = soft, maxLines = 1)
        Text("more", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun Votes(icon: ImageVector, what: String, n: String, ink: Color) = Row(Modifier.clearAndSetSemantics { contentDescription = "$n $what" }, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) { Icon(icon, null, Modifier.size(14.dp), ink); Text(n, color = ink, style = MaterialTheme.typography.bodyMedium, maxLines = 1) }

@Composable
private fun Actions(s: PlayState, following: Boolean?, onFollow: () -> Unit, onChannel: () -> Unit, onLike: ((Int) -> Unit)?, onShare: () -> Unit, onMore: () -> Unit) = Row(Modifier.fillMaxWidth().padding(start = Edge, end = 4.dp, bottom = Gap).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
    val a = s.about
    if (a != null) Box(Modifier.clip(CircleShape).clickable(enabled = following != null, onClickLabel = "Open the channel", onClick = onChannel)) { Face(a.author.orEmpty(), a.authorImage, 40.dp) }
    Box(Modifier.weight(1f).padding(horizontal = 12.dp)) { if (following != null) FollowButton(following, onFollow) }
    if (a != null && onLike != null) {
        Act(if (a.liked == 1) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp, if (a.liked == 1) "Liked" else "Like") { onLike(if (a.liked == 1) 0 else 1) }
        Act(if (a.liked == 2) Icons.Rounded.ThumbDown else Icons.Outlined.ThumbDown, if (a.liked == 2) "Disliked" else "Dislike") { onLike(if (a.liked == 2) 0 else 2) }
    }
    Act(Icons.Outlined.Share, "Share", onShare)
    Act(Icons.Rounded.MoreHoriz, "More", onMore)
}

@Composable
private fun Act(icon: ImageVector, says: String, onClick: () -> Unit) = IconButton(onClick) { Icon(icon, says) }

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
