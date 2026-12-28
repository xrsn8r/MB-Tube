package app.materialbox.tube.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.materialbox.tube.data.Channel
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Post
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.ProfilePage
import app.materialbox.tube.data.id
import app.materialbox.tube.data.line
import app.materialbox.tube.player.video
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.first

/** Where the things on a channel's page lead. */
internal class Open(val video: (Item) -> Unit = {}, val channel: (Channel) -> Unit = {}, /** A playlist, by its name and id. */ val list: (String, String) -> Unit = { _, _ -> }, /** Plays several. */ val all: ((List<Item>) -> Unit)? = null) {
    fun of(i: Item) = when { i.video != null -> video(i); i.playlist != null -> list(i.title, "VL${i.playlist}"); i.channel != null -> channel(Channel(i.channel, i.title, i.image)); else -> Unit }
}

/** Everything on a tab: videos one below the other, Shorts three in a row, playlists, posts, and shelves to swipe through. */
internal fun LazyListScope.profilePage(page: ProfilePage, watched: Map<String, Prefs.Place>, open: Open) {
    val (shorts, rest) = page.items.distinctBy { it.id }.partition { it.short }
    val big = rest.firstOrNull { it.video != null }
    rest.forEach { i ->
        when {
            i === big -> item(i.id) { BigCard(i, watched, onVideo = open.video) }
            i.video != null -> item(i.id) { VideoLine(i, i.part(watched), onVideo = open.video) }
            i.post != null -> item(i.id) { PostCard(i.post, watched, open.video, Modifier.fillMaxWidth().padding(horizontal = Edge).padding(bottom = 8.dp)) }
            i.playlist != null -> item(i.id) { ListRow(i) { open.of(i) } }
            i.channel != null -> item(i.id) { Row(Modifier.fillMaxWidth().clickable { open.of(i) }.padding(horizontal = Edge, vertical = 4.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { Face(i.title, i.image, 56.dp); Names(i) } }
        }
    }
    shorts.chunked(3).forEach { row ->
        item(row.first().id) {
            Row(Modifier.fillMaxWidth().padding(horizontal = Edge).padding(bottom = 4.dp), Arrangement.spacedBy(8.dp)) { row.forEach { ShortCard(it, Modifier.weight(1f)) { open.of(it) } }; repeat(3 - row.size) { Spacer(Modifier.weight(1f)) } }
        }
    }
    page.shelves.forEachIndexed { n, s -> item("shelf $n") { ShelfRow(s, watched, open) } }
}

@Composable
private fun ShelfRow(s: ProfilePage.Shelf, watched: Map<String, Prefs.Place>, open: Open) = Column(Modifier.padding(top = 8.dp, bottom = 6.dp), Arrangement.spacedBy(12.dp)) {
    if (s.title != null) Row(Modifier.fillMaxWidth().then(if (s.playlist != null) Modifier.clickable { open.list(s.title, "VL${s.playlist}") } else Modifier).padding(horizontal = Edge, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(s.title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (s.playlist != null) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Show all", tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    LazyRow(contentPadding = PaddingValues(horizontal = Edge), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        itemsIndexed(s.items, { n, i -> "$n ${i.id}" }) { _, i ->
            when {
                i.short -> ShortCard(i, Modifier.width(132.dp)) { open.of(i) }
                i.post != null -> PostCard(i.post, watched, open.video, Modifier.width(300.dp), short = true)
                i.video != null -> Column(Modifier.width(248.dp).clip(MaterialTheme.shapes.large).clickable { open.of(i) }, Arrangement.spacedBy(8.dp)) { Thumbnail(i, i.part(watched)); Names(i, Modifier.padding(start = 4.dp, end = 4.dp, bottom = 6.dp)) }
                i.playlist != null -> Column(Modifier.width(248.dp).clip(MaterialTheme.shapes.large).clickable { open.of(i) }, Arrangement.spacedBy(8.dp)) { Stack(i, Modifier.fillMaxWidth()); Names(i.copy(about = null), Modifier.padding(start = 4.dp, end = 4.dp, bottom = 6.dp)) }
                i.channel != null -> Column(Modifier.width(112.dp).clip(MaterialTheme.shapes.large).clickable { open.of(i) }.padding(vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                    Face(i.title, i.image, 80.dp); Text(i.title, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun Names(i: Item, modifier: Modifier = Modifier) = Column(modifier, Arrangement.spacedBy(2.dp)) {
    Text(i.name(), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    i.line()?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

@Composable
private fun ShortCard(i: Item, modifier: Modifier, onClick: () -> Unit) = Column(modifier.clip(MaterialTheme.shapes.large).clickable(onClick = onClick), Arrangement.spacedBy(8.dp)) {
    AsyncImage(i.image, null, Modifier.fillMaxWidth().aspectRatio(9f / 16).clip(MaterialTheme.shapes.large).background(veil(0.08f)), contentScale = ContentScale.Crop)
    Names(i, Modifier.padding(start = 4.dp, end = 4.dp, bottom = 6.dp))
}

/** A playlist's picture, with how many are in it. */
@Composable
private fun Stack(i: Item, modifier: Modifier) = Box(modifier.aspectRatio(16f / 9).clip(MaterialTheme.shapes.large).background(veil(0.08f))) {
    AsyncImage(i.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    i.about?.let { Row(Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color.Black.copy(alpha = 0.7f), CircleShape).padding(horizontal = 8.dp, vertical = 3.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) { Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, null, Modifier.size(16.dp), Color.White); Text(it, color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1) } }
}

@Composable
private fun ListRow(i: Item, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().padding(horizontal = Edge).clip(MaterialTheme.shapes.large).clickable(onClick = onClick), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    Stack(i, Modifier.width(168.dp)); Text(i.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
}

/** [short] keeps every post in a row the same height. */
@Composable
internal fun PostCard(p: Post, watched: Map<String, Prefs.Place>, onVideo: (Item) -> Unit, modifier: Modifier = Modifier, short: Boolean = false) {
    var whole by rememberSaveable(p.id) { mutableStateOf(false) }; var long by remember { mutableStateOf(false) }
    Column(modifier.clip(MaterialTheme.shapes.extraLarge).background(veil(0.1f)).then(if (short) Modifier.height(320.dp) else Modifier).padding(16.dp), Arrangement.spacedBy(12.dp)) {
        p.date?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (!p.text.isNullOrBlank()) Column {
            Text(p.text, style = MaterialTheme.typography.bodyLarge, maxLines = if (short) 3 else if (whole) Int.MAX_VALUE else 6, overflow = TextOverflow.Ellipsis, onTextLayout = { if (!whole) long = it.hasVisualOverflow })
            if (long && !whole && !short) QuietButton("Read more", { whole = true })
        }
        val picture = MaterialTheme.shapes.large; val back = veil(0.08f)
        when {
            p.images.isNotEmpty() && short -> AsyncImage(p.images.first(), null, Modifier.fillMaxWidth().weight(1f).clip(picture).background(back), contentScale = ContentScale.Crop)
            p.images.size == 1 -> AsyncImage(p.images[0], null, Modifier.fillMaxWidth().aspectRatio(1f).clip(picture).background(back), contentScale = ContentScale.Crop)
            p.images.size > 1 -> { val pager = rememberPagerState { p.images.size }
                Box { HorizontalPager(pager, pageSpacing = 8.dp) { AsyncImage(p.images[it], null, Modifier.fillMaxWidth().aspectRatio(1f).clip(picture).background(back), contentScale = ContentScale.Crop) }
                    Text("${pager.currentPage + 1} of ${p.images.size}", Modifier.align(Alignment.TopEnd).padding(10.dp).background(Color.Black.copy(alpha = 0.7f), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp), Color.White, style = MaterialTheme.typography.labelMedium) } }
            p.with != null -> Column(Modifier.fillMaxWidth().clip(picture).clickable { onVideo(p.with) }, Arrangement.spacedBy(8.dp)) { Thumbnail(p.with, p.with.part(watched)); if (!short) Names(p.with, Modifier.padding(horizontal = 4.dp)) }
            !p.poll.isNullOrEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                p.poll.take(if (short) 3 else 10).forEach { Text(it, Modifier.fillMaxWidth().border(1.dp, veil(0.25f), MaterialTheme.shapes.medium).padding(horizontal = 14.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyMedium, maxLines = if (short) 1 else 3, overflow = TextOverflow.Ellipsis) }
                p.votes?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        if (short && p.images.isEmpty()) Spacer(Modifier.weight(1f))
        if (p.likes != null || p.comments != null) Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) { p.likes?.let { Count(Icons.Rounded.ThumbUpOffAlt, it, "likes") }; p.comments?.let { Count(Icons.Rounded.ChatBubbleOutline, it, "comments") } }
    }
}

@Composable
private fun Count(icon: ImageVector, n: String, what: String) = Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(icon, what, Modifier.size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant); Text(n, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Quieter than the tabs above them. */
@Composable
internal fun Orders(orders: List<ProfilePage.Order>, onOrder: (String) -> Unit) = Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Edge), Arrangement.spacedBy(4.dp)) {
    orders.forEach { o ->
        Text(o.title, Modifier.clip(CircleShape).background(if (o.on) veil(0.16f) else Color.Transparent).clickable(enabled = !o.on) { onOrder(o.key) }.padding(horizontal = 14.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge, color = if (o.on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
