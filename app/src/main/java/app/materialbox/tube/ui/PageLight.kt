package app.materialbox.tube.ui

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import app.materialbox.tube.attempt
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.materialkolor.hct.Hct
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.score.Score
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.withContext

/** One picture's colour in the steps a page needs, from its foot to what shines on it. */
data class Tones(val foot: Color, val page: Color, val lit: Color, val glow: Color) {
    fun towards(to: Tones, by: Float) = if (by >= 1f) to else Tones(lerp(foot, to.foot, by), lerp(page, to.page, by), lerp(lit, to.lit, by), lerp(glow, to.glow, by))

    companion object {
        /** From a picture's main colour. [seed] is null for one without colour. [black]: the page itself stays black. */
        fun of(seed: Int?, dark: Boolean, black: Boolean): Tones {
            val c = Hct.fromInt(seed ?: Color.Gray.toArgb())
            fun step(chroma: Double, tone: Double) = Color(Hct.from(c.hue, if (seed == null) 0.0 else chroma, tone).toInt())
            return when {
                !dark -> Tones(step(5.0, 98.0), step(16.0, 94.0), step(26.0, 86.0), step(48.0, 40.0))
                black -> Tones(Color.Black, Color.Black, step(28.0, 20.0), step(52.0, 80.0))
                else -> Tones(step(16.0, 5.0), step(22.0, 10.0), step(34.0, 24.0), step(52.0, 80.0))
            }
        }
    }
}

/** The colour a page is lit in: a picture's. It's only read while drawing, so a change of colour never rebuilds a page. */
@Stable
class PageLight {
    /** The picture whose colours are shown. */
    var picture by mutableStateOf<String?>(null)
    /** Where the colours are going. For the few things that don't fade. */
    var tones by mutableStateOf(Tones.of(null, dark = true, black = true))
        private set
    private var from = tones; private var set = false
    private val way = Animatable(1f)

    /** The colours right now. Read this while drawing. */
    val now: Tones get() = from.towards(tones, way.value)

    suspend fun shine(to: Tones) {
        if (to == tones) return
        from = if (set) now else to; set = true
        way.snapTo(0f); tones = to; way.animateTo(1f, tween(300))
    }
}

/** The light of the page this is on. */
internal val LocalPageLight = staticCompositionLocalOf<PageLight?> { null }

/** Whether the page this is on is the one that's open, or on its way in. */
internal val LocalPageShown = staticCompositionLocalOf { true }

/** Keeps [light] on the colour of its picture. */
@Composable
internal fun FollowPicture(light: PageLight) {
    val context = LocalContext.current; val dark = LocalDarkTheme.current; val black = LocalPureBlack.current
    LaunchedEffect(light.picture, dark, black) { light.shine(Tones.of(light.picture?.let { attempt { PictureColours.of(context, it) }.getOrNull() }, dark, black)) }
}

/** Lights the app with [picture] while this page shows. Until there is one, the last colours stay. */
@Composable
internal fun LitBy(picture: String?) {
    val light = LocalPageLight.current ?: return; val shown = LocalPageShown.current
    LaunchedEffect(shown, picture) { if (shown && picture != null) light.picture = picture }
}

/** For pages without a picture of their own: they keep the colour they were opened in. */
@Composable
internal fun KeepLight() { val light = LocalPageLight.current ?: return; LitBy(remember { light.picture }) }

/** A page of [light]'s colour that darkens towards its foot, with light falling in from the top right. In pure black it's only black. */
internal fun Modifier.lit(light: PageLight?, plain: Color, /** How much of it there is. */ alpha: () -> Float = { 1f }) = drawBehind {
    val t = light?.now ?: return@drawBehind drawRect(plain, alpha = alpha()); val a = alpha()
    if (a <= 0f) return@drawBehind
    drawRect(Brush.verticalGradient(0.45f to t.page, 1f to t.foot), alpha = a)
    if (t.page != Color.Black) drawRect(Brush.radialGradient(0f to t.lit, 1f to t.lit.copy(alpha = 0f), center = Offset(size.width, 0f), radius = size.height * 0.5f), alpha = a)
}

/** The colour of small lit things, such as how far a video was watched. */
@Composable
internal fun glowColour(): Color = LocalPageLight.current?.tones?.glow ?: MaterialTheme.colorScheme.primary

/** What controls and cards are filled with on a lit page: a veil over its colour. */
@Composable
internal fun veil(alpha: Float = 0.13f): Color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)

/** A picture that melts into the page: it fades out from [from] of its height. */
internal fun Modifier.melt(from: Float = 0.45f) = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    drawRect(Brush.verticalGradient(from to Color.Black, (from + 1f) / 2 to Color.Black.copy(alpha = 0.45f), 1f to Color.Transparent), blendMode = BlendMode.DstIn)
}

/** The main colour of pictures, kept while the app runs. */
internal object PictureColours {
    private val known = ConcurrentHashMap<String, Int>()

    /** Null for a picture that can't be had or is all grey. */
    suspend fun of(context: Context, url: String): Int? {
        known[url]?.let { c -> return c.takeIf { it != 0 } }
        val found = SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(url).size(96).allowHardware(false).build()) as? SuccessResult ?: return null
        val seed = withContext(Dispatchers.Default) { found.image.toBitmap().let { b -> IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) } }.let(::main) }
        known[url] = seed ?: 0
        return seed
    }

    fun main(pixels: IntArray): Int? {
        // The black bars of some thumbnails say nothing about the picture.
        val solid = pixels.filter { it ushr 24 == 0xFF && it and 0xFFFFFF != 0 }.toIntArray()
        if (solid.isEmpty()) return null
        return Score.score(QuantizerCelebi.quantize(solid, 128), 1, 0, true).firstOrNull()?.takeIf { it != 0 }
    }
}
