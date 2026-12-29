package app.materialbox.tube.ui

import app.materialbox.common.rememberPowerSave
import androidx.compose.foundation.gestures.ScrollableState
import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.materials.HazeMaterials
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/**
 * A page in the colour of the app's light. Its [header] turns to frosted glass once [scroll] has moved something behind it,
 * up to the top of the screen. [content] is told how much room the header takes.
 */
@Composable
internal fun GlassPage(header: @Composable ColumnScope.() -> Unit, scroll: ScrollableState? = null, content: @Composable (top: Dp) -> Unit) {
    val haze = rememberHazeState(); val glass = Build.VERSION.SDK_INT >= 36 && !rememberPowerSave(); val light = LocalPageLight.current
    val under by remember(scroll) { derivedStateOf { scroll?.canScrollBackward == true } }
    val shown by animateFloatAsState(if (under) 1f else 0f, label = "header"); val blurs by remember { derivedStateOf { shown > 0f } }
    val plain = MaterialTheme.colorScheme.background; val tint = light?.tones?.page ?: plain
    SubcomposeLayout(Modifier.fillMaxSize()) { c ->
        val loose = c.copy(minWidth = 0, minHeight = 0)
        val bar = subcompose(0) {
            Box(Modifier.fillMaxWidth()) {
                if (blurs) Box(Modifier.matchParentSize().graphicsLayer { alpha = shown }) {
                    Box(Modifier.matchParentSize().then(if (glass) Modifier.hazeBlur(HazeInput.Sources(haze), HazeMaterials.thin(tint)) else Modifier.background(tint.copy(alpha = 0.96f))))
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(1.dp).background(veil(0.16f)))
                }
                Column(Modifier.fillMaxWidth().statusBarsPadding().padding(bottom = 4.dp), content = header)
            }
        }.single().measure(loose)
        val page = subcompose(1) { Box(Modifier.fillMaxSize().hazeSource(haze).lit(light, plain)) { content(bar.height.toDp()) } }.single().measure(c)
        layout(c.maxWidth, c.maxHeight) { page.place(0, 0); bar.place(0, 0) }
    }
}

/** The room for the header, the nav bar and the small player around a list. */
@Composable
internal fun pagePadding(top: Dp) = PaddingValues(top = top + 6.dp, bottom = bottomPadding().calculateBottomPadding())
