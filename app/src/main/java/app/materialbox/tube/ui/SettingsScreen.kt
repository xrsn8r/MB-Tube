package app.materialbox.tube.ui

import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.Bolt
import android.content.Intent
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.materialbox.tube.BuildConfig
import app.materialbox.tube.core.CoresState
import app.materialbox.tube.data.Choices
import app.materialbox.tube.data.Leaving
import app.materialbox.tube.data.Look
import app.materialbox.tube.data.Notify
import app.materialbox.tube.data.Part
import app.materialbox.tube.data.Skipping
import app.materialbox.tube.player.sizeName
import app.materialbox.tube.update.UpdateState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val container = LocalAppContainer.current; val context = LocalContext.current
    val cores by container.cores.state.collectAsStateWithLifecycle(); val update by container.updates.state.collectAsStateWithLifecycle()
    val choices by container.prefs.choices.collectAsStateWithLifecycle()
    val history by container.history.state.collectAsStateWithLifecycle()
    Settings(choices, container.prefs::change, cores, container.cores.canGoBack, update, onBack, container.cores::check, container.cores::goBack, {
        // A new process, which is what opens the new core.
        context.startActivity(Intent.makeRestartActivityTask(context.packageManager.getLaunchIntentForPackage(context.packageName)!!.component)); Runtime.getRuntime().exit(0)
    }, { container.updates.check() }, container.updates::install, history.size, signedIn = container.accounts.me.collectAsStateWithLifecycle().value != null, backup = { BackupSettings() }) { container.history.change { emptyList() }; container.prefs.forgetPlaces(); container.shorts.forget() }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun Settings(choices: Choices, onChange: (Choices.() -> Choices) -> Unit, c: CoresState, canGoBack: Boolean, update: UpdateState, onBack: () -> Unit, onCheck: () -> Unit, onGoBack: () -> Unit, onRestart: () -> Unit, onCheckApp: () -> Unit, onInstall: (app.materialbox.tube.update.Update) -> Unit, watched: Int = 0, signedIn: Boolean = false, backup: @Composable () -> Unit = {}, onForget: () -> Unit = {}) =
    GlassPage({
        Row(Modifier.padding(top = 12.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }; Text("Settings", style = MaterialTheme.typography.headlineLarge) }
    }) { top -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(pagePadding(top))) {
        Section("Watching", listOf(
            Group("Picture size", Icons.Rounded.HighQuality, "${sizeName(choices.quality)} on Wi-Fi, ${sizeName(choices.mobile)} on mobile data") {
                Ask("Picture size on Wi-Fi") { listOf(480, 720, 1080, 1440, 2160).forEach { Chip(sizeName(it), choices.quality == it) { onChange { copy(quality = it) } } } }
                Ask("Picture size on mobile data") { listOf(240, 360, 480, 720, 1080, 1440, 2160).forEach { Chip(sizeName(it), choices.mobile == it) { onChange { copy(mobile = it) } } } }
                Quiet("Videos open in this size, or the closest one below it. It only goes lower when your connection can't keep up.")
            },
            Group("Playback", Icons.Rounded.PlayCircle, "${choices.leaving.label} when you leave the app") {
                Ask("When you leave the app") { Leaving.entries.forEach { Chip(it.label, choices.leaving == it) { onChange { copy(leaving = it) } } } }
                Switched("Play the next video", "Starts what's up next when a video ends", choices.autoplay) { onChange { copy(autoplay = it) } }
                Switched("Glow", "The picture's colours spread around it. Off in Battery Saver.", choices.glow) { onChange { copy(glow = it) } }
            },
            Group("SponsorBlock", Icons.Rounded.ContentCut, when (choices.skipping) { Skipping.OFF -> "Off"; Skipping.AUTO -> "Skips ${kinds(choices.parts.size)}"; Skipping.BUTTON -> "A button at ${kinds(choices.parts.size)}" }) {
                Quiet("Parts of videos that viewers have marked, such as sponsors.")
                Ask("At a marked part") { Skipping.entries.forEach { Chip(it.label, choices.skipping == it) { onChange { copy(skipping = it) } } } }
                if (choices.skipping != Skipping.OFF) Ask("Which parts") { Part.entries.forEach { Chip(it.label, it in choices.parts) { onChange { copy(parts = if (it in parts) parts - it else parts + it) } } } }
            },
            Group("Titles, pictures and dislikes", Icons.Rounded.AutoFixHigh, listOfNotNull("DeArrow".takeIf { choices.titles || choices.pictures }, "dislikes".takeIf { choices.dislikes }).joinToString(" and ").replaceFirstChar { it.uppercase() }.ifEmpty { "Off" }) {
                Quiet("DeArrow gives clearer titles and pictures that viewers made for videos with clickbait.")
                Switched("Titles", "YouTube's own title stays in the video's details", choices.titles) { onChange { copy(titles = it) } }
                Switched("Pictures", "A moment of the video instead of its thumbnail", choices.pictures) { onChange { copy(pictures = it) } }
                Switched("Dislikes", "An estimate from Return YouTube Dislike, which is told which video you open", choices.dislikes) { onChange { copy(dislikes = it) } }
            },
            Group("Shorts", Icons.Rounded.Bolt, if (choices.shorts) "Shown" else "Hidden") {
                Switched("Show Shorts", "Off hides their tab, and those on Home, in Subscriptions and next to videos. Search and channel pages still have them.", choices.shorts) { onChange { copy(shorts = it) } }
            },
        ))
        Section("Your videos", listOf(
            Group("Notifications", Icons.Rounded.Notifications, if (choices.notify == Notify.OFF) "Off" else "New videos from ${choices.notify.label.replaceFirstChar { it.lowercase() }}") {
                val notifying = rememberNotifying()
                Ask("New videos from") { Notify.entries.forEach { Chip(it.label, choices.notify == it) { if (it == Notify.OFF) onChange { copy(notify = it) } else notifying { onChange { copy(notify = it) } } } } }
                Quiet(when (choices.notify) { Notify.ALL -> "Turn a channel off with the bell on its page."; else -> "Pick a channel with the bell on its page." } + " MB Tube looks about once an hour, and waits while the battery is low.")
            },
            Group("Downloads", Icons.Rounded.Download, if (choices.wifiOnly) "Only on Wi-Fi" else "On any connection") {
                Switched("Only on Wi-Fi", "Downloads wait while you're on mobile data", choices.wifiOnly) { onChange { copy(wifiOnly = it) } }
            },
            Group("Watch history", Icons.Rounded.History, if (watched == 0) "Nothing yet" else "$watched video${if (watched == 1) "" else "s"} on this phone") {
                Quiet(if (signedIn) "Kept on this phone, to carry on where you left off." else "Kept on this phone. For you on Home is made from it.")
                if (signedIn) Switched("Add to your YouTube history", "So YouTube's recommendations follow what you watch here", choices.history) { onChange { copy(history = it) } }
                FilledTonalButton(onForget, enabled = watched > 0) { Text(if (watched > 0) "Clear $watched video${if (watched == 1) "" else "s"}" else "Nothing yet") }
            },
        ))
        Section("App", listOf(
            Group("Appearance", Icons.Rounded.Palette, choices.look.label + if (choices.black && choices.look != Look.LIGHT) ", pure black" else "") {
                Ask("Theme") { Look.entries.forEach { Chip(it.label, choices.look == it) { onChange { copy(look = it) } } } }
                Switched("Pure black", if (choices.look == Look.LIGHT) "Used with the dark theme" else "A real black background whenever it's dark. Saves battery on OLED screens.", choices.black) { onChange { copy(black = it) } }
            },
            Group("YouTube links", Icons.Rounded.Link, "Open them in MB Tube") {
                val context = LocalContext.current
                Quiet("Links from other apps can open here. Android asks you to allow that yourself: turn on \"Open supported links\" and add the addresses. If the YouTube app is installed, turn it off there first. Sharing a link to MB Tube always works.")
                FilledTonalButton({ runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, "package:${context.packageName}".toUri())) } }) { Text("Open Android's settings") }
            },
            Group("Backup", Icons.Rounded.SettingsBackupRestore, "Move to another phone, or keep a copy") { backup() },
            Group("Updates", Icons.Rounded.SystemUpdateAlt, updateLine(update, c), alert = update is UpdateState.Available || update is UpdateState.NeedsPermission || c.next != null) {
                Under("MB Tube ${BuildConfig.VERSION_NAME}")
                when (update) {
                    is UpdateState.Available -> { Text("Version ${update.update.version} is out", style = MaterialTheme.typography.titleMedium); Quiet(update.update.notes); Button({ onInstall(update.update) }) { Text("Update") } }
                    is UpdateState.NeedsPermission -> Quiet("Allow MB Tube to install updates, then come back.")
                    is UpdateState.Downloading -> LinearWavyProgressIndicator({ update.progress }, Modifier.fillMaxWidth())
                    is UpdateState.Installing -> Quiet("Installing…")
                    else -> { FilledTonalButton(onCheckApp, enabled = update !is UpdateState.Checking) { Text("Check for updates") }; if (update is UpdateState.UpToDate) Quiet("You have the newest version") else if (update is UpdateState.Failed) Quiet(update.message) }
                }
                Under("YouTube core")
                Quiet("The part that talks to YouTube, made from SmartTube. It updates by itself, without a new version of the app.")
                c.using?.let { Text("SmartTube from ${it.date}", style = MaterialTheme.typography.titleMedium); Quiet(listOfNotNull("Version ${it.number} (${it.smartTube.take(7)})", if (c.checkedAt > 0) "checked ${DateUtils.getRelativeTimeSpanString(c.checkedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString().lowercase()}" else null).joinToString(" · ")) }
                if (c.progress != null) LinearWavyProgressIndicator({ c.progress }, Modifier.fillMaxWidth())
                if (c.next != null) { Text("Ready: ${c.next}. It's used from the next start."); Button(onRestart) { Text("Restart now") } }
                else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onCheck, enabled = !c.checking) { Text(if (c.checking) "Checking…" else "Check for a new core") }
                    if (canGoBack) TextButton(onGoBack) { Text("Go back") }
                }
                c.message?.let { Quiet(it) }
            },
            Group("Thanks to", Icons.Rounded.Favorite, "The free software behind MB Tube") {
                Quiet("SmartTube by yuliskov, whose core this app runs on, and NewTube by aleixrodriala, which it's based on. Both are free and open source under the MIT licence. Marked parts, titles and pictures come from SponsorBlock and DeArrow by Ajay Ramachandran, and dislikes from returnyoutubedislike.com.")
            },
        ))
    } }

