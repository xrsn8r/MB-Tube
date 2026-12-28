@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package app.materialbox.tube.player

import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.ceil
import kotlin.math.abs
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.State
import androidx.compose.foundation.layout.Spacer
import android.os.SystemClock
import android.graphics.Bitmap
import android.os.Build
import android.view.LayoutInflater
import android.view.TextureView
import android.view.View
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.materialbox.tube.R
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** The picture and its subtitles. [drawn] by the app where the glow takes colours from it or glass blurs it (glass draws stray lines over video it can't read), otherwise in the way that costs the least. */
@Composable
internal fun Picture(player: Player?, drawn: Boolean, onTexture: (TextureView?) -> Unit) = key(drawn) {
    AndroidView(
        factory = { ctx ->
            val view = if (drawn) LayoutInflater.from(ctx).inflate(R.layout.player_texture, null) as PlayerView
            else PlayerView(ctx).apply { useController = false; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT }
            view.subtitleView?.run { setUserDefaultStyle(); setUserDefaultTextSize() }
            onTexture(view.videoSurfaceView as? TextureView)
            view
        },
        update = { it.player = player },
        onRelease = { it.player = null; onTexture(null) },
        modifier = Modifier.fillMaxSize(),
    )
}

/** The picture's colours, softened, and [far] softer still: for a page of text, where shapes would show. */
internal class Glow(val near: ImageBitmap, val far: ImageBitmap)

/** Soft, heavily blurred copy of the current frame behind the video. Already blurred by [rememberAmbientGlow]. */
@Composable
internal fun AmbientGlow(frame: State<Glow?>, visible: Float = 1f) = Spacer(
    // It changes many times a second, so it's only read while drawing: nothing is rebuilt for it.
    Modifier.fillMaxSize().drawBehind {
        val glow = frame.value?.near ?: return@drawBehind
        drawImage(glow, dstSize = IntSize(ceil(size.width).toInt(), ceil(size.height).toInt()), alpha = 0.6f * visible, filterQuality = FilterQuality.High)
    },
)

/**
 * The glow around the watch view's player: into the status bar above it and over the top of the page
 * below, fading out. Weaker than in fullscreen (and more so on a light page), as text sits on it.
 */
@Composable
internal fun WatchGlow(frame: State<Glow?>, playerBottom: Dp, visible: Float, modifier: Modifier = Modifier) {
    if (visible <= 0f) return
    val strength = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) 0.42f else 0.3f
    val reach = 320.dp
    Spacer(
        modifier
            .fillMaxWidth()
            .height(playerBottom + reach)
            .graphicsLayer { alpha = strength * visible; compositingStrategy = CompositingStrategy.Offscreen }
            .drawBehind {
                val glow = frame.value?.far ?: return@drawBehind
                drawImage(glow, dstSize = IntSize(ceil(size.width).toInt(), ceil(size.height).toInt()), filterQuality = FilterQuality.High)
                val from = playerBottom.toPx()
                // Eased, so there's no visible line where it ends.
                drawRect(
                    Brush.verticalGradient(
                        0f to Color.Black, 0.25f to Color.Black.copy(alpha = 0.75f), 0.6f to Color.Black.copy(alpha = 0.25f), 1f to Color.Transparent,
                        startY = from, endY = size.height,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            },
    )
}

/**
 * Smooths the glow over time: the running image moves 2% of the way per 100 ms (however often it's
 * sampled), so a scene change drifts in over about 5 seconds, like YouTube's ambient mode. Colours
 * drift instead of jumping, and a lone black snapshot (taken while a frame was being swapped) is
 * ignored. A real cut to black is accepted once it persists.
 */
internal class GlowBlender(private val weight: Float = 0.02f) {
    private var acc: FloatArray? = null
    private var w = 0
    private var h = 0
    private var darkStreak = 0

    /** Whether the glow has reached the colours of the last frame. */
    var settled = false
        private set

    fun add(frame: Bitmap, elapsedMs: Long = 100): Bitmap? {
        val fw = frame.width
        val fh = frame.height
        val px = IntArray(fw * fh)
        frame.getPixels(px, 0, fw, 0, 0, fw, fh)
        val current = acc
        // Start from the first real picture, not the black frame shown before playback begins.
        if (current == null || fw != w || fh != h || (lumaOf(current) < BLACK && luma(px) >= BLACK)) {
            darkStreak = 0
            w = fw; h = fh
            acc = FloatArray(px.size * 3).also { a -> px.forEachIndexed { i, c -> a.set(i, c) } }
            settled = true
            return render()
        }
        if (luma(px) < 0.02f * lumaOf(current)) {
            // Suddenly almost black: wait about half a second to see if it's a real fade.
            darkStreak += elapsedMs.toInt()
            settled = false
            if (darkStreak < DARK_MS_TO_ACCEPT) return null
        } else darkStreak = 0
        val step = if (elapsedMs == 100L) weight
            else 1f - Math.pow((1f - weight).toDouble(), elapsedMs.coerceIn(1, 2_000) / 100.0).toFloat()
        var far = 0f
        for (i in px.indices) {
            for (k in 0..2) {
                val j = i * 3 + k
                val away = ((px[i] shr (16 - 8 * k)) and 0xFF) - current[j]
                current[j] += away * step
                far = maxOf(far, abs(away))
            }
        }
        settled = far < 0.5f
        return render()
    }

    private fun FloatArray.set(i: Int, c: Int) {
        this[i * 3] = ((c shr 16) and 0xFF).toFloat()
        this[i * 3 + 1] = ((c shr 8) and 0xFF).toFloat()
        this[i * 3 + 2] = (c and 0xFF).toFloat()
    }

    private fun render(): Bitmap {
        val a = acc!!
        val out = IntArray(w * h) { i ->
            val j = i * 3
            (0xFF shl 24) or (a[j].roundToInt().coerceIn(0, 255) shl 16) or (a[j + 1].roundToInt().coerceIn(0, 255) shl 8) or a[j + 2].roundToInt().coerceIn(0, 255)
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun luma(px: IntArray): Float =
        px.sumOf { ((it shr 16) and 0xFF) + ((it shr 8) and 0xFF) + (it and 0xFF) }.toFloat() / px.size

    private fun lumaOf(a: FloatArray): Float = a.sum() / (a.size / 3)

    private companion object {
        const val DARK_MS_TO_ACCEPT = 500
        /** Average channel sum below which a frame counts as black (out of 765). */
        const val BLACK = 6f
    }
}

/** Blurs the tiny glow image itself, which is far cheaper than blurring it across the whole screen. */
private fun softened(glow: Bitmap, radius: Int = 2): Bitmap {
    val px = IntArray(glow.width * glow.height)
    glow.getPixels(px, 0, glow.width, 0, 0, glow.width, glow.height)
    return Bitmap.createBitmap(blur(px, glow.width, glow.height, radius), glow.width, glow.height, Bitmap.Config.ARGB_8888)
}

/** A tiny snapshot of the picture (the view is sized to the video, so it's all picture). */
internal fun sampleFrame(view: TextureView): Bitmap? {
    if (!view.isAvailable || view.width <= 0 || view.height <= 0) return null
    val w = 48
    val h = (w * view.height / view.width.toFloat()).roundToInt().coerceAtLeast(1)
    return view.getBitmap(w, h)
}

/**
 * Ambient mode: samples the picture a few times a second, and lets the glow for the black bars glide
 * towards that in between. Moving only with each sample showed as stutter.
 */
@Composable
internal fun rememberAmbientGlow(playing: Playing, view: TextureView?, active: Boolean): State<Glow?> {
    val glow = remember { mutableStateOf<Glow?>(null) }
    val blender = remember(playing) { GlowBlender() }
    LaunchedEffect(view, playing, active) {
        if (view == null || !active) return@LaunchedEffect
        var last = SystemClock.elapsedRealtime()
        var sampled = 0L
        var frame: Bitmap? = null
        while (true) {
            val now = SystemClock.elapsedRealtime()
            // Each sample is a GPU read-back, so there are only a few of them.
            if (frame == null || now - sampled >= if (playing.state.value.playing) SAMPLE_MS else PAUSED_SAMPLE_MS) {
                sampleFrame(view)?.let { frame = it }
                sampled = now
            }
            frame?.let { f ->
                withContext(Dispatchers.Default) { blender.add(f, elapsedMs = (now - last).coerceAtMost(LONGEST_STEP_MS))?.let(::softened)?.let { Glow(it.asImageBitmap(), softened(it, radius = 7).asImageBitmap()) } }?.let { glow.value = it }
            }
            last = now
            if (playing.state.value.playing || frame != null && !blender.settled) delay(GLIDE_MS)
            // Nothing moves until the video goes on, or jumps to another place.
            else withTimeoutOrNull(PAUSED_SAMPLE_MS) { playing.state.first { it.playing } }
        }
    }
    return glow
}
private const val SAMPLE_MS = 250L
private const val PAUSED_SAMPLE_MS = 2_000L
/** About as often as the video itself draws. */
private const val GLIDE_MS = 40L
/** After a pause it goes on gliding, rather than catching up at once. */
private const val LONGEST_STEP_MS = 100L

/** While [active], keeps the content laid out at [width] x [height] and scales it to fit the space. */
@Composable
internal fun Modifier.scaledInsteadOfResized(active: Boolean, width: Dp, height: Dp): Modifier {
    val density = LocalDensity.current
    val frozenW = with(density) { width.roundToPx() }
    val frozenH = with(density) { height.roundToPx() }
    return layout { measurable, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        if (!active || frozenW <= 0 || frozenH <= 0) {
            val placeable = measurable.measure(Constraints.fixed(w, h))
            layout(w, h) { placeable.place(0, 0) }
        } else {
            val placeable = measurable.measure(Constraints.fixed(frozenW, frozenH))
            val scale = minOf(w.toFloat() / frozenW, h.toFloat() / frozenH)
            layout(w, h) {
                placeable.placeWithLayer(((w - frozenW * scale) / 2f).toInt(), ((h - frozenH * scale) / 2f).toInt()) {
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = scale
                    scaleY = scale
                }
            }
        }
    }
}

/**
 * Lets the screen slow to the video's own frame rate instead of refreshing at up to 120 Hz.
 * Touching the screen still brings the full rate back.
 */
@Composable
internal fun MatchFrameRate(player: ExoPlayer?, view: TextureView?, playing: Boolean) = LaunchedEffect(player, view, playing) {
    if (view == null || Build.VERSION.SDK_INT < 35) return@LaunchedEffect
    view.requestedFrameRate = player?.videoFormat?.frameRate?.takeIf { playing && it in 10f..120f } ?: View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
}

/** Pure: three box blurs each way, which is close to a gaussian. Edges repeat. Alpha is dropped. */
internal fun blur(pixels: IntArray, w: Int, h: Int, radius: Int): IntArray {
    var a = pixels
    repeat(3) { a = pass(pass(a, w, h, radius, 1, w), h, w, radius, w, 1) }
    return a
}

private fun pass(src: IntArray, length: Int, lines: Int, radius: Int, step: Int, stride: Int): IntArray {
    val out = IntArray(src.size)
    val n = radius * 2 + 1
    for (line in 0 until lines) {
        val start = line * stride
        var r = 0; var g = 0; var b = 0
        for (i in -radius..radius) {
            val p = src[start + i.coerceIn(0, length - 1) * step]
            r += p shr 16 and 0xFF; g += p shr 8 and 0xFF; b += p and 0xFF
        }
        for (i in 0 until length) {
            out[start + i * step] = (0xFF shl 24) or (r / n shl 16) or (g / n shl 8) or (b / n)
            val add = src[start + (i + radius + 1).coerceAtMost(length - 1) * step]
            val sub = src[start + (i - radius).coerceAtLeast(0) * step]
            r += (add shr 16 and 0xFF) - (sub shr 16 and 0xFF)
            g += (add shr 8 and 0xFF) - (sub shr 8 and 0xFF)
            b += (add and 0xFF) - (sub and 0xFF)
        }
    }
    return out
}
