package app.materialbox.tube.player

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import app.materialbox.common.attempt
import app.materialbox.tube.data.Chapter
import app.materialbox.tube.data.Previews
import app.materialbox.tube.ui.LocalDarkTheme
import app.materialbox.tube.ui.clock
import app.materialbox.tube.ui.glowColour
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

internal fun chapterAt(chapters: List<Chapter>, at: Long) = chapters.lastOrNull { it.startMs <= at }

/** The video's colour, light enough to be seen on its picture. */
@Composable
internal fun colourOnPicture(): Color = glowColour().let { if (LocalDarkTheme.current) it else lerp(it, Color.White, 0.45f) }

/** Where each chapter is on a line from 0 to 1. What comes before the first one is a piece of its own. */
internal fun pieces(chapters: List<Chapter>, length: Long): List<ClosedFloatingPointRange<Float>> {
    val cuts = (listOf(0L) + chapters.map { it.startMs }.filter { it in 1 until length } + length).distinct().sorted()
    return cuts.zipWithNext { a, b -> a.toFloat() / length..b.toFloat() / length }
}

/**
 * How far the video is, in its own colour. It's cut into its chapters, the one that's playing is thicker, and marked parts are coloured.
 * It grows under the finger, and the video only moves once that lets go.
 */
@Composable
internal fun SeekLine(s: PlayState, /** Where it is, or would go: 0 to 1. */ part: Float, sliding: Boolean, /** Null once the finger is gone. */ onSlide: (Float?) -> Unit, onSeek: (Long) -> Unit, modifier: Modifier) {
    val length = s.lengthMs; val seek by rememberUpdatedState(onSeek); val slide by rememberUpdatedState(onSlide)
    val pieces = remember(s.about?.chapters, length) { pieces(s.about?.chapters.orEmpty(), length) }
    val thick by animateDpAsState(if (sliding) 9.dp else 5.dp, label = "line")
    val colour = colourOnPicture(); val mark = MaterialTheme.colorScheme.tertiary
    Spacer(
        modifier.height(36.dp)
            .semantics { contentDescription = "Position"; stateDescription = "${clock((part * length).toLong())} of ${clock(length)}"; progressBarRangeInfo = ProgressBarRangeInfo(part, 0f..1f); setProgress { seek((it.coerceIn(0f, 1f) * length).toLong()); true } }
            .pointerInput(length) {
                awaitEachGesture {
                    val down = awaitFirstDown(); down.consume(); var to = 0f
                    fun at(x: Float) { to = (x / size.width).coerceIn(0f, 1f); slide(to) }
                    at(down.position.x)
                    try { if (horizontalDrag(down.id) { at(it.position.x); it.consume() }) seek((to * length).toLong()) } finally { slide(null) }
                }
            }
            .drawBehind {
                val gap = if (pieces.size > 1) 3.dp.toPx() else 0f
                pieces.forEachIndexed { i, piece ->
                    val here = pieces.size > 1 && part >= piece.start && (part < piece.endInclusive || i == pieces.lastIndex)
                    val h = thick.toPx() * if (here) 1.7f else 1f; val y = (size.height - h) / 2; val round = CornerRadius(h / 2)
                    val from = piece.start * size.width; val to = (piece.endInclusive * size.width - if (i == pieces.lastIndex) 0f else gap).coerceAtLeast(from + 1f)
                    drawRoundRect(Color.White.copy(alpha = 0.3f), Offset(from, y), Size(to - from, h), round)
                    val done = (part * size.width).coerceAtMost(to) - from
                    if (done > 0) drawRoundRect(colour, Offset(from, y), Size(done, h), round)
                }
                val h = thick.toPx()
                s.segments.forEach { g -> val x = size.width * g.startMs / length; drawRoundRect(mark, Offset(x, (size.height - h) / 2), Size((size.width * g.endMs / length - x).coerceAtLeast(2.dp.toPx()), h), CornerRadius(h / 2)) }
            },
    )
}

