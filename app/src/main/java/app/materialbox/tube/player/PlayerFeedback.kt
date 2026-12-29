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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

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
