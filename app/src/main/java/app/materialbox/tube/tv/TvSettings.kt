package app.materialbox.tube.tv

import androidx.compose.ui.state.ToggleableState
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.materialbox.tube.BuildConfig
import app.materialbox.tube.data.Part
import app.materialbox.tube.data.Skipping
import app.materialbox.tube.data.YouTube
import app.materialbox.tube.player.Picture
import app.materialbox.tube.player.sizeName
import app.materialbox.tube.ui.LocalAppContainer
import app.materialbox.tube.ui.SyncSettings
import app.materialbox.tube.ui.You
import app.materialbox.tube.update.Update
import app.materialbox.tube.update.UpdateState

private enum class Kind(val title: String, val icon: ImageVector) {
    PICTURE("Picture size", Icons.Rounded.HighQuality), PLAYBACK("Playback", Icons.Rounded.PlayCircle), SPONSORS("SponsorBlock", Icons.Rounded.ContentCut), TITLES("Titles and pictures", Icons.Rounded.AutoFixHigh),
    APPEARANCE("Appearance", Icons.Rounded.Palette), SYNC("Sync", Icons.Rounded.Sync), HISTORY("Watch history", Icons.Rounded.History), UPDATES("Updates", Icons.Rounded.SystemUpdateAlt)
}

/** Kinds on the left; moving onto one shows its settings on the right. */
@Composable
internal fun TvSettings() {
    val container = LocalAppContainer.current; val prefs = container.prefs; val c by prefs.choices.collectAsStateWithLifecycle()
    var kind by rememberSaveable { mutableStateOf(Kind.PICTURE) }; val kinds = remember { Kind.entries.associateWith { FocusRequester() } }; val page = remember { FocusRequester() }
    Row(Modifier.fillMaxSize().padding(start = TvSide, end = TvSide, top = TvTop)) {
        // From the side bar the remote comes to the open kind, not to the one beside it.
        Column(Modifier.width(280.dp).fillMaxHeight().focusRestorer(kinds.getValue(kind)).focusGroup().verticalScroll(rememberScrollState()).padding(bottom = 24.dp), Arrangement.spacedBy(4.dp)) {
            Text("Settings", Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.headlineMedium)
            Kind.entries.forEach { k ->
                var focused by remember { mutableStateOf(false) }; val ink = if (focused) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface
                Row(
                    Modifier.fillMaxWidth().focusRequester(kinds.getValue(k)).semantics { selected = k == kind }.tvFocus(MaterialTheme.shapes.large, 1.02f, onFocus = { focused = it; if (it) kind = k }) { runCatching { page.requestFocus() } }
                        .background(if (focused) MaterialTheme.colorScheme.onSurface else Color.White.copy(alpha = if (k == kind) 0.16f else 0f)).padding(horizontal = 16.dp, vertical = 12.dp),
                    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
                ) { Icon(k.icon, null, Modifier.size(22.dp), ink); Text(k.title, color = ink, style = MaterialTheme.typography.titleSmall) }
            }
        }
        // The phone's own controls, on the Sync page, show focus with a ripple that can't be seen across a room.
        val bold = RippleConfiguration(MaterialTheme.colorScheme.primary, RippleAlpha(draggedAlpha = 0.16f, focusedAlpha = 0.45f, hoveredAlpha = 0.12f, pressedAlpha = 0.24f))
        CompositionLocalProvider(LocalRippleConfiguration provides bold) { key(kind) {
            Column(Modifier.weight(1f).padding(start = 32.dp).fillMaxHeight().focusRequester(page).focusGroup().verticalScroll(rememberScrollState()).padding(start = 4.dp, end = 4.dp, bottom = 40.dp), Arrangement.spacedBy(8.dp)) {
                Text(kind.title, style = MaterialTheme.typography.headlineSmall)
                when (kind) {
                    Kind.PICTURE -> { Soft("Videos open in this size, or the closest one below it. It only goes lower when your connection can't keep up."); listOf(480, 720, 1080, 1440, 2160).forEach { n -> TvChoice(sizeName(n), null, c.quality == n) { prefs.change { copy(quality = n) } } } }
                    Kind.PLAYBACK -> Turned("Play the next video", "Starts what's up next when a video ends", c.autoplay) { prefs.change { copy(autoplay = it) } }
                    Kind.SPONSORS -> {
                        Soft("Parts of videos that viewers have marked, such as sponsors.")
                        Skipping.entries.forEach { k -> TvChoice(k.label, null, c.skipping == k) { prefs.change { copy(skipping = k) } } }
                        if (c.skipping != Skipping.OFF) { Text("Which parts", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium); Part.entries.forEach { p -> Turned(p.label, null, p in c.parts) { on -> prefs.change { copy(parts = if (on) parts + p else parts - p) } } } }
                    }
                    Kind.TITLES -> {
                        Soft("DeArrow gives clearer titles and pictures that viewers made for videos with clickbait.")
                        Turned("Titles", null, c.titles) { prefs.change { copy(titles = it) } }
                        Turned("Pictures", "A moment of the video instead of its thumbnail", c.pictures) { prefs.change { copy(pictures = it) } }
                        Turned("Shorts", "Shows them among other videos", c.shorts) { prefs.change { copy(shorts = it) } }
                    }
                    Kind.APPEARANCE -> Turned("Pure black", "A real black background, for OLED TVs", c.black) { prefs.change { copy(black = it) } }
                    Kind.SYNC -> SyncSettings()
                    Kind.HISTORY -> {
                        val history by container.history.state.collectAsStateWithLifecycle(); val me by container.accounts.me.collectAsStateWithLifecycle(); var sure by remember { mutableStateOf(false) }
                        Soft("${history.size} video${if (history.size == 1) "" else "s"} here. If you sync, clearing them clears them on your other devices too.")
                        if (me != null) Turned("Add to your YouTube history", "So YouTube's recommendations follow what you watch here", c.history) { prefs.change { copy(history = it) } }
                        if (history.isNotEmpty()) TvButton(if (sure) "Press again to clear" else "Clear history", modifier = Modifier.padding(top = 8.dp)) { if (sure) { container.history.change { emptyList() }; prefs.forgetPlaces() }; sure = !sure }
                    }
                    Kind.UPDATES -> Updates()
                }
            }
        } }
    }
}

