package app.materialbox.tube.ui

import app.materialbox.common.NavBarControlHeight
import app.materialbox.common.NavBarItem
import app.materialbox.common.TabPill
import app.materialbox.common.rememberPowerSave
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.materialbox.tube.data.Subscriptions
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.materials.HazeMaterials
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

/** What the bar takes from the bottom of a page, with its margin. */
internal val NavBarSpace = NavBarControlHeight + 12.dp

internal val Tabs = listOf(NavBarItem("Home", Icons.Outlined.Home, Icons.Rounded.Home), NavBarItem("Shorts", Icons.Outlined.Bolt, Icons.Rounded.Bolt), NavBarItem("Subscriptions", Icons.Outlined.Subscriptions, Icons.Rounded.Subscriptions), NavBarItem("You", Icons.Outlined.AccountCircle, Icons.Rounded.AccountCircle))

internal const val ShortsTab = 1

/** The room at each side of a small player that sits between the [compact][FloatingNavBar] bar's two buttons. */
internal val NavBarCompactInset = 16.dp + NavBarControlHeight + 12.dp

/**
 * MaterialBox's floating bar: a pill with the tabs, and search in a circle of its own. [selected] is the tab, [Tabs]' size
 * for search, or -1. When [compact] the pill shrinks to one button that brings the tabs back, or leads to the [last] tab
 * when none is open.
 */
@Composable
internal fun FloatingNavBar(selected: Int, onSelect: (Int) -> Unit, haze: HazeState, modifier: Modifier = Modifier, compact: Boolean = false, last: Int = 0, onExpand: () -> Unit = {}, shorts: Boolean = true) {
    val shown = remember(shorts) { Tabs.indices.filter { shorts || it != ShortsTab } }
    val p by animateFloatAsState(if (compact) 1f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "compact")
    BoxWithConstraints(modifier.navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
        val pill = maxWidth - NavBarControlHeight - 12.dp
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Box(Modifier.width(pill + (NavBarControlHeight - pill) * p)) {
                if (p < 1f) TabPill(shown.map { Tabs[it] }, shown.indexOf(selected), { onSelect(shown[it]) }, Modifier.frosted(haze), veil(0.18f), MaterialTheme.colorScheme.onSurfaceVariant, Modifier.fillMaxWidth().graphicsLayer { alpha = (1f - p * 2f).coerceIn(0f, 1f) })
                if (p > 0f) {
                    val open = Tabs.getOrNull(selected)
                    BarButton(if (open != null) "Show tabs" else Tabs[last].label, open?.selectedIcon ?: Tabs[last].icon, open != null, haze, Modifier.fillMaxWidth().graphicsLayer { alpha = (p * 2f - 1f).coerceIn(0f, 1f) }) { if (open != null) onExpand() else onSelect(last) }
                }
            }
            BarButton("Search", Icons.Rounded.Search, selected == Tabs.size, haze, Modifier.width(NavBarControlHeight)) { onSelect(Tabs.size) }
        }
    }
}

@Composable
private fun BarButton(label: String, icon: ImageVector, on: Boolean, haze: HazeState, modifier: Modifier, onClick: () -> Unit) {
    val back by animateColorAsState(if (on) veil(0.18f) else Color.Transparent, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "back")
    Box(
        modifier.height(NavBarControlHeight).frosted(haze).padding(6.dp).clip(CircleShape).background(back).clickable(role = Role.Tab, onClick = onClick).semantics { contentDescription = label; selected = on },
        Alignment.Center,
    ) { Icon(icon, null, tint = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant) }
}

/** Glass in the page's colour on Android 16 and later, a see-through surface before that and in Battery Saver. */
@Composable
private fun Modifier.frosted(haze: HazeState): Modifier {
    val tint by animateColorAsState(barTint(LocalPageLight.current), MaterialTheme.motionScheme.slowEffectsSpec(), label = "tint"); val base = clip(CircleShape)
    return (if (Build.VERSION.SDK_INT >= 36 && !rememberPowerSave()) base.hazeBlur(HazeInput.Sources(haze), HazeMaterials.thin(tint)) else base.background(tint.copy(alpha = 0.94f)))
        .border(1.dp, veil(0.16f), CircleShape)
}

/** The colour of what floats over a page. */
@Composable
internal fun barTint(light: PageLight?): Color = light?.tones?.lit ?: glassTint()

