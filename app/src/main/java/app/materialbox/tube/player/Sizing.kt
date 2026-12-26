@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package app.materialbox.tube.player

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Keeps the picture at the size that was asked for. By itself the player starts small, and it may prefer a kind of picture
 * that the video doesn't have in that size. Only when loading can't keep up, the size follows the connection.
 */
internal class Sizing(private val player: ExoPlayer, private val scope: CoroutineScope, limit: Int) : Player.Listener {
    var limit = limit; private set
    /** One size for this video. It stays, however slow it is. */
    private var picked: Int? = null
    private var loose = false; private var stops = 0
    /** Loading is normal now: at the start, after a jump and after another size. */
    private var expected = true
    private var waiting: Job? = null

    init { player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().upTo(limit).build(); player.addListener(this) }

    /** For the next video, before it's loaded. */
    fun begin(size: Int?, limit: Int) {
        picked = size; this.limit = limit; calm()
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).upTo(limit).build()
    }
    fun pick(size: Int?) { picked = size; calm(); apply() }
    fun limit(to: Int) { if (to == limit) return; limit = to; calm(); player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().upTo(to).build(); apply() }
    private fun calm() { loose = false; stops = 0; expected = true; waiting?.cancel() }

    private fun apply() {
        val tracks = player.currentTracks; val one = picked?.let { onlySize(tracks, it) } ?: upToSize(tracks, limit, loose) ?: return
        if (player.trackSelectionParameters.overrides[one.mediaTrackGroup] == one) return
        expected = true; player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setOverrideForType(one).build()
    }
    private fun loosen() { if (loose || picked != null) return; loose = true; apply() }

    override fun onTracksChanged(tracks: Tracks) = apply()
    override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) { if (reason == Player.DISCONTINUITY_REASON_SEEK) expected = true }
    override fun onPlaybackStateChanged(state: Int) {
        waiting?.cancel()
        if (state == Player.STATE_READY) expected = false
        if (state != Player.STATE_BUFFERING) return
        if (!expected && ++stops >= 3) return loosen()
        waiting = scope.launch { delay(PATIENCE); loosen() }
    }

    private companion object { const val PATIENCE = 5_000L }
}

/** The largest size up to [limit], or the smallest there is. With [below], what comes under that one instead, to move between: the player would try the same again. */
internal fun upToSize(tracks: Tracks, limit: Int, below: Boolean = false): TrackSelectionOverride? {
    val sizes = offerOf(tracks, null).sizes; val size = sizes.firstOrNull { it <= limit } ?: sizes.lastOrNull() ?: return null
    val one = onlySize(tracks, size) ?: return null
    if (!below) return one
    val g = tracks.groups.first { it.mediaTrackGroup == one.mediaTrackGroup }
    return (0 until g.length).filter { n -> g.isTrackSupported(n) && g.getTrackFormat(n).let { f -> sizeOf(f.width, f.height)?.let { it < size } == true } }.takeIf { it.isNotEmpty() }?.let { TrackSelectionOverride(g.mediaTrackGroup, it) } ?: one
}
