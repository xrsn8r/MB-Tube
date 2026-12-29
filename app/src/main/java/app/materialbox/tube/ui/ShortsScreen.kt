package app.materialbox.tube.ui

import app.materialbox.common.rememberPowerSave
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ThumbUp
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.materialbox.tube.data.About
import app.materialbox.tube.data.Channel
import app.materialbox.tube.data.Comments
import app.materialbox.tube.data.Save
import app.materialbox.tube.data.line
import app.materialbox.tube.player.CommentsCard
import app.materialbox.tube.player.Picture
import app.materialbox.tube.player.SaveSheet
import app.materialbox.tube.player.ShortsPlayer
import app.materialbox.tube.player.glass
import coil3.compose.AsyncImage
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** Shorts, one above the other. */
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

    LitBy(s.items.getOrNull(feed.at)?.image); LightIcons()
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        // Up to the edges. What a tall screen has left is at the bottom, behind the words and the tabs.
        val high = (maxWidth * 16f / 9f).coerceAtMost(maxHeight); val soft = !rememberPowerSave()
        if (s.items.isEmpty()) { s.trouble?.let { Problem(it, Color.White, feed::again) } ?: LoadingIndicator(Modifier.align(Alignment.Center), Color.White) }
        else key(feed.round) {
            val pager = rememberPagerState(feed.at) { s.items.size }
            LaunchedEffect(pager.settledPage) { s.items.getOrNull(pager.settledPage)?.let { feed.show(pager.settledPage); player.show(it) } }
            VerticalPager(pager, Modifier.fillMaxSize(), key = { s.items[it].video!! }) { n ->
                val v = s.items[n]; val id = v.video!!; val a = s.abouts[id]; val here = n == pager.settledPage && player.item?.video == id; val haze = rememberHazeState()
                Box(Modifier.fillMaxSize()) {
                    if (soft) AsyncImage(v.image, null, Modifier.fillMaxSize().blur(48.dp).drawWithContent { drawContent(); drawRect(Color.Black.copy(alpha = 0.5f)) }, contentScale = ContentScale.Crop)
                    Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(high).hazeSource(haze)) {
                        AsyncImage(v.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        if (here) Picture(player.player, drawn = true) {}
                    }
                    Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClickLabel = if (player.playing) "Pause" else "Play") { player.toggle() })
                    val maker = a?.channelId?.let { Channel(it, a.author.orEmpty(), a.authorImage) }
                    ShortInfo(
                        a, haze, maker?.let { m -> followed.any { it.id == m.id } }, { maker?.let(app.subscriptions::toggle) }, { maker?.let(onChannel) },
                        onLike = { feed.like(id, a?.liked != 1) { context.say(it) } }, onComments = { comments = a?.comments }, onSave = if (me != null) ({ saving = id }) else null, onShare = { context.share("https://youtube.com/shorts/$id") },
                    ) { if (here) Doing(player) else Spacer(Modifier.height(4.dp)) }
                    if (here) Problems(player)
                }
            }
        }
    }
    comments?.let { key -> GlassSheet({ comments = null }) { CommentsCard(remember(key) { app.playing.comments(key) }, true, { comments = null }, Modifier.heightIn(max = 560.dp).padding(horizontal = 12.dp).padding(bottom = 12.dp)) } }
    saving?.let { SaveSheet(it) { saving = null } }
}

/** Light status bar icons while this shows, as there's a picture behind them. */
@Composable
private fun LightIcons() {
    val view = LocalView.current; val dark = LocalDarkTheme.current
    if (!dark) DisposableEffect(Unit) {
        val bars = (view.context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, view) }; bars?.isAppearanceLightStatusBars = false
        onDispose { bars?.isAppearanceLightStatusBars = true }
    }
}

/** What the player is up to. */
@Composable
private fun BoxScope.Problems(player: ShortsPlayer) {
    val trouble = player.trouble
    if (trouble != null) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))) { Problem(trouble, Color.White, player::again) }
    else if (!player.playing) Box(Modifier.align(Alignment.Center).size(72.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape), Alignment.Center) { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(40.dp), Color.White) }
    else if (player.loading) LoadingIndicator(Modifier.align(Alignment.Center), Color.White)
}

/** How far it is. */
@Composable
private fun Doing(player: ShortsPlayer) {
    var part by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(player.playing, player.item) { while (isActive) { part = player.part; if (!player.playing) break; delay(250) } }
    Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.3f)).drawBehind { drawRoundRect(Color.White, size = Size(size.width * part, size.height), cornerRadius = CornerRadius(size.height / 2)) })
}

/** Whose it is and what it's called, over the tabs, with the buttons in one glass pill beside it. */
@Composable
internal fun BoxScope.ShortInfo(a: About?, haze: HazeState, following: Boolean?, onFollow: () -> Unit, onChannel: () -> Unit, onLike: () -> Unit, onComments: () -> Unit, onSave: (() -> Unit)?, onShare: () -> Unit, line: @Composable () -> Unit) = Column(
    Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))).padding(horizontal = Edge)
        .padding(top = 64.dp, bottom = 12.dp + LocalBottomSpace.current + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
    Arrangement.spacedBy(14.dp),
) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(10.dp)) {
            if (a?.author != null) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f, fill = false).clip(CircleShape).clickable(enabled = following != null, onClick = onChannel), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Face(a.author, a.authorImage, 38.dp); Text(a.author, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (following != null) Text(if (following) "Subscribed" else "Subscribe", Modifier.clip(CircleShape).background(if (following) Color.White.copy(alpha = 0.2f) else Color.White).clickable(onClick = onFollow).padding(horizontal = 14.dp, vertical = 8.dp), if (following) Color.White else Color.Black, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
            a?.title?.let { Text(it, color = Color.White, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        Column(Modifier.width(56.dp).glass(haze, RoundedCornerShape(28.dp)).padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (a != null) SideButton(if (a.liked == 1) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp, if (a.liked == 1) "Liked" else "Like", a.likes.number(), onLike)
            if (a?.comments != null) SideButton(Icons.AutoMirrored.Outlined.Comment, "Comments", null, onComments)
            if (onSave != null) SideButton(Icons.AutoMirrored.Rounded.PlaylistAdd, "Save", null, onSave)
            SideButton(Icons.Rounded.Share, "Share", null, onShare)
        }
    }
    line()
}

@Composable
private fun SideButton(icon: ImageVector, says: String, under: String?, onClick: () -> Unit) = Column(Modifier.fillMaxWidth().clickable(onClickLabel = says, role = Role.Button, onClick = onClick).heightIn(min = 52.dp).padding(vertical = 8.dp), Arrangement.Center, Alignment.CenterHorizontally) {
    Icon(icon, says, Modifier.size(24.dp), Color.White)
    if (under != null) Text(under, Modifier.padding(top = 3.dp), Color.White, style = MaterialTheme.typography.labelSmall)
}

/** YouTube writes "N/A" when a video hides its likes. */
internal fun String?.number(): String? = this?.takeIf { t -> t.any { it.isDigit() } }

internal fun Context.say(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
internal fun Context.share(link: String) = startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link), null))
