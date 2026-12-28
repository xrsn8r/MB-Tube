package app.materialbox.tube

import app.materialbox.tube.tv.TvActivity
import app.materialbox.tube.tv.isTv
import android.content.Intent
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
        if (Crash.shown(this)) return
        // A TV has pages of its own.
        if (isTv) { startActivity(Intent(this, TvActivity::class.java)); finish(); return }
        // Coming back from the recent apps brings the old one again.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) take(intent)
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

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); take(intent) }
    private fun take(intent: Intent) { (if (intent.action == Intent.ACTION_SEND) intent.getStringExtra(Intent.EXTRA_TEXT) else if (intent.action == Intent.ACTION_VIEW) intent.dataString else null)?.let { container.link.value = it } }

    override fun onStop() { super.onStop(); if (Crash.pending(this) != null) return; container.front = false; container.sync.request(0) }
    override fun onStart() { super.onStart(); if (isFinishing) return; container.front = true; container.updates.appOpened(); container.cores.appOpened(); container.accounts.check(); container.downloads.start(); container.sync.request(500) }
}
