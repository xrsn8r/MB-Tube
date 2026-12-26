package app.materialbox.tube

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.materialbox.tube.ui.AppRoot
import app.materialbox.tube.ui.LocalAppContainer
import app.materialbox.tube.ui.LocalDarkTheme
import app.materialbox.tube.ui.TubeTheme

class MainActivity : ComponentActivity() {
    private val container get() = (application as TubeApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(navigationBarStyle = SystemBarStyle.auto(0, 0))
        super.onCreate(savedInstanceState)
        setContent {
            CompositionLocalProvider(LocalAppContainer provides container) {
                val choices by container.prefs.choices.collectAsStateWithLifecycle()
                TubeTheme(choices.look, choices.black) {
                    val dark = LocalDarkTheme.current
                    LaunchedEffect(dark) {
                        val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                    }
                    AppRoot()
                }
            }
        }
    }

    override fun onStart() { super.onStart(); container.updates.appOpened(); container.cores.appOpened(); container.accounts.check(); container.downloads.start() }
}
