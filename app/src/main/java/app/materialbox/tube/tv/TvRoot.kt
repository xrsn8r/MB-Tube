package app.materialbox.tube.tv

import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.materialbox.tube.attempt
import app.materialbox.tube.data.Channel
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Subscriptions
import app.materialbox.tube.player.Playing
import app.materialbox.tube.ui.Arrow
import app.materialbox.tube.ui.FollowPicture
import app.materialbox.tube.ui.Home
import app.materialbox.tube.ui.HomeModel
import app.materialbox.tube.ui.LocalAppContainer
import app.materialbox.tube.ui.LocalArrow
import app.materialbox.tube.ui.LocalPageLight
import app.materialbox.tube.ui.PageLight
import app.materialbox.tube.ui.Search
import app.materialbox.tube.ui.Topic
import app.materialbox.tube.ui.You
import app.materialbox.tube.update.UpdateState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class TvTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Rounded.Home), SUBSCRIPTIONS("Subscriptions", Icons.Rounded.Subscriptions), SEARCH("Search", Icons.Rounded.Search), YOU("You", Icons.Rounded.AccountCircle), SETTINGS("Settings", Icons.Rounded.Settings)
}

/** Pages on top of a tab. Back closes the last one. */
internal sealed interface TvPage {
    data class Maker(val channel: Channel) : TvPage
    /** A playlist, or the history without an [id]. */
    data class Videos(val title: String, val id: String?) : TvPage
}

/** Where a page can go. */
internal class TvGo(val video: (Item) -> Unit, val channel: (Channel) -> Unit, val list: (String, String?) -> Unit)

@Composable
internal fun TvRoot(light: PageLight = remember { PageLight() }, picture: @Composable (Playing) -> Unit = { TvPicture(it) }) {
    val container = LocalAppContainer.current; val playing = container.playing
    var tab by rememberSaveable { mutableStateOf(TvTab.HOME) }
    val stack = remember { mutableStateListOf<TvPage>() }; val place = remember { TvPlace() }; val saved = rememberSaveableStateHolder()
    // A video from last time waits in "Carry on watching" instead of starting by itself.
    var watching by rememberSaveable { mutableStateOf(false) }
    fun show(page: TvPage) { place.pageOpened(); stack += page }
    val go = remember { TvGo({ playing.open(it); watching = true }, { show(TvPage.Maker(it)) }, { title, id -> show(TvPage.Videos(title, id)) }) }
    val choices by container.prefs.choices.collectAsStateWithLifecycle()
    val arrow = remember(choices.titles, choices.pictures) { if (choices.titles || choices.pictures) Arrow(container.community, choices.titles, choices.pictures) else null }
    CompositionLocalProvider(LocalPageLight provides light, LocalTvPlace provides place, LocalArrow provides arrow) {
        FollowPicture(light)
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            if (watching) TvPlayer(playing, container.accounts.me.collectAsStateWithLifecycle().value != null, picture, onChannel = { playing.close(); watching = false; show(TvPage.Maker(it)) }) { playing.close(); watching = false; place.comeBack() }
            else Pages(tab, stack, saved, light, go) { if (it != tab) { saved.removeState(tab.name); tab = it } }
        }
    }
}

@Composable
private fun BoxScope.Pages(tab: TvTab, stack: MutableList<TvPage>, saved: SaveableStateHolder, light: PageLight, go: TvGo, onTab: (TvTab) -> Unit) {
    val container = LocalAppContainer.current; val place = LocalTvPlace.current; val top = stack.lastOrNull(); val home = viewModel { HomeModel(container) }
    var refreshing by remember { mutableStateOf(false) }; val scope = rememberCoroutineScope()
    place?.Settle()
    TvBackdrop(light, picture = top == null && tab == TvTab.HOME)
    Box(Modifier.fillMaxSize().onPreviewKeyEvent { place?.settled(); false }) {
        Box(Modifier.fillMaxSize().padding(start = if (top == null) RailWidth else 0.dp)) {
            when (top) {
                is TvPage.Maker -> TvChannel(top.channel, go)
                is TvPage.Videos -> TvVideos(top.title, top.id, go)
                null -> saved.SaveableStateProvider(tab.name) {
                    when (tab) { TvTab.HOME -> TvHome(home, go); TvTab.SUBSCRIPTIONS -> TvSubscriptions(go); TvTab.SEARCH -> TvSearch(go); TvTab.YOU -> TvYou(go); TvTab.SETTINGS -> TvSettings() }
                }
            }
        }
        if (top == null) SideRail(tab, onTab, refreshing) {
            if (!refreshing) scope.launch {
                refreshing = true
                // What was watched on the phone comes first.
                attempt { container.sync.syncNow() }; Topic.entries.forEach { home.of(it).again() }; container.subscriptions.refresh(manual = true)
                delay(800); refreshing = false
            }
        }
    }
    BackHandler(top != null || tab != TvTab.HOME) { if (top != null) { stack.removeAt(stack.lastIndex); place?.pageClosed() } else onTab(TvTab.HOME) }
}

