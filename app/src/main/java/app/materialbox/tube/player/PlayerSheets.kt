package app.materialbox.tube.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.materialbox.tube.ui.GlassSheet
import app.materialbox.tube.ui.clock

internal data class Choice(val label: String, val on: Boolean, val about: String? = null, val pick: () -> Unit)

private val SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

@Composable
internal fun PlayerSheet(sheet: Sheet, s: PlayState, at: Long, playing: Playing, onDismiss: () -> Unit) { val (title, choices) = choicesOf(sheet, s, at, playing) ?: return; ChoiceSheet(title, choices, onDismiss) }

/** What there is to choose from, or null for a sheet that isn't a list. */
internal fun choicesOf(sheet: Sheet, s: PlayState, at: Long, playing: Playing): Pair<String, List<Choice>>? =
    when (sheet) {
        Sheet.QUALITY -> "Quality" to listOf(Choice("Auto", s.size == null, "The size in Settings, lower when your connection can't keep up") { playing.size(null) }) + s.offer.sizes.map { Choice(sizeName(it), s.size == it) { playing.size(it) } }
        Sheet.SUBTITLES -> "Subtitles" to listOf(Choice("Off", s.offer.subtitles.none { it.on }) { playing.subtitles(null) }) + s.offer.subtitles.map { Choice(it.label, it.on) { playing.subtitles(it) } }
        Sheet.AUDIO -> "Spoken language" to s.offer.audio.map { Choice(it.label, it.on) { playing.audio(it) } }
        Sheet.SPEED -> "Speed" to SPEEDS.map { Choice(if (it == 1f) "Normal" else speedName(it), s.speed == it, if (s.speed == it && it != 1f && !s.live && s.maker != null) "For all videos by ${s.about?.author ?: "this channel"}" else null) { playing.speed(it) } }
        Sheet.SLEEP -> "Sleep timer" to playing.sleep.value.let { on ->
            listOf(Choice("Off", on == null) { playing.awake() }, Choice("After this video", on != null && on.until == null) { playing.sleepAtEnd() }) + listOf(10, 20, 30, 45, 60, 90).map { n -> Choice("$n minutes", false) { playing.sleepIn(n) } } +
                listOfNotNull(on?.takeIf { it.until != null }?.let { Choice(it.told()!!, true) {} })
        }
        Sheet.SAVE, Sheet.DOWNLOAD, Sheet.MORE, Sheet.ABOUT, Sheet.QUEUE -> null
        Sheet.CHAPTERS -> "Chapters" to s.about?.chapters.orEmpty().let { all -> val here = chapterAt(all, at); all.map { Choice(it.title, it == here, clock(it.startMs)) { playing.seekTo(it.startMs) } } }
    }

@Composable
private fun ChoiceSheet(title: String, choices: List<Choice>, onDismiss: () -> Unit) = GlassSheet(onDismiss) { Choices(title, choices, onDismiss) }

@Composable
internal fun Choices(title: String, choices: List<Choice>, onDone: () -> Unit) = Column {
    Text(title, Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
    val list = rememberLazyListState((choices.indexOfFirst { it.on } - 2).coerceAtLeast(0))
    LazyColumn(Modifier.padding(horizontal = 12.dp).padding(bottom = 16.dp), list) {
        items(choices) { c ->
            Row(
                Modifier.fillMaxWidth().clip(CircleShape).background(if (c.on) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f) else Color.Transparent)
                    .clickable(role = Role.RadioButton) { c.pick(); onDone() }.semantics { selected = c.on }.padding(horizontal = 20.dp, vertical = 14.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                val ink = if (c.on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
                Column(Modifier.weight(1f)) {
                    Text(c.label, color = ink, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    c.about?.let { Text(it, color = ink.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall) }
                }
                if (c.on) Icon(Icons.Rounded.Check, null, tint = ink)
            }
        }
    }
}
