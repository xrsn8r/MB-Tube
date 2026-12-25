package app.materialbox.tube.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable

@Serializable data object HomeRoute
@Serializable data object SettingsRoute
@Serializable data class WatchRoute(val id: String, val title: String)

@Composable
fun AppRoot() = Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    val nav = rememberNavController()
    NavHost(nav, HomeRoute) {
        composable<HomeRoute> { HomeScreen(onVideo = { nav.navigate(WatchRoute(it.video!!, it.title)) }, onSettings = { nav.navigate(SettingsRoute) }) }
        composable<WatchRoute> { e -> e.toRoute<WatchRoute>().let { r -> WatchScreen(r.id, r.title, onVideo = { nav.navigate(WatchRoute(it.video!!, it.title)) { popUpTo(HomeRoute) } }) } }
        composable<SettingsRoute> { SettingsScreen(onBack = { nav.popBackStack() }) }
    }
}
