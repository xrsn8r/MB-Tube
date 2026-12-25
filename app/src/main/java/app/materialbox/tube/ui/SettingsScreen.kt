package app.materialbox.tube.ui

import android.content.Intent
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.materialbox.tube.BuildConfig
import app.materialbox.tube.core.CoresState
import app.materialbox.tube.update.UpdateState

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val container = LocalAppContainer.current; val context = LocalContext.current
    val cores by container.cores.state.collectAsStateWithLifecycle(); val update by container.updates.state.collectAsStateWithLifecycle()
    Settings(cores, container.cores.canGoBack, update, onBack, container.cores::check, container.cores::goBack, {
        // A new process, which is what opens the new core.
        context.startActivity(Intent.makeRestartActivityTask(context.packageManager.getLaunchIntentForPackage(context.packageName)!!.component)); Runtime.getRuntime().exit(0)
    }, { container.updates.check() }, container.updates::install)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun Settings(c: CoresState, canGoBack: Boolean, update: UpdateState, onBack: () -> Unit, onCheck: () -> Unit, onGoBack: () -> Unit, onRestart: () -> Unit, onCheckApp: () -> Unit, onInstall: (app.materialbox.tube.update.Update) -> Unit) =
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottomPadding())) {
        Row(Modifier.padding(top = 12.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }; Text("Settings", style = MaterialTheme.typography.headlineLarge) }
        Card("YouTube core") {
            Quiet("The part that talks to YouTube, made from SmartTube. It updates by itself, without a new version of the app.")
            c.using?.let { Text("SmartTube from ${it.date}", style = MaterialTheme.typography.titleMedium); Quiet(listOfNotNull("Version ${it.number} (${it.smartTube.take(7)})", if (c.checkedAt > 0) "checked ${DateUtils.getRelativeTimeSpanString(c.checkedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString().lowercase()}" else null).joinToString(" · ")) }
            if (c.progress != null) LinearWavyProgressIndicator({ c.progress }, Modifier.fillMaxWidth())
            if (c.next != null) { Text("Ready: ${c.next}. It's used from the next start."); Button(onRestart) { Text("Restart now") } }
            else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onCheck, enabled = !c.checking) { Text(if (c.checking) "Checking…" else "Check for a new core") }
                if (canGoBack) TextButton(onGoBack) { Text("Go back") }
            }
            c.message?.let { Quiet(it) }
        }
        Card("MB Tube ${BuildConfig.VERSION_NAME}") {
            when (update) {
                is UpdateState.Available -> { Text("Version ${update.update.version} is out", style = MaterialTheme.typography.titleMedium); Quiet(update.update.notes); Button({ onInstall(update.update) }) { Text("Update") } }
                is UpdateState.NeedsPermission -> Quiet("Allow MB Tube to install updates, then come back.")
                is UpdateState.Downloading -> LinearWavyProgressIndicator({ update.progress }, Modifier.fillMaxWidth())
                is UpdateState.Installing -> Quiet("Installing…")
                else -> { FilledTonalButton(onCheckApp, enabled = update !is UpdateState.Checking) { Text("Check for updates") }; if (update is UpdateState.UpToDate) Quiet("You have the newest version") else if (update is UpdateState.Failed) Quiet(update.message) }
            }
        }
        Card("Thanks to") { Quiet("SmartTube by yuliskov, whose core this app runs on, and NewTube by aleixrodriala, which it's based on. Both are free and open source under the MIT licence.") }
    }

@Composable
private fun Card(title: String, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 8.dp).clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(20.dp), Arrangement.spacedBy(10.dp)) { Text(title, style = MaterialTheme.typography.titleLarge); content() }

@Composable
private fun Quiet(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
