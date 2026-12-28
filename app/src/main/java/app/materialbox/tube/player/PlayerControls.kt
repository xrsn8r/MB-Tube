package app.materialbox.tube.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Part
import app.materialbox.tube.data.Segment
import app.materialbox.tube.ui.LocalPageLight
import app.materialbox.tube.ui.MainButton
import app.materialbox.tube.ui.QuietButton
import app.materialbox.tube.ui.barTint
import app.materialbox.tube.ui.clock
import app.materialbox.tube.ui.glowColour
import app.materialbox.tube.ui.name
import app.materialbox.tube.ui.timeLeft
import app.materialbox.tube.ui.veil
import coil3.compose.AsyncImage
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.materials.HazeMaterials

/** Frosted glass over the picture, tinted so that it reads even where it can't blur. */
@Composable
internal fun Modifier.glass(haze: HazeState, shape: Shape): Modifier = this
    .clip(shape)
    .hazeBlur(HazeInput.Sources(haze), HazeMaterials.ultraThin(Color.Black))
    .border(1.dp, Color.White.copy(alpha = 0.14f), shape)

@Composable
internal fun GlassButton(haze: HazeState, icon: ImageVector, label: String, onClick: () -> Unit, size: Dp = 48.dp, iconSize: Dp = 24.dp, enabled: Boolean = true) =
    Box(Modifier.size(size).graphicsLayer { alpha = if (enabled) 1f else 0.4f }.glass(haze, CircleShape).clickable(enabled, role = Role.Button, onClick = onClick), Alignment.Center) {
        AnimatedContent(icon to label, label = "icon") { (i, l) -> Icon(i, l, Modifier.size(iconSize), Color.White) }
    }

/** What the controls do. */
internal class Doing(val back: () -> Unit, val fullscreen: () -> Unit, val toggle: () -> Unit, val previous: () -> Unit, val next: () -> Unit, val seek: (Long) -> Unit, val open: (Sheet) -> Unit, /** A finger is on the line, or no longer. */ val sliding: (Boolean) -> Unit = {})

/** A plain icon on the picture. */
@Composable
private fun PictureButton(icon: ImageVector, label: String, onClick: () -> Unit, size: Dp, tint: Color = Color.White, enabled: Boolean = true) =
    IconButton(onClick, Modifier.size(size), enabled) { Icon(icon, label, Modifier.size(if (size < 46.dp) 22.dp else 26.dp), tint.copy(alpha = if (enabled) 1f else 0.4f)) }

/**
 * Everything sits at the edges, so nothing covers the middle of the picture: play, what it is and how far it is go together at the bottom.
 * With a finger on the line the rest makes way for pictures of where it will land.
 */
