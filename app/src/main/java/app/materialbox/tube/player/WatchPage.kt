package app.materialbox.tube.player

import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Download
import android.content.Intent
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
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
import coil3.compose.AsyncImage
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.materials.HazeMaterials
import kotlin.math.roundToInt

/**
 * Everything below the player. What the video is, what can be done with it, its channel and its description stay put; the
 * comments and what to watch next scroll under them. Opened comments take the place of everything but the title and the
 * buttons. In a [low] window all of it scrolls.
 */
@Composable
internal fun WatchPage(
    s: PlayState, watched: Map<String, Prefs.Place>, onChapters: () -> Unit, onVideo: (Item) -> Unit, onNext: () -> Unit, onStay: () -> Unit, modifier: Modifier = Modifier,
    /** Whether its channel is followed; null when that isn't known. */ following: Boolean? = null, onFollow: () -> Unit = {}, onChannel: () -> Unit = {},
    /** Null without an account. */ onLike: ((Int) -> Unit)? = null, onSave: () -> Unit = {},
    /** What the download button says; null leaves it out. */ download: String? = null, onDownload: () -> Unit = {},
    comments: Comments? = null, reading: Boolean = false, onRead: (Boolean) -> Unit = {}, low: Boolean = false,
) {
    val list = rememberLazyListState()
    LaunchedEffect(s.item?.video) { list.scrollToItem(0) }
    val head = @Composable {
        Heading(s)
        Actions(s, onChapters, onLike, onSave, download, onDownload)
        if (s.countdown != null && s.next != null) NextCard(s.next, s.countdown, onNext, onStay, Modifier.fillMaxWidth().padding(horizontal = Edge).padding(bottom = 12.dp))
    }
    val card = @Composable { size: Modifier -> comments?.let { CommentsCard(it, reading, onRead, size.padding(horizontal = Edge)) } }
    Column(modifier.fillMaxSize()) {
        if (!low) head()
        if (!low && !reading && s.about != null) { About(s, following, onFollow, onChannel); Spacer(Modifier.height(Gap)) }
        if (reading) card(Modifier.weight(1f, fill = false))
        if (!reading) LazyColumn(Modifier.fillMaxWidth().weight(1f), list, contentPadding = PaddingValues(bottom = bottomPadding().calculateBottomPadding()), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            if (low) item("head") { Column { head(); if (s.about != null) About(s, following, onFollow, onChannel) } }
            if (comments != null) item("comments") { card(Modifier) }
            val next = videos(s.about?.next.orEmpty())
            if (next.isNotEmpty()) item("next") { Text("Up next", Modifier.padding(horizontal = Edge), style = MaterialTheme.typography.titleLarge) }
            videoCards(next, watched, onVideo)
        }
    }
}

@Composable
private fun Heading(s: PlayState) = Column(Modifier.padding(horizontal = Edge).padding(top = 12.dp, bottom = 12.dp), Arrangement.spacedBy(2.dp)) {
    val a = s.about
    Text(a?.title ?: s.item?.title.orEmpty(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
    val line = if (a == null) s.item?.line() else listOfNotNull(a.author, a.views, a.published?.removePrefix("Published on ")).filter { it.isNotBlank() }.joinToString(" \u00b7 ")
    Text(line.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Actions(s: PlayState, onChapters: () -> Unit, onLike: ((Int) -> Unit)?, onSave: () -> Unit, download: String?, onDownload: () -> Unit) {
    val a = s.about; val context = LocalContext.current
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Edge).padding(bottom = 12.dp), Arrangement.spacedBy(8.dp)) {
        if (a != null && onLike != null) {
            Pill(if (a.liked == 1) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp, a.likes?.takeIf { it.isNotBlank() } ?: if (a.liked == 1) "Liked" else "Like", a.liked == 1, if (a.liked == 1) "Liked" else "Like") { onLike(if (a.liked == 1) 0 else 1) }
            Pill(if (a.liked == 2) Icons.Rounded.ThumbDown else Icons.Outlined.ThumbDown, if (a.liked == 2) "Disliked" else "Dislike", a.liked == 2) { onLike(if (a.liked == 2) 0 else 2) }
            Pill(Icons.AutoMirrored.Rounded.PlaylistAdd, "Save", onClick = onSave)
        }
        if (download != null && !s.live) Pill(if (download == "Downloaded") Icons.Rounded.DownloadDone else Icons.Rounded.Download, download, download == "Downloaded", onClick = onDownload)
        Pill(Icons.Rounded.Share, "Share") { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "https://youtu.be/${s.item?.video}"), null)) }
        if (a != null && a.chapters.isNotEmpty()) Pill(Icons.AutoMirrored.Rounded.ViewList, "Chapters", onClick = onChapters)
    }
}

@Composable
private fun About(s: PlayState, following: Boolean?, onFollow: () -> Unit, onChannel: () -> Unit) = Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(12.dp)) {
    val a = s.about ?: return@Column
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clip(MaterialTheme.shapes.large).clickable(enabled = following != null, onClick = onChannel), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Face(a.author.orEmpty(), a.authorImage, 44.dp)
            Column { Text(a.author.orEmpty(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); a.subscribers?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        }
        if (following != null) FollowButton(following, onFollow)
    }
    if (!a.description.isNullOrBlank()) {
        var open by remember(s.item?.video) { mutableStateOf(false) }
        Text(
            a.description, Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(watchSurface()).clickable(onClickLabel = if (open) "Show less" else "Show more") { open = !open }.animateContentSize().then(if (open) Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()) else Modifier).padding(16.dp),
            MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = if (open) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Pill(icon: ImageVector, label: String, on: Boolean = false, /** What it does, when [label] doesn't say. */ says: String? = null, onClick: () -> Unit) = Surface(onClick, shape = CircleShape, color = if (on) MaterialTheme.colorScheme.secondaryContainer else watchSurface(), contentColor = if (on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface) {
    Row(Modifier.height(40.dp).padding(start = 12.dp, end = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(icon, says, Modifier.size(20.dp)); Text(label, style = MaterialTheme.typography.labelLarge) }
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
                        Text(v.title, Modifier.padding(horizontal = 4.dp).padding(bottom = 4.dp), Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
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
