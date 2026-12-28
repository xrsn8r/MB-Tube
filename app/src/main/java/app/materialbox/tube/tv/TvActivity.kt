package app.materialbox.tube.tv

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.materialbox.tube.Crash
import app.materialbox.tube.TubeApp
import app.materialbox.tube.data.Look
import app.materialbox.tube.ui.LocalAppContainer
import app.materialbox.tube.ui.TubeTheme

/** The app on a TV, opened from its row of apps. */
class TvActivity : ComponentActivity() {
    private val container get() = (application as TubeApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Crash.shown(this)) return
        setContent {
            CompositionLocalProvider(LocalAppContainer provides container) {
                val choices by container.prefs.choices.collectAsStateWithLifecycle()
                // TVs are in dark rooms.
                TubeTheme(Look.DARK, choices.black) { TvRoot() }
            }
        }
    }

    override fun onStart() { super.onStart(); if (isFinishing) return; container.front = true; container.updates.appOpened(); container.cores.appOpened(); container.accounts.check(); container.sync.request(500) }
    /** On a TV another app is over the whole screen, so nothing goes on. */
    override fun onStop() { super.onStop(); if (Crash.pending(this) != null) return; if (!isChangingConfigurations) container.playing.pause(); container.front = false; container.sync.request(0) }
}

/** A TV or a box for one, which is used with a remote and has little memory. */
internal val Context.isTv get() = packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)

/** A new process, which is what opens a new core. */
internal fun Context.startOver(at: Class<*>) { startActivity(Intent.makeRestartActivityTask(ComponentName(this, at))); Runtime.getRuntime().exit(0) }
