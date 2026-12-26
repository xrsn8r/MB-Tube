package app.materialbox.tube.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import app.materialbox.tube.data.Better
import app.materialbox.tube.data.Community
import app.materialbox.tube.data.Item
import app.materialbox.tube.player.PlayState

/** What to use of DeArrow. */
internal data class Arrow(val from: Community, val titles: Boolean, val pictures: Boolean)
/** Null when it's off. */
internal val LocalArrow = staticCompositionLocalOf<Arrow?> { null }

@Composable
private fun better(id: String?): Better? {
    val arrow = LocalArrow.current; if (arrow == null || id == null) return null
    LaunchedEffect(id) { arrow.from.want(id) }
    return arrow.from.better(id)?.let { Better(it.title.takeIf { arrow.titles }, it.image.takeIf { arrow.pictures }) }
}

/** The video's name, DeArrow's if it has one. */
@Composable internal fun Item.name(): String = (if (short) null else better(video)?.title) ?: title
@Composable internal fun PlayState.name(): String = better(item?.video)?.title ?: about?.title ?: item?.title.orEmpty()
/** DeArrow's picture; null when YouTube's own is the one to show. */
@Composable internal fun Item.betterImage(): String? = if (short) null else better(video)?.image
