package app.materialbox.tube.player

import app.materialbox.common.FeedbackBubble
import app.materialbox.common.scaledInsteadOfResized
import android.os.Build
import android.view.TextureView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.materialbox.tube.data.Channel
import app.materialbox.tube.data.Leaving
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.Subscriptions
import app.materialbox.tube.ui.FollowPicture
import app.materialbox.tube.ui.GlassSheet
import app.materialbox.tube.ui.LocalPageLight
import app.materialbox.tube.ui.PageLight
import app.materialbox.tube.ui.Problem
import app.materialbox.tube.ui.barTint
import app.materialbox.tube.ui.lit
import app.materialbox.common.rememberPowerSave
import app.materialbox.tube.ui.share
import app.materialbox.tube.ui.videos
import coil3.compose.AsyncImage
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.materials.HazeMaterials
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlin.math.abs
import kotlinx.coroutines.delay

internal val MiniHeight = 68.dp
/** Between the small player and its picture. */
internal val MiniInset = 7.dp

/**
 * The open video, over whatever the app shows: fullscreen, above its page, or small at the bottom.
 * It's one view all along, only its size and place change, so the picture never stops.
 */
@Composable
internal fun PlayerHost(playing: Playing, prefs: Prefs, subscriptions: Subscriptions, signedIn: Boolean = false, /** Space to keep under the small player. */ miniBottom: Dp, /** The app behind it, to blur. */ behind: HazeState?, onChannel: (Channel) -> Unit, /** Space to keep beside the small player. */ miniSide: Dp = 16.dp, /** It sits between the bar's two buttons. */ narrow: Boolean = false) {
    // The page, the small player and their menus are lit by the open video, whatever lights the app behind them.
    val light = remember { PageLight() }; val shown by playing.state.collectAsStateWithLifecycle()
    SideEffect { light.picture = shown.item?.image }
    FollowPicture(light)
    CompositionLocalProvider(LocalPageLight provides light) { OpenVideo(playing, prefs, subscriptions, signedIn, miniBottom, behind, onChannel, miniSide, narrow, light) }
}