/** The chapters' names under their piece of the line. Those that don't fit stay away; [onAll] has them all. */
@Composable
internal fun ChapterNames(chapters: List<Chapter>, length: Long, here: Chapter?, onJump: (Long) -> Unit, onAll: () -> Unit, modifier: Modifier) {
    Layout({
        chapters.forEach { c ->
            Text(
                c.title, Modifier.clip(CircleShape).clickable(onClickLabel = if (c == here) "Chapters" else "Go there") { if (c == here) onAll() else onJump(c.startMs) }.padding(vertical = 7.dp),
                Color.White.copy(alpha = if (c == here) 1f else 0.6f), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }, modifier) { all, room ->
        val width = room.maxWidth; val apart = 10.dp.roundToPx()
        fun x(i: Int) = (chapters.getOrNull(i)?.startMs?.toFloat()?.div(length) ?: 1f).coerceIn(0f, 1f).times(width).toInt()
        // The one that's playing always has its name, also when its piece is short.
        val now = chapters.indexOf(here); val spots = arrayOfNulls<Pair<Placeable, Int>>(all.size)
        var taken = 0..-1
        if (now >= 0) all[now].measure(Constraints(maxWidth = maxOf(width / 2, x(now + 1) - x(now) - apart).coerceAtMost(width))).let { p -> val at = x(now).coerceAtMost(width - p.width); spots[now] = p to at; taken = at - apart..at + p.width + apart }
        all.forEachIndexed { i, m ->
            val space = x(i + 1) - x(i) - apart; if (i == now || space <= 0) return@forEachIndexed
            val wide = m.maxIntrinsicWidth(Constraints.Infinity)
            if (wide <= space && (taken.isEmpty() || x(i) + wide < taken.first || x(i) > taken.last)) spots[i] = m.measure(Constraints(maxWidth = space)) to x(i)
        }
        layout(width, spots.maxOfOrNull { it?.first?.height ?: 0 } ?: 0) { spots.forEach { it?.first?.place(it.second, 0) } }
    }
}

/** Little pictures of the video that roll past while the finger is on the line. The large one in the middle is where it will go on. */
@Composable
internal fun PreviewStrip(previews: Previews?, at: Long, length: Long, chapter: String?, large: Boolean, modifier: Modifier) {
    val sheets = previews?.let { rememberSheets(it, at, length) }
    Column(modifier, Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        Text(listOfNotNull(clock(at), chapter).joinToString(" \u00b7 "), Modifier.padding(horizontal = 24.dp), Color.White, style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum", shadow = Shadow(Color.Black.copy(alpha = 0.7f), blurRadius = 12f)), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (previews == null || previews.width <= 0 || previews.height <= 0) return@Column
        val tall = if (large) 118.dp else 84.dp
        Spacer(Modifier.fillMaxWidth().height(tall).drawBehind {
            val ratio = previews.width.toFloat() / previews.height
            val big = Size(size.height * ratio, size.height); val small = Size(big.width * 0.62f, big.height * 0.62f)
            val pitch = small.width + 8.dp.toPx(); val step = stepOf(previews, length); val here = at.toFloat() / step
            fun picture(ms: Long, middle: Float, of: Size, round: Dp, alpha: Float) {
                val corner = CornerRadius(round.toPx()); val from = Offset(middle - of.width / 2, size.height - of.height)
                val spot = previews.at(ms.coerceAtMost(length - 1)); val sheet = spot?.let { sheets?.get(it.sheet) }
                val x = (spot?.column ?: 0) * previews.width; val y = (spot?.row ?: 0) * previews.height
                clipPath(Path().apply { addRoundRect(RoundRect(Rect(from, of), corner)) }) {
                    drawRect(Color(0xFF26262B).copy(alpha = alpha), from, of)
                    // The last sheet can be shorter than the others.
                    if (sheet != null && x + previews.width <= sheet.width && y + previews.height <= sheet.height)
                        drawImage(sheet, IntOffset(x, y), IntSize(previews.width, previews.height), IntOffset(from.x.roundToInt(), from.y.roundToInt()), IntSize(of.width.roundToInt() + 1, of.height.roundToInt() + 1), alpha)
                }
            }
            val each = (size.width / pitch / 2).toInt() + 1
            for (i in here.toInt() - each..here.toInt() + each + 1) {
                val ms = (i * step).toLong(); val d = i - here
                // They make room for the large one as they come near it.
                if (ms in 0 until length) picture(ms, center.x + d * pitch + (big.width - small.width) / 2 * d.coerceIn(-1f, 1f), small, 12.dp, 0.6f)
            }
            picture(at, center.x, big, 16.dp, 1f)
            val line = 2.5.dp.toPx(); drawRoundRect(Color.White, Offset(center.x - big.width / 2 + line / 2, line / 2), Size(big.width - line, big.height - line), CornerRadius(16.dp.toPx() - line / 2), Stroke(line))
        })
    }
}

/** Time between two pictures of the strip: about forty for the whole video, so they can be told apart as they pass. */
private fun stepOf(p: Previews, length: Long) = maxOf(p.eachMs, length / 40, 1).toFloat()

/** The sheets around [at], fetched as they're needed. The nearest comes first. */
@Composable
private fun rememberSheets(previews: Previews, at: Long, length: Long): Map<String, ImageBitmap> {
    val context = LocalContext.current; val got = remember(previews) { mutableStateMapOf<String, ImageBitmap>() }
    val step = stepOf(previews, length).toLong()
    val wanted = (0..5).flatMap { listOf(at + it * step, at - it * step) }.filter { it in 0..length }.mapNotNull { previews.at(it)?.sheet }.distinct()
    LaunchedEffect(previews, wanted) {
        for (url in wanted) if (url !in got) {
            val image = attempt { SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(url).size(coil3.size.Size.ORIGINAL).allowHardware(false).build()).image?.toBitmap()?.asImageBitmap() }.getOrNull() ?: continue
            if (got.size >= 16) got.keys.firstOrNull { it !in wanted }?.let(got::remove)
            got[url] = image
        }
    }
    return got
}
