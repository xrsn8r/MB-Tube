@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package app.materialbox.tube.player

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import app.materialbox.tube.attempt
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.ShortsFeed
import app.materialbox.tube.data.trouble
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

/** Plays one Short over and over. It's there only while their page is open, and Android stops it when the big player starts. */
internal class ShortsPlayer(app: Context, http: OkHttpClient, private val scope: CoroutineScope, private val feed: ShortsFeed, quality: Int, /** Told how far one was watched. */ private val onReached: (String, Long) -> Unit) {
    private val from = DefaultDataSource.Factory(app, OkHttpDataSource.Factory(http))
    val player: ExoPlayer = ExoPlayer.Builder(app).setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true).setHandleAudioBecomingNoisy(true).build()
    var item by mutableStateOf<Item?>(null); private set
    /** Playing, or about to. */
    var playing by mutableStateOf(true); private set
    var loading by mutableStateOf(true); private set
    var trouble by mutableStateOf<String?>(null); private set
    private var job: Job? = null; private var retried = false; private var whole = false

    init {
        open = this
        player.repeatMode = Player.REPEAT_MODE_ONE
        // Upright, so the size is the same as what a phone shows.
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().upTo(quality.coerceAtMost(1080)).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(on: Boolean, reason: Int) { playing = on }
            override fun onPlaybackStateChanged(state: Int) { if (state != Player.STATE_IDLE) loading = state == Player.STATE_BUFFERING }
            override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) { if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) { whole = true; item?.video?.let(feed::enjoyed) } }
            override fun onPlayerError(e: PlaybackException) { if (retried) { loading = false; trouble = "This Short stopped working. Try again." } else { retried = true; load(fresh = true) } }
        })
    }

    /** For another connection. */
    fun fit(size: Int) { player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().upTo(size.coerceAtMost(1080)).build() }

    internal companion object { /** The one on the screen, for tests. */ var open: ShortsPlayer? = null; private set }

    fun show(new: Item) {
        if (new.video == item?.video) return
        told(); player.stop(); player.clearMediaItems(); item = new; retried = false; whole = false; player.playWhenReady = true
        load(fresh = false)
    }

    private fun load(fresh: Boolean) {
        val one = item ?: return
        job?.cancel(); loading = true; trouble = null
        job = scope.launch {
            attempt { source(feed.video(one.video!!, fresh), one, from, sabr = retried) }.fold({ player.setMediaSource(it); player.prepare() }, { loading = false; trouble = trouble(it) })
        }
    }

    fun again() { retried = false; player.playWhenReady = true; load(fresh = true) }
    /** Whether it was playing before the app was left. */
    var wanted = false
    fun toggle() { player.playWhenReady = !player.playWhenReady }
    fun pause() { player.playWhenReady = false }
    fun play() { player.playWhenReady = true }

    /** From 0 to 1. */
    val part: Float get() = player.duration.takeIf { it > 0 }?.let { (player.currentPosition.toFloat() / it).coerceIn(0f, 1f) } ?: 0f

    private fun told() { val id = item?.video ?: return; val at = if (whole) player.duration else player.currentPosition; if (at >= 3_000) onReached(id, at) }
    fun release() { if (open === this) open = null; told(); job?.cancel(); player.release() }
}
