package app.materialbox.tube.player

import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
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
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import app.materialbox.tube.data.Chapter
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Part
import app.materialbox.tube.data.Segment
import app.materialbox.tube.ui.LocalDarkTheme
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
internal class Doing(val back: () -> Unit, val fullscreen: () -> Unit, val toggle: () -> Unit, val previous: () -> Unit, val next: () -> Unit, val seek: (Long) -> Unit, val open: (Sheet) -> Unit)

@Composable
internal fun Controls(s: PlayState, at: Long, haze: HazeState, /** The smaller player above the page. */ compact: Boolean, hasPrevious: Boolean, subtitlesOn: Boolean, on: Doing) {
    // The same margin left and right (the larger of the two), so the controls stay centred over the picture beside a camera.
    val density = LocalDensity.current; val direction = LocalLayoutDirection.current; val safe = WindowInsets.safeDrawing
    val side = with(density) { maxOf(safe.getLeft(density, direction), safe.getRight(density, direction)).toDp() }
    Box(
        // Shades only the edges: the picture stays clear in the middle.
        Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 0.28f to Color.Transparent, 0.62f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.6f)))
            .then(if (compact) Modifier else Modifier.windowInsetsPadding(safe.only(WindowInsetsSides.Vertical)).padding(horizontal = side)),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = if (compact) 8.dp else 16.dp, vertical = if (compact) 6.dp else 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            GlassButton(haze, if (compact) Icons.Rounded.ExpandMore else Icons.AutoMirrored.Rounded.ArrowBack, if (compact) "Minimise" else "Leave fullscreen", on.back, if (compact) 40.dp else 48.dp)
            // Above the page the title is right below.
            if (compact) Spacer(Modifier.weight(1f)) else Column(Modifier.weight(1f)) {
                Text(s.name(), color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                (s.about?.author ?: s.video?.author)?.let { Text(it, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall, maxLines = 1) }
            }
            Row(Modifier.height(if (compact) 40.dp else 48.dp).glass(haze, CircleShape).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                val size = Modifier.size(if (compact) 36.dp else 44.dp); val icon = Modifier.size(if (compact) 20.dp else 24.dp)
                if (s.offer.audio.size > 1) IconButton({ on.open(Sheet.AUDIO) }, size) { Icon(Icons.Rounded.RecordVoiceOver, "Spoken language", icon, Color.White) }
                if (s.offer.subtitles.isNotEmpty()) IconButton({ on.open(Sheet.SUBTITLES) }, size) { Icon(Icons.Rounded.ClosedCaption, if (subtitlesOn) "Subtitles, on" else "Subtitles", icon, if (subtitlesOn) (if (LocalDarkTheme.current) glowColour() else MaterialTheme.colorScheme.inversePrimary) else Color.White) }
                if (s.speed != 1f) PillText(speedName(s.speed), "Speed") { on.open(Sheet.SPEED) } else IconButton({ on.open(Sheet.SPEED) }, size) { Icon(Icons.Rounded.Speed, "Speed", icon, Color.White) }
                if (s.offer.sizes.isNotEmpty()) PillText((s.offer.showing ?: s.size)?.let(::sizeName) ?: "Auto", "Quality") { on.open(Sheet.QUALITY) }
            }
        }

        if (!s.loading) Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(if (compact) 24.dp else 36.dp), Alignment.CenterVertically) {
            GlassButton(haze, Icons.Rounded.SkipPrevious, "Previous", on.previous, if (compact) 40.dp else 60.dp, if (compact) 22.dp else 32.dp, hasPrevious || at > 5_000)
            GlassButton(haze, if (s.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (s.playing) "Pause" else "Play", on.toggle, if (compact) 56.dp else 84.dp, if (compact) 30.dp else 44.dp)
            GlassButton(haze, Icons.Rounded.SkipNext, "Next", on.next, if (compact) 40.dp else 60.dp, if (compact) 22.dp else 32.dp, s.next != null)
        }

        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = if (compact) 12.dp else 24.dp, vertical = if (compact) 2.dp else 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            if (s.lengthMs > 0) SeekBar(s, at, haze, on.seek, { on.open(Sheet.CHAPTERS) }, Modifier.weight(1f))
            else { Spacer(Modifier.weight(1f)); if (s.live) Text("Live", Modifier.glass(haze, CircleShape).padding(horizontal = 12.dp, vertical = 4.dp), Color.White, style = MaterialTheme.typography.labelLarge) }
            IconButton(on.fullscreen) { Icon(if (compact) Icons.Rounded.Fullscreen else Icons.Rounded.FullscreenExit, if (compact) "Fullscreen" else "Exit fullscreen", tint = Color.White) }
        }
    }
}

