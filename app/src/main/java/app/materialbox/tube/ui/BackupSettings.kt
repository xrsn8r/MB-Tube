package app.materialbox.tube.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.materialbox.tube.attempt
import app.materialbox.tube.data.Backup
import app.materialbox.tube.data.Notify
import app.materialbox.tube.data.restore
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun BackupSettings() {
    val container = LocalAppContainer.current; val context = LocalContext.current; val scope = rememberCoroutineScope(); val notifying = rememberNotifying()
    var found by remember { mutableStateOf<Backup?>(null) }; var said by remember { mutableStateOf<String?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> if (uri != null) scope.launch { said = attempt { context.write(uri, Backup.of(container).text()) }.fold({ "Saved" }, { "Couldn't save it there" }) } }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { said = null; found = attempt { context.read(uri) }.fold({ text -> attempt { Backup.read(text) }.getOrElse { said = it.message; null } }, { said = "Couldn't read that file"; null }) }
    }
    BackupBox(found, said, { said = null; save.launch("mb-tube-${LocalDate.now()}.json") }, { open.launch(arrayOf("*/*")) }, { found = null }) { b ->
        found = null; container.restore(b); said = "Restored"
        if (b.choices.notify == Notify.OFF) container.prefs.change { copy(notify = Notify.OFF) } else notifying { container.prefs.change { copy(notify = b.choices.notify) } }
    }
}

private suspend fun Context.write(uri: Uri, text: String) = withContext(Dispatchers.IO) { contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) } }
private suspend fun Context.read(uri: Uri) = withContext(Dispatchers.IO) { contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }

@Composable
internal fun BackupBox(found: Backup?, said: String?, onSave: () -> Unit, onOpen: () -> Unit, onNo: () -> Unit, onRestore: (Backup) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    fun count(n: Int, what: String) = if (n == 0) null else "$n $what${if (n == 1) "" else "s"}"
    @Composable fun quiet(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (found == null) {
        quiet("Your settings, bells, speeds, watch history and the channels you follow without an account, in one file. Your YouTube sign-in and downloads are never in it.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilledTonalButton(onSave) { Text("Save a backup") }; TextButton(onOpen) { Text("Restore") } }
        said?.let { quiet(it) }
    } else {
        Text("Restore this backup?", style = MaterialTheme.typography.titleMedium)
        quiet(listOfNotNull("Settings", count(found.channels.size, "channel"), count(found.bells.on.size, "bell"), count(found.speeds.size, "speed"), count(found.history.size, "watched video")).joinToString(", ") + ". It replaces your settings and adds the rest to what's here.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button({ onRestore(found) }) { Text("Restore") }; TextButton(onNo) { Text("Cancel") } }
    }
}