/** The bar while it's closed. Pages start after it. */
private val RailWidth = 76.dp

/** The tabs, down the left side. With focus it opens over the page and shows their names; moving up and down it changes tabs. */
@Composable
private fun SideRail(tab: TvTab, onTab: (TvTab) -> Unit, refreshing: Boolean, onRefresh: () -> Unit) {
    val container = LocalAppContainer.current; val update by container.updates.state.collectAsStateWithLifecycle()
    val requesters = remember { TvTab.entries.associateWith { FocusRequester() } }
    // Only going up and down changes tabs. Focus that lands here in another way, because a button went away, doesn't.
    var stepping by remember { mutableStateOf(false) }; var has by remember { mutableStateOf(false) }
    // Android puts focus here for a moment at the start; the bar only opens when someone goes to it.
    val open = has && LocalTvPlace.current?.settling != true
    val width by animateDpAsState(if (open) 220.dp else RailWidth, label = "rail"); val part by animateFloatAsState(if (open) 1f else 0f, label = "open")
    val light = LocalPageLight.current; val c = MaterialTheme.colorScheme
    Box(Modifier.fillMaxHeight().width(width), Alignment.CenterStart) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                .drawBehind { drawRoundRect((light?.now?.lit ?: c.surfaceContainer).copy(alpha = 0.6f + 0.4f * part), cornerRadius = CornerRadius(26.dp.toPx())) }
                .onFocusChanged { has = it.hasFocus }
                .onPreviewKeyEvent { e -> if (e.type == KeyEventType.KeyDown) stepping = e.key == Key.DirectionUp || e.key == Key.DirectionDown; false }
                .focusRestorer(requesters.getValue(tab)).focusGroup().padding(6.dp),
            Arrangement.spacedBy(8.dp),
        ) {
            TvTab.entries.forEach { t ->
                RailItem(t.label, t.icon, t == tab, open, Modifier.focusRequester(requesters.getValue(t)), alert = t == TvTab.SETTINGS && update is UpdateState.Available, onFocus = { if (stepping) { stepping = false; onTab(t) } }) { onTab(t) }
            }
            // Only turns while there's something to wait for, so nothing is drawn for nothing.
            val turn = if (refreshing) rememberInfiniteTransition(label = "refresh").animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "turn") else null
            RailItem("Refresh", Icons.Rounded.Refresh, false, open, Modifier, turn = { turn?.value ?: 0f }, onClick = onRefresh)
        }
    }
}

@Composable
private fun RailItem(label: String, icon: ImageVector, on: Boolean, open: Boolean, modifier: Modifier, alert: Boolean = false, turn: () -> Float = { 0f }, onFocus: () -> Unit = {}, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }; val c = MaterialTheme.colorScheme; val ink = if (focused) c.surface else c.onSurface.copy(alpha = if (on) 1f else 0.72f)
    Row(
        modifier.fillMaxWidth().semantics { selected = on }.tvFocus(CircleShape, 1f, onFocus = { focused = it; if (it) onFocus() }, onClick = onClick)
            .background(if (focused) c.onSurface else if (on) Color.White.copy(alpha = 0.18f) else Color.Transparent, CircleShape).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, label, Modifier.size(20.dp).graphicsLayer { rotationZ = turn() }.drawWithContent { drawContent(); if (alert) drawCircle(c.error, 4.dp.toPx(), Offset(size.width, 0f)) }, ink)
        if (open) Text(label, Modifier.padding(start = 14.dp), ink, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}
