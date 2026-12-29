package app.materialbox.tube.ui

import app.materialbox.common.LocalSheetBackdrop
import app.materialbox.common.SheetBackdrop
import app.materialbox.common.rememberPageSlides
import app.materialbox.common.sheetBackdrop
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.materialbox.common.attempt
import app.materialbox.tube.data.Channel
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Link
import app.materialbox.tube.data.id
import app.materialbox.tube.data.linkIn
import app.materialbox.tube.data.trouble
import app.materialbox.tube.lineUpList
import app.materialbox.tube.player.MiniHeight
import app.materialbox.tube.player.PlayerHost
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.serialization.Serializable

@Serializable data object HomeRoute
@Serializable data object ShortsRoute
@Serializable data object SubscriptionsRoute
@Serializable data object SearchRoute
@Serializable data object YouRoute
@Serializable data object ChannelsRoute
/** A playlist, or the history when there's no [id]. */
@Serializable data class ListRoute(val title: String, val id: String? = null)
@Serializable data object DownloadsRoute
@Serializable data object SettingsRoute
@Serializable data class ChannelRoute(val id: String, val title: String, val image: String? = null)

/** Space the nav bar and the small player take at the bottom of a page. */
internal val LocalBottomSpace = staticCompositionLocalOf<Dp> { 0.dp }

@Composable
fun AppRoot() = CompositionLocalProvider(LocalSheetBackdrop provides remember { SheetBackdrop() }, LocalPageLight provides remember { PageLight() }) {
    LocalPageLight.current?.let { FollowPicture(it) }
    Box(Modifier.fillMaxSize().sheetBackdrop().background(MaterialTheme.colorScheme.background)) { Pages() } }

/** Its place in the nav bar, or -1 for a page that's opened from one of those. */
private fun tabOf(d: NavDestination) = when { d.hasRoute<HomeRoute>() -> 0; d.hasRoute<ShortsRoute>() -> 1; d.hasRoute<SubscriptionsRoute>() -> 2; d.hasRoute<YouRoute>() -> 3; d.hasRoute<SearchRoute>() -> 4; else -> -1 }

