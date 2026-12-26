package app.materialbox.tube.ui

import android.os.Build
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.materials.HazeMaterials
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/**
 * A page whose [header] is frosted glass: what's on the page scrolls on behind it, up to the top of the screen, and
 * it ends in the same thin line as the nav bar's. [content] is told how much room the header takes.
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
                    Modifier.matchParentSize()
                        .then(if (glass) Modifier.hazeBlur(HazeInput.Sources(haze), HazeMaterials.thin(tint)) else Modifier.background(tint.copy(alpha = 0.96f))),
                )
                Column(Modifier.fillMaxWidth().statusBarsPadding().padding(bottom = 4.dp), content = header)
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)))
            }
        }.single().measure(loose)
        val page = subcompose(1) { Box(Modifier.fillMaxSize().hazeSource(haze).background(MaterialTheme.colorScheme.background)) { content(bar.height.toDp()) } }.single().measure(c)
        layout(c.maxWidth, c.maxHeight) { page.place(0, 0); bar.place(0, 0) }
    }
}

/** The room for the header, the nav bar and the small player around a list. */
@Composable
internal fun pagePadding(top: Dp) = PaddingValues(top = top + 10.dp, bottom = bottomPadding().calculateBottomPadding())
