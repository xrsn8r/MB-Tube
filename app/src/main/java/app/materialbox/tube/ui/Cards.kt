package app.materialbox.tube.ui

import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.line
import coil3.compose.AsyncImage

internal val Edge = 16.dp
@Composable internal fun bottomPadding() = PaddingValues(bottom = 24.dp + LocalBottomSpace.current + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())

@Composable
internal fun Problem(text: String, ink: Color = MaterialTheme.colorScheme.onSurfaceVariant, onAgain: () -> Unit) = Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = ink, textAlign = TextAlign.Center)
    FilledTonalButton(onAgain) { Text("Try again") }
}

/** [watched]: how far videos were watched here before. */
internal fun LazyListScope.videoCards(videos: List<Item>, watched: Map<String, Prefs.Place>, onVideo: (Item) -> Unit) = items(videos, { it.video!! }) { v ->
    val menu = LocalItemMenu.current
    Column(Modifier.fillMaxWidth().padding(horizontal = Edge).clip(MaterialTheme.shapes.large).combinedClickable(onLongClickLabel = "More", onLongClick = { menu(v) }) { onVideo(v) }) {
        Thumbnail(v, v.part(watched))
        Row { Column(Modifier.weight(1f).padding(start = 4.dp, top = 10.dp, bottom = 10.dp), Arrangement.spacedBy(2.dp)) {
            Text(v.name(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            v.line()?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }; IconButton({ menu(v) }) { Icon(Icons.Rounded.MoreVert, "More for ${v.title}", tint = MaterialTheme.colorScheme.onSurfaceVariant) } }
    }
}

/** How far it was watched, here or, for someone who's signed in, anywhere. */
internal fun Item.part(here: Map<String, Prefs.Place>): Float? = here[video]?.part ?: watched.takeIf { it in 1..100 }?.let { it / 100f }

@Composable
internal fun Thumbnail(v: Item, watched: Float?) = Box(Modifier.fillMaxWidth().aspectRatio(16f / 9).clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
    AsyncImage(v.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    // Over YouTube's own, which stays when DeArrow has none ready.
    v.betterImage()?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    if (!v.badge.isNullOrBlank()) Text(v.badge, Modifier.align(Alignment.BottomEnd).padding(8.dp).background(Color.Black.copy(alpha = 0.7f), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp), Color.White, style = MaterialTheme.typography.labelMedium)
    if (watched != null) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color.Black.copy(alpha = 0.5f))) { Box(Modifier.fillMaxWidth(watched).fillMaxHeight().background(MaterialTheme.colorScheme.primary)) }
}

fun clock(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }

/** A channel's picture, or its first letter. */
@Composable
internal fun Face(name: String, image: String?, size: Dp) = Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), Alignment.Center) {
    if (image == null) Text(name.trim().take(1).uppercase(), color = MaterialTheme.colorScheme.onPrimaryContainer, style = if (size > 60.dp) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge)
    else AsyncImage(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
}

@Composable
internal fun FollowButton(following: Boolean, onClick: () -> Unit) = if (following) OutlinedButton(onClick) { Text("Subscribed") } else Button(onClick) { Text("Subscribe") }