@Composable
private fun OpenVideo(playing: Playing, prefs: Prefs, subscriptions: Subscriptions, signedIn: Boolean, miniBottom: Dp, behind: HazeState?, onChannel: (Channel) -> Unit, miniSide: Dp, narrow: Boolean, light: PageLight) {
    val s by playing.state.collectAsStateWithLifecycle(); val at by playing.at.collectAsStateWithLifecycle()
    val player by playing.player.collectAsStateWithLifecycle(); val c by prefs.choices.collectAsStateWithLifecycle(); val watched by prefs.watched.collectAsStateWithLifecycle()
    val queue by playing.queue.collectAsStateWithLifecycle()
    val followed by subscriptions.all.collectAsStateWithLifecycle()
    val maker = remember(s.about) { s.about?.run { channelId?.let { Channel(it, author.orEmpty(), authorImage) } } }
    val comments = remember(s.item?.video, s.about?.comments) { s.about?.comments?.let(playing::comments) }; var reading by remember(comments) { mutableStateOf(false) }
    val activity = LocalActivity.current as ComponentActivity
    val ui = remember { PlayerUi() }
    val motion = rememberPlayerMotion(if (playing.waiting) PlayerMode.MINI else PlayerMode.WATCH, ui, activity.isInPictureInPictureMode, rising = s.video == null)
    val density = LocalDensity.current; val haze = rememberHazeState(); val saving = rememberPowerSave()

    // One from before waits in the small player, and goes on once it's opened.
    LaunchedEffect(motion.isMini) { if (!motion.isMini) playing.wake() }
    LaunchedEffect(playing.opened) { if (playing.opened == playing.raised) return@LaunchedEffect; playing.raised = playing.opened; if (!motion.full && motion.mini.value > 0f) motion.fromMini() }
    LifecycleStartEffect(playing) {
        playing.seen = true; playing.watch()
        onStopOrDispose {
            if (!activity.isChangingConfigurations) { playing.seen = false; if (prefs.choices.value.leaving == Leaving.PAUSE && !playing.listening) playing.pause() }
        }
    }
    val aside = remember { mutableIntStateOf(playing.aside) }
    LaunchedEffect(playing.aside) { if (playing.aside == aside.intValue) return@LaunchedEffect; aside.intValue = playing.aside; ui.sheet = null; if (motion.full) motion.toWatch(); if (motion.mode != PlayerMode.MINI) motion.toMini() }
    SideEffect { playing.large = !motion.inPip && !motion.isMini }

    val upright = (s.aspect ?: 1.78f) < 0.9f
    PlayerWindow(activity, motion, keepAwake = s.playing, upright = upright)
    PauseWhenPipCloses(activity, playing); PipButtons(activity, playing, s.playing, s.next != null)
    BackHandler(enabled = !motion.inPip && motion.mode != PlayerMode.MINI) { motion.back() }
    BackHandler(enabled = reading && !motion.inPip && motion.mode == PlayerMode.WATCH) { reading = false }

    LaunchedEffect(playing) { playing.notices.collect { ui.toast = it } }
    LaunchedEffect(ui.toast) { if (ui.toast != null) { delay(2_000); ui.toast = null } }
    // The controls leave by themselves a few seconds after the last touch.
    LaunchedEffect(ui.controlsVisible, ui.interactions, s.playing, s.loading, ui.sheet, ui.sliding) { if (ui.controlsVisible && s.playing && !s.loading && ui.sheet == null && !ui.sliding) { delay(3_500); ui.controlsVisible = false } }

    var texture by remember { mutableStateOf<TextureView?>(null) }
    val glowing = c.glow && !saving
    val glow = rememberAmbientGlow(playing, texture, active = glowing && !motion.isMini && !motion.inPip && s.video != null)
    MatchFrameRate(player, texture, s.playing && !s.loading)

    val bottom by animateDpAsState(miniBottom, spring(stiffness = Spring.StiffnessMediumLow), label = "bottom"); val side by animateDpAsState(miniSide, spring(stiffness = Spring.StiffnessMediumLow), label = "side")
    val next = remember(s.about) { videos(s.about?.next.orEmpty()) }
    /** How far it is on its way to the small player. */
    val m = motion.miniProgress
    val colors = MaterialTheme.colorScheme; val tint = barTint(light)

    BoxWithConstraints(
        Modifier.fillMaxSize().then(if (motion.full) Modifier.background(Color.Black) else Modifier.lit(light, colors.background) { 1f - m })
            // Keeps touches from the app underneath, except around the small player.
            .then(if (motion.isMini) Modifier else Modifier.pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false); do { val e = awaitPointerEvent() } while (e.changes.any { it.pressed }) } }),
    ) {
        val screenW = maxWidth; val screenH = maxHeight; val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        // On a wide window a whole 16:9 picture would leave no room for the page.
        val baseH = (screenW * 9f / 16f).coerceAtMost(screenH * 0.6f)
        val miniY = screenH - bottom - MiniHeight
        SideEffect { with(density) { motion.expandRangePx = (screenH - top - baseH).toPx().coerceAtLeast(1f); motion.miniRangePx = (miniY - top).toPx().coerceAtLeast(1f) } }
        fun between(a: Dp, b: Dp) = a + (b - a) * m
        val watchH = baseH + (screenH - top - baseH) * motion.expand.value
        val x = if (motion.full) 0.dp else between(0.dp, side); val y = if (motion.full) 0.dp else between(top, miniY)
        val w = if (motion.full) screenW else between(screenW, screenW - side * 2); val h = if (motion.full) screenH else between(watchH, MiniHeight)
        val videoW = if (motion.full) w else between(w, (MiniHeight - MiniInset * 2) * 16f / 9f)
        val glass = behind != null && Build.VERSION.SDK_INT >= 36 && !saving
        val shape = RoundedCornerShape(26.dp * m); val inset = MiniInset * m

        if (!motion.full) {
            if (glowing) WatchGlow(glow, top + baseH, visible = (1f - m) * (1f - motion.expand.value))
        }
        Box(
            Modifier.offset(x, y).size(w, h)
                // Around the buttons, so a swipe can start on one of them.
                .then(with(density) {
                    when {
                        motion.inPip || motion.isMini -> Modifier
                        motion.full -> Modifier.fullscreenDrag(playing, motion, ui, s.aspect, next.isNotEmpty(), screenW.toPx(), screenH.toPx())
                        else -> Modifier.watchDrag(playing, motion, ui, screenW.toPx(), baseH.toPx())
                    }
                })
                .graphicsLayer {
                    // The small player being swiped away.
                    translationX = motion.dismissX.value; translationY = motion.dismissY.value
                    alpha = 1f - (abs(motion.dismissX.value) / size.width.coerceAtLeast(1f)).coerceIn(0f, 0.8f)
                }
                .shadow(8.dp * m, shape).clip(shape)
                .then(if (glass && m > 0f) Modifier.hazeBlur(HazeInput.Sources(behind), HazeMaterials.thin(tint)) else Modifier)
                .background(lerp(Color.Black, if (glass) Color.Transparent else tint, m))
                .then(if (m > 0f) Modifier.border(1.dp, colors.onSurface.copy(alpha = 0.22f * m), shape) else Modifier)
                .graphicsLayer {
                    // Leaving fullscreen: the picture shrinks and follows the finger.
                    val gone = motion.collapse.value
                    if (gone > 0f) {
                        scaleX = 1f - 0.4f * gone; scaleY = scaleX; transformOrigin = TransformOrigin(0.5f, 0f); translationY = size.height * 0.3f * gone
                        this.shape = RoundedCornerShape((32 * gone).dp); clip = true
                    }
                }
                .background(lerp(Color.Black, Color.Transparent, m)).clipToBounds(),
        ) {
            Box(Modifier.padding(inset).width(videoW).fillMaxHeight().clip(RoundedCornerShape(19.dp * m)).background(Color.Black).hazeSource(haze).pictureInPictureSource(activity, settled = m == 0f || m == 1f, aspect = s.aspect, auto = c.leaving == Leaving.PICTURE && s.playing)) {
                if (glowing && m < 1f) AmbientGlow(glow, visible = 1f - m)
                // On the move the picture is scaled instead of given a new size with every frame.
                val moving = !motion.full && ((m > 0f && m < 1f) || (motion.expand.value > 0f && motion.expand.value < 1f))
                Box(Modifier.fillMaxSize().scaledInsteadOfResized(moving, screenW, baseH)) {
                    Picture(player, drawn = c.glow || Build.VERSION.SDK_INT >= 36 && !saving) { texture = it }
                    // Until the video itself is there.
                    if (s.video == null) AsyncImage(s.item?.image, null, Modifier.fillMaxSize().background(Color.Black).graphicsLayer { alpha = 0.6f }, contentScale = ContentScale.Fit)
                }
            }

            if (!motion.inPip) when {
                motion.full -> FullscreenGestures(activity, playing, ui, s.aspect)
                motion.isMini -> MiniPlayerGestures(playing, motion, playing::close)
                else -> WatchViewGestures(playing, ui)
            }

            if (m == 0f) {
                if (s.trouble != null) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))) { Problem(s.trouble!!, Color.White, playing::again) }
                else if (s.loading) LoadingIndicator(Modifier.align(Alignment.Center).size(if (motion.full) 64.dp else 48.dp), Color.White)
                if (!motion.inPip) {
                    AnimatedVisibility(
                        ui.controlsVisible && !ui.fast && s.trouble == null && ui.feedback == null && s.countdown.let { it == null || !motion.full } && motion.collapse.value == 0f && motion.reveal.value == 0f && motion.expand.value == 0f,
                        Modifier.fillMaxSize(), fadeIn(), fadeOut(),
                    ) {
                        val doing = remember(playing, motion) {
                            fun touch(what: () -> Unit): () -> Unit = { what(); ui.interactions++ }
                            Doing(motion::back, motion::toggleFullscreen, touch(playing::toggle), touch(playing::previous), touch(playing::next), { playing.seekTo(it); ui.interactions++ }, { ui.sheet = it; ui.interactions++ }) { ui.sliding = it }
                        }
                        Controls(s, at, !motion.full, playing.hasPrevious, s.offer.subtitles.any { it.on }, doing)
                    }
                    // The way out when it won't play.
                    if (s.trouble != null && !motion.full) GlassButton(haze, Icons.Rounded.ExpandMore, "Minimise", motion::back, 40.dp)
                    val corner = Modifier.align(Alignment.BottomEnd).then(if (motion.full) Modifier.windowInsetsPadding(WindowInsets.safeDrawing) else Modifier)
                        .padding(end = if (motion.full) 24.dp else 12.dp, bottom = if (motion.full) (if (ui.controlsVisible) 168.dp else 32.dp) else if (ui.controlsVisible) 92.dp else 12.dp)
                    SkipButton(s.segment.takeIf { !ui.sliding }, motion.full, haze, playing::skip, playing::keep, corner)
                    val coming = s.next; val left = s.countdown
                    if (motion.full && coming != null && left != null) NextCard(coming, left, playing::next, playing::stay, corner.width(340.dp))
                    ui.feedback?.let { FeedbackBubble(it, Modifier.glass(haze, MaterialTheme.shapes.large), Modifier.align(Alignment.Center)) }
                    Pill(if (ui.fast) "2× speed" else ui.toast, ui.fast, haze, Modifier.align(Alignment.TopCenter).padding(top = if (motion.full) 40.dp else 12.dp))
                }
            }
            if (m > 0f && !motion.full) MiniBar(s, at, m, videoW, playing::toggle, if (s.next != null) playing::next else null, narrow, playing::close)
        }

        if (!motion.full && m < 1f) WatchPage(
            s, watched, { ui.sheet = it }, { playing.open(it) }, playing::next, playing::stay,
            Modifier.offset(y = top + watchH).height((screenH - top - watchH).coerceAtLeast(0.dp)).graphicsLayer { alpha = (1f - motion.expand.value) * (1f - motion.mini.value); translationY = motion.mini.value * 96.dp.toPx() },
            following = maker?.let { m -> followed.any { it.id == m.id } }, onFollow = { maker?.let(subscriptions::toggle) }, onChannel = { maker?.let { motion.toMini(); onChannel(it) } },
            onLike = if (signedIn) playing::like else null, onShare = { s.item?.video?.let { activity.share("https://youtu.be/$it") } }, queue = queue,
            comments = comments, reading = reading, onRead = { reading = it }, low = screenH - top - baseH < 400.dp,
            download = downloadLabel(playing.downloads, s.item?.video), autoplay = c.autoplay, onAutoplay = { prefs.change { copy(autoplay = it) } },
        )
        if (motion.full && !motion.inPip && motion.reveal.value > 0f) NextOverlay(motion, haze, next, watched) { playing.open(it); motion.closeOverlay() }
    }
    val close = { ui.sheet = null }
    when (val sheet = ui.sheet) {
        null -> {}
        Sheet.DOWNLOAD -> DownloadSheet(s, playing.downloads, close)
        Sheet.SAVE -> s.item?.video?.let { SaveSheet(it, close) }
        Sheet.MORE -> { val sleep by playing.sleep.collectAsStateWithLifecycle(); GlassSheet(close) { MoreMenu(s, queue.size, sleep) { ui.sheet = it } } }
        Sheet.ABOUT -> s.about?.let { a -> GlassSheet(close) { Details(a, s.item?.title.orEmpty(), s.dislikes) } }
        Sheet.QUEUE -> GlassSheet(close) { QueueList(queue, { close(); playing.jumpTo(it) }, playing::moveInQueue, playing::removeFromQueue, playing::clearQueue) }
        else -> PlayerSheet(sheet, s, at, playing, close)
    }
}
