package app.materialbox.tube.ui

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.materials.HazeMaterials
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

internal data class NavBarItem(val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

internal val NavBarControlHeight = 64.dp
/** What the bar takes from the bottom of a page, with its margin. */
internal val NavBarSpace = NavBarControlHeight + 12.dp

internal val Tabs = listOf(NavBarItem("Home", Icons.Outlined.Home, Icons.Rounded.Home), NavBarItem("Subscriptions", Icons.Outlined.Subscriptions, Icons.Rounded.Subscriptions), NavBarItem("You", Icons.Outlined.AccountCircle, Icons.Rounded.AccountCircle))

/** MaterialBox's floating bar: a pill with the tabs, and search in a circle of its own. [selected] is the tab, [Tabs]' size for search, or -1. */
@Composable
internal fun FloatingNavBar(selected: Int, onSelect: (Int) -> Unit, haze: HazeState, modifier: Modifier = Modifier) =
    Row(modifier.navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        SwipeablePill(Tabs, if (selected < Tabs.size) selected else -1, onSelect, haze, Modifier.weight(1f))
        val searching = selected == Tabs.size
        val back by animateColorAsState(if (searching) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "search")
        Box(
            Modifier.size(NavBarControlHeight).frosted(haze).padding(6.dp).clip(CircleShape).background(back).clickable(role = Role.Tab) { onSelect(Tabs.size) }.semantics { contentDescription = "Search"; this.selected = searching },
            Alignment.Center,
        ) { Icon(Icons.Rounded.Search, null, tint = if (searching) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant) }
    }

/** Glass on Android 16 and later, a see-through surface before that and in Battery Saver. */
@Composable
private fun Modifier.frosted(haze: HazeState): Modifier {
    val tint = MaterialTheme.colorScheme.surfaceContainerHigh; val base = clip(CircleShape)
    return (if (Build.VERSION.SDK_INT >= 36 && !rememberPowerSave()) base.hazeBlur(HazeInput.Sources(haze), HazeMaterials.thin(tint)) else base.background(tint.copy(alpha = 0.94f)))
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), CircleShape)
}

/**
 * The tab pill. One highlight slides between tabs. Dragging along the pill makes the highlight
 * follow the finger continuously (with a tick at each tab); on release it snaps to the nearest
 * tab and opens it. Taps work as usual.
 */
@Composable
private fun SwipeablePill(
    items: List<NavBarItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    haze: HazeState,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val count = items.size
    // The gesture handler outlives recompositions, so it must read the latest values.
    val currentSelected by rememberUpdatedState(selectedIndex)
    val currentOnSelect by rememberUpdatedState(onSelect)

    var dragging by remember { mutableStateOf(false) }
    var hoverIndex by remember { mutableIntStateOf(selectedIndex) }
    val indicatorX = remember { Animatable(0f) }
    var tabWidthPx by remember { mutableFloatStateOf(0f) }
    val spatial = MaterialTheme.motionScheme.fastSpatialSpec<Float>()

    // Follow the selected tab when not dragging (tab changes, first layout).
    LaunchedEffect(selectedIndex, tabWidthPx) {
        if (!dragging && tabWidthPx > 0f && selectedIndex >= 0) {
            hoverIndex = selectedIndex
            if (indicatorX.value == 0f && selectedIndex > 0) indicatorX.snapTo(selectedIndex * tabWidthPx)
            else indicatorX.animateTo(selectedIndex * tabWidthPx, spatial)
        }
    }

    val shown = if (dragging) hoverIndex else selectedIndex
    val indicatorAlpha by animateFloatAsState(if (shown >= 0) 1f else 0f, label = "indicatorAlpha")

    BoxWithConstraints(
        modifier
            .height(NavBarControlHeight)
            .frosted(haze)
            .padding(6.dp)
            .pointerInput(count) {
                val tabW = size.width.toFloat() / count
                fun indexAt(x: Float) = (x / tabW).toInt().coerceIn(0, count - 1)
                fun follow(x: Float) {
                    val i = indexAt(x)
                    if (i != hoverIndex) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    hoverIndex = i
                    scope.launch { indicatorX.snapTo((x - tabW / 2).coerceIn(0f, tabW * (count - 1))) }
                }
                fun release() {
                    dragging = false
                    val target = hoverIndex
                    scope.launch { indicatorX.animateTo(target * tabW, spatial) }
                    if (target != currentSelected) currentOnSelect(target)
                }
                detectHorizontalDragGestures(
                    onDragStart = { dragging = true; follow(it.x) },
                    onDragEnd = { release() },
                    onDragCancel = { release() },
                ) { change, _ ->
                    change.consume()
                    follow(change.position.x)
                }
            },
    ) {
        val tabWidth = maxWidth / count
        val density = LocalDensity.current
        SideEffect { tabWidthPx = with(density) { tabWidth.toPx() } }
        Box(
            Modifier
                .offset { IntOffset(indicatorX.value.roundToInt(), 0) }
                .width(tabWidth)
                .fillMaxHeight()
                .graphicsLayer { alpha = indicatorAlpha }
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer)
        )
        Row(Modifier.fillMaxSize()) {
            items.forEachIndexed { index, item ->
                val active = index == shown
                val tint by animateColorAsState(
                    if (active) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    MaterialTheme.motionScheme.fastEffectsSpec(),
                    label = "tint",
                )
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .clickable(role = Role.Tab) { onSelect(index) }
                        .semantics { contentDescription = item.label; this.selected = index == selectedIndex },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(if (active) item.selectedIcon else item.icon, contentDescription = null, tint = tint)
                }
            }
        }
    }
}