private fun kinds(n: Int) = "$n kind${if (n == 1) "" else "s"} of parts"

private fun updateLine(update: UpdateState, core: CoresState) = when (update) {
    is UpdateState.Available -> "Version ${update.update.version} is out"
    is UpdateState.NeedsPermission -> "Waiting for you to allow it"
    is UpdateState.Downloading, is UpdateState.Installing -> "Updating…"
    else -> if (core.next != null) "A new core is ready" else "MB Tube ${BuildConfig.VERSION_NAME}"
}

private class Group(val title: String, val icon: ImageVector, /** How things stand, without opening it. */ val line: String, val alert: Boolean = false, val content: @Composable ColumnScope.() -> Unit)

@Composable
private fun Section(title: String, groups: List<Group>) {
    Text(title, Modifier.padding(start = Edge + 16.dp, top = 16.dp, bottom = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(3.dp)) {
        groups.forEachIndexed { i, g ->
            val top = if (i == 0) 20.dp else 6.dp; val bottom = if (i == groups.lastIndex) 20.dp else 6.dp
            key(g.title) { Folder(g, RoundedCornerShape(top, top, bottom, bottom)) }
        }
    }
}

/** A row that opens in place, and scrolls up when what's in it doesn't fit below. */
@Composable
private fun Folder(group: Group, shape: Shape) {
    var open by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "arrow")
    val view = remember { BringIntoViewRequester() }; val scope = rememberCoroutineScope(); var size by remember { mutableStateOf(IntSize.Zero) }
    val under = with(LocalDensity.current) { 120.dp.toPx() }
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(view).onSizeChanged { size = it }.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = if (open) "Close" else "Open") {
                open = !open
                // Once it's open. The bar at the bottom covers some of the page.
                if (open) scope.launch { delay(350); view.bringIntoView(Rect(0f, 0f, size.width.toFloat(), size.height + under)) }
            }.heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
        ) {
            Icon(group.icon, null, tint = if (open || group.alert) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.weight(1f)) {
                Text(group.title, style = MaterialTheme.typography.titleMedium)
                Text(group.line, style = MaterialTheme.typography.bodyMedium, color = if (group.alert) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Rounded.ExpandMore, null, Modifier.graphicsLayer { rotationZ = turn }, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp), Arrangement.spacedBy(10.dp), content = group.content)
        }
    }
}

/** A name for some settings within a group. */
@Composable
private fun Under(title: String) = Text(title, Modifier.padding(top = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

@Composable
private fun Quiet(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Ask(title: String, chips: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { Text(title, style = MaterialTheme.typography.titleMedium); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips() } }

@Composable
private fun Chip(label: String, on: Boolean, onClick: () -> Unit) = FilterChip(on, onClick, { Text(label) }, shape = CircleShape)

@Composable
private fun Switched(title: String, about: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).toggleable(on, role = Role.Switch, onValueChange = onChange).padding(vertical = 4.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.titleMedium); Quiet(about) }
    Switch(on, null)
}