@Composable
internal fun Controls(s: PlayState, at: Long, /** The smaller player above the page. */ compact: Boolean, hasPrevious: Boolean, subtitlesOn: Boolean, on: Doing) {
    // The same margin left and right (the larger of the two), so the controls stay centred over the picture beside a camera.
    val density = LocalDensity.current; val direction = LocalLayoutDirection.current; val safe = WindowInsets.safeDrawing
    val side = with(density) { maxOf(safe.getLeft(density, direction), safe.getRight(density, direction)).toDp() }
    var slid by remember { mutableStateOf<Float?>(null) }; val sliding = slid != null
    DisposableEffect(sliding) { on.sliding(sliding); onDispose { on.sliding(false) } }
    val part = slid ?: if (s.lengthMs > 0) (at.toFloat() / s.lengthMs).coerceIn(0f, 1f) else 0f; val shown = if (sliding) (part * s.lengthMs).toLong() else at
    val rest by animateFloatAsState(if (sliding) 0f else 1f, label = "rest"); val quiet = Modifier.graphicsLayer { alpha = rest }
    val chapters = s.about?.chapters.orEmpty(); val here = chapterAt(chapters, shown)
    val clocks = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"); val button = if (compact) 42.dp else 48.dp
    Box(
        // Shades only the edges: the picture stays clear in the middle.
        Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.5f), 0.28f to Color.Transparent, 0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.82f)))
            .then(if (compact) Modifier else Modifier.windowInsetsPadding(safe.only(WindowInsetsSides.Vertical)).padding(horizontal = side)),
    ) {
        Row(quiet.fillMaxWidth().padding(horizontal = if (compact) 6.dp else 16.dp, vertical = if (compact) 4.dp else 10.dp), verticalAlignment = Alignment.CenterVertically) {
            PictureButton(if (compact) Icons.Rounded.ExpandMore else Icons.AutoMirrored.Rounded.ArrowBack, if (compact) "Minimise" else "Leave fullscreen", on.back, button)
            Spacer(Modifier.weight(1f))
            if (s.offer.audio.size > 1) PictureButton(Icons.Rounded.RecordVoiceOver, "Spoken language", { on.open(Sheet.AUDIO) }, button)
            if (s.offer.subtitles.isNotEmpty()) PictureButton(Icons.Rounded.ClosedCaption, if (subtitlesOn) "Subtitles, on" else "Subtitles", { on.open(Sheet.SUBTITLES) }, button, if (subtitlesOn) colourOnPicture() else Color.White)
            // Above the page it's in the menu below, unless it was changed.
            if (s.speed != 1f) Box(Modifier.clip(CircleShape).clickable(onClickLabel = "Speed", role = Role.Button) { on.open(Sheet.SPEED) }.height(button).padding(horizontal = 10.dp).semantics { contentDescription = "Speed, ${speedName(s.speed)}" }, Alignment.Center) { Text(speedName(s.speed), color = colourOnPicture(), style = MaterialTheme.typography.labelLarge) }
            else if (!compact) PictureButton(Icons.Rounded.Speed, "Speed", { on.open(Sheet.SPEED) }, button)
            if (s.offer.sizes.isNotEmpty()) PictureButton(Icons.Rounded.Tune, "Quality, " + ((s.offer.showing ?: s.size)?.let(::sizeName) ?: "Auto"), { on.open(Sheet.QUALITY) }, button)
        }

        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = if (compact) 12.dp else 28.dp, end = if (compact) 6.dp else 20.dp, bottom = if (compact) 4.dp else 10.dp), Arrangement.spacedBy(if (compact) 12.dp else 20.dp), Alignment.CenterVertically) {
            Box(quiet.size(if (compact) 48.dp else 68.dp).clip(CircleShape).background(Color.White).clickable(role = Role.Button, onClick = on.toggle), Alignment.Center) {
                AnimatedContent(s.playing, label = "play") { Icon(if (it) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (it) "Pause" else "Play", Modifier.size(if (compact) 28.dp else 40.dp), Color.Black) }
            }
            Column(Modifier.weight(1f)) {
                Row(quiet, verticalAlignment = Alignment.CenterVertically) {
                    if (compact) {
                        val time = if (s.lengthMs > 0) "${clock(shown)} / ${clock(s.lengthMs)}" else if (s.live) "Live" else ""
                        Text(time, color = Color.White, style = clocks, maxLines = 1)
                        Box(Modifier.weight(1f)) {
                            if (here != null) Text("\u00b7 ${here.title}", Modifier.clip(CircleShape).clickable(onClickLabel = "Chapters") { on.open(Sheet.CHAPTERS) }.padding(horizontal = 6.dp, vertical = 8.dp), Color.White.copy(alpha = 0.7f), style = clocks, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        Column(Modifier.weight(1f)) {
                            Text(s.name(), color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            (s.about?.author ?: s.video?.author)?.let { Text(it, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                        Spacer(Modifier.width(16.dp))
                        PictureButton(Icons.Rounded.SkipPrevious, "Previous", on.previous, button, enabled = hasPrevious || at > 5_000)
                        PictureButton(Icons.Rounded.SkipNext, "Next", on.next, button, enabled = s.next != null)
                    }
                    PictureButton(if (compact) Icons.Rounded.Fullscreen else Icons.Rounded.FullscreenExit, if (compact) "Fullscreen" else "Exit fullscreen", on.fullscreen, button)
                }
                if (s.lengthMs > 0) Row(Modifier.padding(end = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    if (!compact) Text(clock(shown), color = Color.White, style = clocks)
                    Column(Modifier.weight(1f)) { SeekLine(s, part, sliding, { slid = it }, on.seek, Modifier.fillMaxWidth()) }
                    if (!compact) Text(clock(s.lengthMs), color = Color.White.copy(alpha = 0.75f), style = clocks)
                } else if (s.live && !compact) Text("Live", Modifier.padding(vertical = 8.dp), colourOnPicture(), style = clocks)
                if (!compact && s.lengthMs > 0 && chapters.isNotEmpty()) {
                    // As wide as the line, which has the times beside it.
                    val beside = with(density) { rememberTextMeasurer().let { m -> { t: String -> m.measure(t, clocks).size.width.toDp() + 14.dp } } }
                    ChapterNames(chapters, s.lengthMs, here, on.seek, { on.open(Sheet.CHAPTERS) }, quiet.fillMaxWidth().padding(start = beside(clock(shown)), end = beside(clock(s.lengthMs)) + 8.dp).offset(y = (-6).dp))
                }
            }
        }

        AnimatedVisibility(sliding, Modifier.align(Alignment.BottomCenter).padding(bottom = if (compact) 46.dp else if (chapters.isEmpty()) 62.dp else 84.dp), fadeIn(), fadeOut()) {
            // Keeps the last place while it fades out.
            var last by remember { mutableLongStateOf(shown) }; if (sliding) SideEffect { last = shown }
            val to = if (sliding) shown else last
            PreviewStrip(s.video?.previews, to, s.lengthMs, chapterAt(chapters, to)?.title, !compact, Modifier.fillMaxWidth())
        }
    }
}

/** Leaves a marked part, with an X for those who want to see it. */
@Composable
internal fun SkipButton(segment: Segment?, large: Boolean, haze: HazeState, onSkip: () -> Unit, onKeep: () -> Unit, modifier: Modifier) {
    // Keeps its words while it fades out.
    var label by remember { mutableStateOf("Skip") }
    if (segment != null) label = "Skip " + (Part.of(segment.kind)?.skipped ?: "this part")
    AnimatedVisibility(segment != null, modifier, fadeIn(), fadeOut()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassButton(haze, Icons.Rounded.Close, "Don't skip", onKeep, if (large) 44.dp else 36.dp, 18.dp)
            Row(Modifier.height(if (large) 48.dp else 36.dp).glass(haze, CircleShape).clickable(role = Role.Button, onClick = onSkip).padding(horizontal = if (large) 18.dp else 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Icon(Icons.Rounded.FastForward, null, Modifier.size(20.dp), Color.White); Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** What comes next, once the video is over. */
@Composable
internal fun NextCard(next: Item, countdown: Int, onPlay: () -> Unit, onStay: () -> Unit, modifier: Modifier = Modifier) =
    Surface(modifier, MaterialTheme.shapes.large, barTint(LocalPageLight.current), MaterialTheme.colorScheme.onSurface) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(next.image, null, Modifier.width(112.dp).aspectRatio(16f / 9).clip(MaterialTheme.shapes.medium).background(veil(0.08f)), contentScale = ContentScale.Crop)
                Column(Modifier.weight(1f)) {
                    Text("Up next", style = MaterialTheme.typography.labelMedium, color = glowColour())
                    Text(next.name(), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { MainButton("Play in $countdown", onPlay, Modifier.weight(1f)); QuietButton("Cancel", onStay) }
        }
    }

/** The words and buttons beside the small picture at the bottom of the app, fading in as it shrinks. */
@Composable
internal fun BoxScope.MiniBar(s: PlayState, at: Long, /** 0 above the page, 1 when small. */ progress: Float, videoWidth: Dp, onToggle: () -> Unit, /** Null when there's nothing next. */ onNext: (() -> Unit)?, /** Between the round buttons there's only room for play. */ narrow: Boolean = false, onClose: () -> Unit) = CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
    Row(Modifier.fillMaxSize().semantics { customActions = listOf(CustomAccessibilityAction("Close player") { onClose(); true }) }.padding(start = videoWidth + MiniInset + 12.dp, end = 6.dp).graphicsLayer { alpha = ((progress - 0.5f) * 2f).coerceIn(0f, 1f) }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(bottom = 4.dp)) {
            Text(s.name(), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            listOfNotNull(timeLeft(s.lengthMs - at).takeIf { !s.live && s.lengthMs > 0 }, s.about?.author ?: s.video?.author).joinToString(" \u00b7 ").takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        IconButton(onToggle) { Icon(if (s.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (s.playing) "Pause" else "Play") }
        if (!narrow) { if (onNext != null) IconButton(onNext) { Icon(Icons.Rounded.SkipNext, "Next") } else IconButton(onClose) { Icon(Icons.Rounded.Close, "Close player") } }
    }
    if (s.lengthMs > 0) Box(Modifier.align(Alignment.BottomStart).padding(start = videoWidth + MiniInset + 12.dp, end = 20.dp, bottom = 6.dp).fillMaxWidth().height(3.dp).graphicsLayer { alpha = progress }.background(veil(0.16f), CircleShape)) { Box(Modifier.fillMaxWidth((at.toFloat() / s.lengthMs).coerceIn(0f, 1f)).fillMaxHeight().background(glowColour(), CircleShape)) }
}

internal fun speedName(x: Float) = (if (x % 1f == 0f) x.toInt().toString() else x.toString()) + "×"
