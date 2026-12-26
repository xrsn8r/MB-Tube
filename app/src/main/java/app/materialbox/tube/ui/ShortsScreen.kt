package app.materialbox.tube.ui

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.materialbox.tube.data.About
import app.materialbox.tube.data.Channel
import app.materialbox.tube.data.Item
import app.materialbox.tube.player.CommentsCard
import app.materialbox.tube.player.Picture
import app.materialbox.tube.player.SaveSheet
import app.materialbox.tube.player.ShortsPlayer
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** Shorts, one above the other. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ShortsScreen(onChannel: (Channel) -> Unit) {
    val app = LocalAppContainer.current; val feed = app.shorts; val context = LocalContext.current; val view = LocalView.current
    val s by feed.state.collectAsStateWithLifecycle(); val followed by app.subscriptions.all.collectAsStateWithLifecycle(); val me by app.accounts.me.collectAsStateWithLifecycle()
    val player = remember { ShortsPlayer(context.applicationContext, app.http, app.scope, feed, app.largest(), app.watching::reached) }
    LaunchedEffect(player) { app.resized.collect { player.fit(app.largest()) } }
    var comments by remember { mutableStateOf<String?>(null) }; var saving by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(feed.round) { feed.start() }
    LifecycleStartEffect(player) {
        if (app.playing.state.value.playing) app.playing.pause()
        val going = player.item == null || player.wanted; if (going) player.play()
        onStopOrDispose { player.wanted = player.playing; player.pause(); view.keepScreenOn = false }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(player.playing) { view.keepScreenOn = player.playing }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().padding(bottom = 12.dp + LocalBottomSpace.current + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())) {
        Box(Modifier.fillMaxSize().clip(MaterialTheme.shapes.extraLarge).background(Color.Black)) {
            if (s.items.isEmpty()) { s.trouble?.let { Problem(it, Color.White, feed::again) } ?: LoadingIndicator(Modifier.align(Alignment.Center), Color.White) }
            else key(feed.round) {
                val pager = rememberPagerState(feed.at) { s.items.size }
                LaunchedEffect(pager.settledPage) { s.items.getOrNull(pager.settledPage)?.let { feed.show(pager.settledPage); player.show(it) } }
                VerticalPager(pager, Modifier.fillMaxSize(), key = { s.items[it].video!! }) { n ->
                    val v = s.items[n]; val id = v.video!!; val a = s.abouts[id]; val here = n == pager.settledPage && player.item?.video == id
                    Box(Modifier.fillMaxSize()) {
                        AsyncImage(v.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        if (here) Picture(player.player, glow = true) {}
                        Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClickLabel = if (player.playing) "Pause" else "Play") { player.toggle() })
                        if (here) Doing(player)
                        val maker = a?.channelId?.let { Channel(it, a.author.orEmpty(), a.authorImage) }
                        ShortInfo(
                            a, maker?.let { m -> followed.any { it.id == m.id } }, { maker?.let(app.subscriptions::toggle) }, { maker?.let(onChannel) },
                            onLike = { feed.like(id, a?.liked != 1) { context.say(it) } }, onComments = { comments = a?.comments }, onSave = if (me != null) ({ saving = id }) else null, onShare = { context.share("https://youtube.com/shorts/$id") },
                        )
                    }
                }
            }
        }
    }
    comments?.let { key -> GlassSheet({ comments = null }) { CommentsCard(remember(key) { app.playing.comments(key) }, true, { comments = null }, Modifier.heightIn(max = 560.dp).padding(horizontal = 12.dp).padding(bottom = 12.dp)) } }
    saving?.let { SaveSheet(it) { saving = null } }
}

/** What the player is up to, and how far it is. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BoxScope.Doing(player: ShortsPlayer) {
    val trouble = player.trouble
    if (trouble != null) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))) { Problem(trouble, Color.White, player::again) }
    else if (!player.playing) Box(Modifier.align(Alignment.Center).size(72.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape), Alignment.Center) { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(40.dp), Color.White) }
    else if (player.loading) LoadingIndicator(Modifier.align(Alignment.Center), Color.White)
    var part by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(player.playing, player.item) { while (isActive) { part = player.part; if (!player.playing) break; delay(250) } }
    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.2f)).drawBehind { drawRect(Color.White, size = Size(size.width * part, size.height)) })
}

@Composable
internal fun BoxScope.ShortInfo(a: About?, following: Boolean?, onFollow: () -> Unit, onChannel: () -> Unit, onLike: () -> Unit, onComments: () -> Unit, onSave: (() -> Unit)?, onShare: () -> Unit) {
    Row(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))).padding(start = Edge, end = 8.dp, top = 64.dp, bottom = 20.dp),
        Arrangement.spacedBy(12.dp), Alignment.Bottom,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(12.dp)) {
            if (a?.author != null) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f, fill = false).clip(CircleShape).clickable(enabled = following != null, onClick = onChannel), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Face(a.author, a.authorImage, 36.dp); Text(a.author, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (following != null) Text(if (following) "Subscribed" else "Subscribe", Modifier.clip(CircleShape).background(if (following) Color.White.copy(alpha = 0.2f) else Color.White).clickable(onClick = onFollow).padding(horizontal = 14.dp, vertical = 8.dp), if (following) Color.White else Color.Black, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
            a?.title?.let { Text(it, color = Color.White, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (a != null) SideButton(if (a.liked == 1) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp, if (a.liked == 1) "Liked" else "Like", a.likes.number(), onLike)
            if (a?.comments != null) SideButton(Icons.AutoMirrored.Outlined.Comment, "Comments", null, onComments)
            if (onSave != null) SideButton(Icons.AutoMirrored.Rounded.PlaylistAdd, "Save", null, onSave)
            SideButton(Icons.Rounded.Share, "Share", null, onShare)
        }
    }
}

@Composable
private fun SideButton(icon: ImageVector, says: String, under: String?, onClick: () -> Unit) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Box(Modifier.size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)).clickable(onClickLabel = says, onClick = onClick), Alignment.Center) { Icon(icon, says, Modifier.size(24.dp), Color.White) }
    if (under != null) Text(under, Modifier.padding(top = 2.dp), Color.White, style = MaterialTheme.typography.labelMedium)
}

/** YouTube writes "N/A" when a video hides its likes. */
internal fun String?.number(): String? = this?.takeIf { t -> t.any { it.isDigit() } }

internal fun Context.say(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
internal fun Context.share(link: String) = startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link), null))