@Composable private fun Soft(text: String) = Text(text, Modifier.padding(bottom = 4.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)

/** Something that's on or off. */
@Composable
private fun Turned(name: String, about: String?, on: Boolean, onChange: (Boolean) -> Unit) {
    var focused by remember { mutableStateOf(false) }; val ink = if (focused) Color.Black else Color.White
    Row(
        Modifier.fillMaxWidth().semantics { toggleableState = ToggleableState(on) }.tvFocus(MaterialTheme.shapes.large, 1.02f, onFocus = { focused = it }) { onChange(!on) }.background(Color.White.copy(alpha = if (focused) 1f else 0.08f)).padding(horizontal = 18.dp, vertical = 11.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) { Text(name, color = ink, style = MaterialTheme.typography.titleSmall); about?.let { Text(it, color = ink.copy(alpha = 0.72f), style = MaterialTheme.typography.bodySmall) } }
        Text(if (on) "On" else "Off", color = ink.copy(alpha = if (on) 1f else 0.6f), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun Updates() {
    val context = LocalContext.current
    val container = LocalAppContainer.current; val app by container.updates.state.collectAsStateWithLifecycle(); val core by container.cores.state.collectAsStateWithLifecycle()
    Soft("MB Tube ${BuildConfig.VERSION_NAME}")
    // One button that only changes what it says, so the remote stays on it.
    val update = (app as? UpdateState.Available)?.update
    TvButton(when (val a = app) { is UpdateState.Available -> "Update to ${a.update.version}"; is UpdateState.Checking -> "Checking\u2026"; is UpdateState.Downloading -> "Downloading ${(a.progress * 100).toInt()}%"; is UpdateState.Installing -> "Installing\u2026"; else -> "Check for updates" }, main = update != null) {
        if (update != null) container.updates.install(update) else container.updates.check()
    }
    when (val a = app) { is UpdateState.UpToDate -> Soft("You have the newest version"); is UpdateState.Failed -> Soft(a.message); is UpdateState.NeedsPermission -> Soft("Allow MB Tube to install updates, then come back."); is UpdateState.Available -> Soft(a.update.notes); else -> Unit }
    Text("YouTube core", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium)
    Soft("The part that talks to YouTube, made from SmartTube. It updates by itself, without a new version of the app.")
    core.using?.let { Soft("SmartTube from ${it.date}, version ${it.number}") }
    TvButton(if (core.next != null) "Restart to use ${core.next}" else if (core.checking) "Checking\u2026" else "Check for a new core") { if (core.next != null) context.startOver(TvActivity::class.java) else if (!core.checking) container.cores.check() }
    core.message?.let { Soft(it) }
}