@Composable
private fun BoxScope.Pages() {
    val container = LocalAppContainer.current; val nav = rememberNavController(); val focus = LocalFocusManager.current; val haze = rememberHazeState()
    val state = container.playing.state.collectAsStateWithLifecycle(); val open by remember { derivedStateOf { state.value.item != null } }
    val here = nav.currentBackStackEntryAsState().value?.destination
    val tab = here?.let(::tabOf) ?: 0
    val slides = rememberPageSlides { e -> tabOf(e.destination) }
    // Settings has no nav bar. It moves out of the way along with the page.
    val barred = here?.hasRoute<SettingsRoute>() != true; val barPart by remember(barred) { derivedStateOf { slides.navBarFraction(barred) } }; val bar = NavBarSpace * barPart
    // Scrolling down makes room: the tabs shrink to one button and the small player moves in beside it. Scrolling up brings them back.
    var small by remember { mutableStateOf(false) }; var last by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(here?.route) { small = false; if (tab in Tabs.indices) last = tab }
    val shrink = remember { object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset { if (available.y < -6f) small = true else if (available.y > 6f) small = false; return Offset.Zero }
    } }
    val compact = small && barred && here?.hasRoute<ShortsRoute>() != true
    // Each tab stays as it was left. The one that's open goes back to its start.
    val go = { to: Int -> nav.navigate(when (to) { 0 -> HomeRoute; 1 -> ShortsRoute; 2 -> SubscriptionsRoute; 3 -> YouRoute; else -> SearchRoute }) { popUpTo(nav.graph.findStartDestination().id) { saveState = true }; launchSingleTop = true; restoreState = true } }
    var menu by remember { mutableStateOf<Item?>(null) }
    fun watch(v: Item, at: Long? = null) { focus.clearFocus(); container.playing.open(v, at) }
    val play = { v: Item -> watch(v) }
    val list = { title: String, id: String -> nav.navigate(ListRoute(title, id)) { launchSingleTop = true } }
    val channel = { c: Channel -> focus.clearFocus(); nav.navigate(ChannelRoute(c.id, c.title, c.image)) { launchSingleTop = true } }
    val link by container.link.collectAsStateWithLifecycle(); val context = LocalContext.current
    LaunchedEffect(link) {
        val text = link ?: return@LaunchedEffect
        val to = linkIn(text).let { if (it is Link.Short && !container.prefs.choices.value.shorts) Link.Watch(it.id) else it }; if (to != null && to !is Link.Watch) container.playing.stepAside()
        when (to) {
            null -> context.say("MB Tube can't open that link")
            is Link.Watch -> { watch(Item(to.id, title = "", image = "https://i.ytimg.com/vi/${to.id}/hqdefault.jpg"), to.atMs); to.list?.let { container.lineUpList(it, setOf(to.id), after = to.id) } }
            is Link.Short -> { container.playing.pause(); container.shorts.from(to.id); go(1) }
            is Link.Playlist -> list("Playlist", "VL${to.id}")
            is Link.Maker -> attempt { to.id ?: container.youtube.channelAt(to.url) }.fold({ channel(Channel(it, "")) }, { context.say(trouble(it)) })
        }
        container.link.value = null
    }
    val choices by container.prefs.choices.collectAsStateWithLifecycle()
    val arrow = remember(choices.titles, choices.pictures) { if (choices.titles || choices.pictures) Arrow(container.community, choices.titles, choices.pictures) else null }
    CompositionLocalProvider(LocalItemMenu provides { menu = it }, LocalArrow provides arrow) {
    CompositionLocalProvider(LocalBottomSpace provides if (open) MiniHeight + 12.dp else 0.dp) {
        Box(Modifier.fillMaxSize().nestedScroll(shrink).hazeSource(haze).background(MaterialTheme.colorScheme.background)) {
            NavHost(
                nav, HomeRoute, enterTransition = slides.enter, exitTransition = slides.exit, popEnterTransition = slides.popEnter, popExitTransition = slides.popExit,
                predictivePopEnterTransition = slides.swipeEnter, predictivePopExitTransition = slides.swipeExit,
            ) {
                composable<HomeRoute> { Page(slides, "HomeRoute") { HomeScreen(play) } }
                composable<ShortsRoute> { Page(slides, "ShortsRoute") { ShortsScreen(channel) } }
                composable<SubscriptionsRoute> { Page(slides, "SubscriptionsRoute") { SubscriptionsScreen(play, channel, onAll = { nav.navigate(ChannelsRoute) { launchSingleTop = true } }) } }
                composable<ChannelsRoute> { Page(slides, "ChannelsRoute") { ChannelsScreen(channel, onBack = { nav.popBackStack() }) } }
                composable<SearchRoute> { Page(slides, "SearchRoute") { SearchScreen(play, channel) { list(it.label, it.asList) } } }
                composable<YouRoute> { Page(slides, "YouRoute") { YouScreen(play, onList = { title, id -> nav.navigate(ListRoute(title, id)) { launchSingleTop = true } }, onDownloads = { nav.navigate(DownloadsRoute) { launchSingleTop = true } }, onSettings = { nav.navigate(SettingsRoute) { launchSingleTop = true } }) } }
                composable<DownloadsRoute> { Page(slides, "DownloadsRoute") { DownloadsScreen(play, onBack = { nav.popBackStack() }) } }
                composable<ListRoute> { e -> Page(slides, "ListRoute") { val r = e.toRoute<ListRoute>(); ListScreen(r.title, r.id, play, onBack = { nav.popBackStack() }) } }
                composable<ChannelRoute> { e -> Page(slides, "ChannelRoute") { val r = e.toRoute<ChannelRoute>(); ChannelScreen(Channel(r.id, r.title, r.image), play, channel, onList = list, onBack = { nav.popBackStack() }) } }
                composable<SettingsRoute> { Page(slides) { SettingsScreen(onBack = { nav.popBackStack() }) } }
            }
        }
    }
    if (barPart > 0f) FloatingNavBar(tab, { to ->
        focus.clearFocus(); go(to)
    }, haze, Modifier.align(Alignment.BottomCenter).graphicsLayer { translationY = (1f - barPart) * 160.dp.toPx() }, compact, if (last == ShortsTab && !choices.shorts) 0 else last, onExpand = { small = false }, shorts = choices.shorts)
    if (open) PlayerHost(container.playing, container.prefs, container.subscriptions, signedIn = container.accounts.me.collectAsStateWithLifecycle().value != null, miniSide = if (compact) NavBarCompactInset else 16.dp, narrow = compact, miniBottom = (if (compact) 10.dp else 8.dp + bar) + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(), behind = haze, onChannel = channel)
    }
    menu?.let { ItemMenu(it, channel) { menu = null } }
}