@Composable
private fun PillText(text: String, label: String, onClick: () -> Unit) =
    Box(Modifier.clip(CircleShape).clickable(onClickLabel = label, role = Role.Button, onClick = onClick).height(36.dp).padding(horizontal = 10.dp).semantics { contentDescription = "$label, $text" }, Alignment.Center) { Text(text, color = Color.White, style = MaterialTheme.typography.labelLarge) }

internal fun chapterAt(chapters: List<Chapter>, at: Long) = chapters.lastOrNull { it.startMs <= at }

/** A thick glass bar with a solid fill that grows under the finger. Chapters are cut into it, and marked parts are coloured. */
@Composable
private fun SeekBar(s: PlayState, at: Long, haze: HazeState, onSeek: (Long) -> Unit, onChapters: () -> Unit, modifier: Modifier) {
    val length = s.lengthMs; val chapters = s.about?.chapters.orEmpty()
    var drag by remember { mutableFloatStateOf(-1f) }
    val dragging = drag >= 0; val seek by rememberUpdatedState(onSeek)
    val part = if (dragging) drag else (at.toFloat() / length).coerceIn(0f, 1f); val shown = (part * length).toLong()
    val height by animateDpAsState(if (dragging) 16.dp else 10.dp, label = "bar")
    val mark = MaterialTheme.colorScheme.tertiary
    Column(modifier) {
        Box(
            Modifier.fillMaxWidth().height(36.dp)
                .semantics { contentDescription = "Position"; stateDescription = "${clock(shown)} of ${clock(length)}"; progressBarRangeInfo = ProgressBarRangeInfo(part, 0f..1f); setProgress { seek((it.coerceIn(0f, 1f) * length).toLong()); true } }
                .pointerInput(length) {
                    awaitEachGesture {
                        val down = awaitFirstDown(); down.consume()
                        fun to(x: Float) { drag = (x / size.width).coerceIn(0f, 1f) }
                        to(down.position.x)
                        val whole = horizontalDrag(down.id) { to(it.position.x); it.consume() }
                        if (whole) seek((drag * length).toLong())
                        drag = -1f
                    }
                },
            Alignment.Center,
        ) {
            Box(Modifier.fillMaxWidth().height(height).glass(haze, CircleShape).drawBehind {
                drawRect(Color.White.copy(alpha = if (dragging) 1f else 0.92f), size = Size(size.width * part, size.height))
                s.segments.forEach { g -> val x = size.width * g.startMs / length; drawRect(mark, Offset(x, 0f), Size((size.width * g.endMs / length - x).coerceAtLeast(2.dp.toPx()), size.height)) }
                chapters.forEach { if (it.startMs in 1 until length) drawRect(Color.Black.copy(alpha = 0.75f), Offset(size.width * it.startMs / length - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height)) }
            })
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            val style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"); val quiet = Color.White.copy(alpha = 0.85f)
            Text(clock(shown), color = quiet, style = style)
            val here = chapterAt(chapters, shown)
            Box(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                if (here != null) Text("· ${here.title}", Modifier.clip(CircleShape).clickable(onClickLabel = "Chapters", onClick = onChapters).padding(horizontal = 4.dp), quiet, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(clock(length), color = quiet, style = style)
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
