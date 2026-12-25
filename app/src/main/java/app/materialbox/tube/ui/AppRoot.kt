package app.materialbox.tube.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.materialbox.tube.player.MiniHeight
import app.materialbox.tube.player.PlayerHost
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.serialization.Serializable

@Serializable data object HomeRoute
@Serializable data object SettingsRoute

/** Space the small player takes at the bottom of every page. */
internal val LocalMiniSpace = staticCompositionLocalOf<Dp> { 0.dp }

@Composable
fun AppRoot() = Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    val container = LocalAppContainer.current; val nav = rememberNavController(); val focus = LocalFocusManager.current; val haze = rememberHazeState()
    val state = container.playing.state.collectAsStateWithLifecycle(); val open by remember { derivedStateOf { state.value.item != null } }
    CompositionLocalProvider(LocalMiniSpace provides if (open) MiniHeight + 12.dp else 0.dp) {
        Box(Modifier.fillMaxSize().hazeSource(haze).background(MaterialTheme.colorScheme.background)) {
            NavHost(nav, HomeRoute) {
                composable<HomeRoute> { HomeScreen(onVideo = { focus.clearFocus(); container.playing.open(it) }, onSettings = { nav.navigate(SettingsRoute) }) }
                composable<SettingsRoute> { SettingsScreen(onBack = { nav.popBackStack() }) }
            }
        }
    }
    if (open) PlayerHost(container.playing, container.prefs, miniBottom = 12.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(), behind = haze)
}
