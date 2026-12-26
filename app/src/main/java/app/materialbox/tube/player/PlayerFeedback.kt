@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package app.materialbox.tube.player

import dev.chrisbanes.haze.HazeState
import androidx.compose.runtime.remember
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Row
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.height
import android.media.AudioManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.materialbox.tube.ui.clock
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class GestureFeedback(val icon: ImageVector?, val text: String, val level: Float?)

/** Per-gesture scratch values shared by the gesture zones. */
internal class DragHolder {
    var seekBase = 0L
    var seekTarget = 0L
    var down = false
    var levelStarted = false
    var startBrightness = 0.5f
    var startVolume = 0

    /** Scrub preview: a full-width swipe moves 90 seconds. */
    fun seekFeedback(playing: Playing, fraction: Float): GestureFeedback {
        val delta = (fraction * 90_000).toLong()
        val end = playing.state.value.lengthMs.takeIf { it > 0 } ?: Long.MAX_VALUE
        seekTarget = (seekBase + delta).coerceIn(0, end)
        val sign = if (delta >= 0) "+" else "−"
        return GestureFeedback(null, "$sign${abs(delta) / 1000} s  ·  ${clock(seekTarget)}", null)
    }
}

/**
 * Vertical swipes in a fullscreen side zone: brightness (left) or volume (right). Horizontal drags
 * here do nothing, and drags starting at the top or bottom edge are left to the system.
 */
@Composable
internal fun Modifier.levelDrag(
    activity: ComponentActivity,
    audio: AudioManager,
    brightness: Boolean,
    holder: DragHolder,
    topEdgePx: Float,
    allowed: () -> Boolean,
    onFeedback: (GestureFeedback?) -> Unit,
): Modifier {
    val maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    return axisLockedDrag(
        key = brightness,
        accept = { start, axis, _ -> allowed() && axis == DragAxis.VERTICAL && start.y >= topEdgePx },
        onDrag = { _, _, total ->
            if (!holder.levelStarted) {
                holder.levelStarted = true
                holder.startBrightness = activity.window.attributes.screenBrightness.takeIf { it >= 0 } ?: 0.5f
                holder.startVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            }
            val travel = activity.window.decorView.height * 0.7f
            if (brightness) {
                val value = (holder.startBrightness - total.y / travel).coerceIn(0.01f, 1f)
                activity.window.attributes = activity.window.attributes.apply { screenBrightness = value }
                onFeedback(GestureFeedback(Icons.Rounded.BrightnessMedium, "${(value * 100).roundToInt()}%", value))
            } else {
                val value = (holder.startVolume - total.y / travel * maxVolume).roundToInt().coerceIn(0, maxVolume)
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)
                val level = value.toFloat() / maxVolume
                onFeedback(GestureFeedback(Icons.AutoMirrored.Rounded.VolumeUp, "${(level * 100).roundToInt()}%", level))
            }
        },
        onEnd = { _, _, _ -> holder.levelStarted = false; onFeedback(null) },
        onCancel = { holder.levelStarted = false; onFeedback(null) },
    )
}

@Composable
internal fun FeedbackBubble(feedback: GestureFeedback, modifier: Modifier = Modifier) {
    Column(
        modifier
            .background(Color.Black.copy(alpha = 0.65f), MaterialTheme.shapes.large)
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        feedback.icon?.let { Icon(it, null, tint = Color.White, modifier = Modifier.size(32.dp)) }
        Text(feedback.text, color = Color.White, style = MaterialTheme.typography.titleLarge)
        feedback.level?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.width(160.dp)) }
    }
}

/** A few words on glass at the top of the picture, for as long as there's a [text]. */
@Composable
internal fun Pill(text: String?, fast: Boolean, haze: HazeState, modifier: Modifier = Modifier) {
    // What it said stays while it fades.
    val last = remember { arrayOf("" to false) }; if (text != null) last[0] = text to fast
    AnimatedVisibility(text != null, modifier, fadeIn() + scaleIn(initialScale = 0.85f), fadeOut() + scaleOut(targetScale = 0.85f)) {
        val (words, forward) = last[0]
        Row(Modifier.glass(haze, CircleShape).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            if (forward) Icon(Icons.Rounded.FastForward, null, Modifier.size(18.dp), Color.White)
            Text(words, color = Color.White, style = MaterialTheme.typography.labelLarge)
        }
    }
}
