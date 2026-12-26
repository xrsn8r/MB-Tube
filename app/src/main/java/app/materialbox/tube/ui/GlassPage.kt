package app.materialbox.tube.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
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

/** How far the glass reaches below the header while it melts away. */
private val Melt = 14.dp
/** Slowly at both ends, so neither shows as a line. */
private val Ease = Array(9) { val x = it / 8f; x to Color.Black.copy(alpha = 1 - x * x * (3 - 2 * x)) }

/**
 * A page whose [header] is frosted glass: what's on the page scrolls on behind it, up to the top of the screen, and
 * there's no edge where it ends. [content] is told how much room the header takes.
 */
@Composable
internal fun GlassPage(header: @Composable ColumnScope.() -> Unit, content: @Composable (top: Dp) -> Unit) {
    val haze = rememberHazeState(); val glass = Build.VERSION.SDK_INT >= 36 && !rememberPowerSave()
    SubcomposeLayout(Modifier.fillMaxSize()) { c ->
        val loose = c.copy(minWidth = 0, minHeight = 0)
        val bar = subcompose(0) {
            Box(Modifier.fillMaxWidth()) {
                val tint = MaterialTheme.colorScheme.background
                Box(
                    Modifier.matchParentSize().reaching(Melt).melting()
                        .then(if (glass) Modifier.hazeBlur(HazeInput.Sources(haze), HazeMaterials.thin(tint)) else Modifier.background(tint.copy(alpha = 0.96f))),
                )
                Column(Modifier.fillMaxWidth().statusBarsPadding(), content = header)
            }
        }.single().measure(loose)
        val page = subcompose(1) { Box(Modifier.fillMaxSize().hazeSource(haze).background(MaterialTheme.colorScheme.background)) { content(bar.height.toDp()) } }.single().measure(c)
        layout(c.maxWidth, c.maxHeight) { page.place(0, 0); bar.place(0, 0) }
    }
}

private fun Modifier.reaching(more: Dp) = layout { measurable, c ->
    val it = measurable.measure(c.copy(minHeight = c.minHeight + more.roundToPx(), maxHeight = c.maxHeight + more.roundToPx()))
    layout(c.maxWidth, c.maxHeight) { it.place(0, 0) }
}

private fun Modifier.melting() = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    drawRect(Brush.verticalGradient(*Ease, startY = size.height - (Melt * 3).toPx(), endY = size.height), blendMode = BlendMode.DstIn)
}

/** The room for the header, the nav bar and the small player around a list. */
@Composable
internal fun pagePadding(top: Dp) = PaddingValues(top = top + 10.dp, bottom = bottomPadding().calculateBottomPadding())
