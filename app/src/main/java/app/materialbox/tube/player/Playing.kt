@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package app.materialbox.tube.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.add
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.coerceAtLeast
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaSession
import app.materialbox.tube.MainActivity
import app.materialbox.tube.attempt
import app.materialbox.tube.core.CoreTrouble
import app.materialbox.tube.data.About
import app.materialbox.tube.data.Comments
import app.materialbox.tube.data.Download
import app.materialbox.tube.data.Downloads
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Kept
import app.materialbox.tube.data.Part
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.Segment
import app.materialbox.tube.data.Skipping
import app.materialbox.tube.data.Subscriptions
import app.materialbox.tube.data.Video
import app.materialbox.tube.data.YouTube
import app.materialbox.tube.data.short
import app.materialbox.tube.data.trouble
import app.materialbox.tube.tv.TvActivity
import app.materialbox.tube.tv.isTv
import app.materialbox.tube.update.Update
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

/** The open video. No [item] means that nothing is open. */
data class PlayState(
    val item: Item? = null, val video: Video? = null, val about: About? = null,
    /** Playing, or about to once there's enough of it. */
    val playing: Boolean = false, val loading: Boolean = false, val ended: Boolean = false, val lengthMs: Long = 0, val aspect: Float? = null,
    val speed: Float = 1f, val trouble: String? = null,
    val segments: List<Segment> = emptyList(), /** The marked part that's playing and can be skipped. */ val segment: Segment? = null,
    val offer: Offer = Offer(), /** The size picked for this video. */ val size: Int? = null,
    /** About how many dislikes it has, shortened. */ val dislikes: String? = null,
    val next: Item? = null, /** Seconds until [next] starts. */ val countdown: Int? = null,
) {
    val live get() = video?.live ?: item?.live ?: false
    /** The id of its channel, once that's known. */
    val maker get() = (about?.channelId ?: item?.channel)?.takeIf(Subscriptions.ID::matches)
}

/** When the player stops by itself; no [until] means at the end of the video. */
data class Sleep(val until: Long? = null)

/** The one player of the app. It outlives the pages and the window: the notification and headphones use it too. */
class Playing(private val app: Context, private val youtube: YouTube, http: OkHttpClient, private val prefs: Prefs, private val scope: CoroutineScope, val downloads: Downloads, /** Told how far a video was watched. */ private val onReached: (String, Long) -> Unit = { _, _ -> }, /** Told what a page says about its video. */ private val onAbout: (About) -> Unit = {}, /** Told about a video once it was really watched, a few seconds in. */ private val onWatched: (Item) -> Unit = {}) {
    private val from = DefaultDataSource.Factory(app, OkHttpDataSource.Factory(http))
    private val _state = MutableStateFlow(PlayState())
    val state: StateFlow<PlayState> = _state
    private val _at = MutableStateFlow(0L)
    /** Where it is, twice a second. */
    val at: StateFlow<Long> = _at
    private val _notices = MutableSharedFlow<String>(extraBufferCapacity = 4)
    /** Short things to tell on the picture. */
    val notices: SharedFlow<String> = _notices.asSharedFlow()
    private val _player = MutableStateFlow<ExoPlayer?>(null)
    val player: StateFlow<ExoPlayer?> = _player
    private val _queue = MutableStateFlow<List<Item>>(emptyList())
    /** What someone lined up. It plays before anything YouTube suggests. */
    val queue: StateFlow<List<Item>> = _queue
    private val _sleep = MutableStateFlow<Sleep?>(null)
    val sleep: StateFlow<Sleep?> = _sleep
    private var sleeping: Job? = null
    /** Goes up each time someone opens a video, to bring the player up. */
    var opened by mutableIntStateOf(0); private set
    /** The last of [opened] that brought the player up. */
    internal var raised = 0
    /** Goes up when a page has to be seen, to make the player small. */
    var aside by mutableIntStateOf(0); private set
    fun stepAside() { aside++ }
    /** A video from before, where it was left. Nothing of it is loaded until it's wanted. */
    var waiting = false; private set
    private var kept: Kept<List<Item>>? = null
    var session: MediaSession? = null; private set

    /** The page or the fullscreen picture is up, which can count down to the next video. Otherwise that starts right away. */
    var large = false
    private val canAsk get() = seen && large
    /** The app is on screen, or the small window is. */
    var seen = true
        set(on) { if (field != on) { field = on; showPicture(on) } }

    /** Asked to go on with only the sound, so leaving the screen doesn't pause it. */
    var listening = false; private set
    fun listen() { listening = true; play() }
    fun watch() { listening = false }

    /** The size for the connection there is, and a sign for when that may have changed. */
    internal var largest: () -> Int = { prefs.choices.value.quality }; internal var resized: Flow<*> = emptyFlow<Unit>()
    private var fitting: Job? = null
    private var sizing: Sizing? = null
    /** The speed for each channel, by its id. */
    internal var speeds: Kept<Map<String, Float>>? = null
    /** Picked for the open video, maybe before its channel is known. */
    private var pace: Float? = null
    internal var dislikes: suspend (String) -> Long? = { null }

    private val history = ArrayDeque<Item>()
    private var opening: Job? = null; private var loading: Job? = null; private var ticking: Job? = null; private var counting: Job? = null
    /** Asking YouTube where to play it from. */
    private var asking = false
    private var retried = false; private var chosen = false; private var hurried = false; private var savedAt = 0L
    private val skipped = HashSet<Segment>()

    val position: Long get() = if (asking || waiting) _at.value else _player.value?.currentPosition ?: 0

    /** From where it was left, or [at] a moment. */
    fun open(item: Item, at: Long? = null) {
        opened++
        if (item.video == null) return
        if (item.video != _state.value.item?.video) return start(item, at = at)
        if (at != null) _at.value = at
        if (waiting) _state.value.item?.let { start(it, back = true, at = at) } else if (at != null) seekTo(at)
    }

    /** All of these, one after the other. */
    fun playAll(items: List<Item>) {
        val first = items.firstOrNull { it.video != null } ?: return
        open(first); line { items.filter { it.video != null && it.video != first.video }.distinctBy { it.video } }
    }

    fun playNext(item: Item) = lineUp(item) { listOf(item) + it }
    fun addToQueue(item: Item) = lineUp(item) { it + item }
    /** With nothing open it plays right away. */
    private fun lineUp(item: Item, how: (List<Item>) -> List<Item>) {
        val open = _state.value.item
        if (open == null) open(item) else if (open.video != item.video) { val done = _state.value.ended; line { all -> how(all.filter { it.video != item.video }) }; if (done) next() }
    }
    /** More of what's already playing, unless that was closed. */
    fun goOnWith(items: List<Item>) { val open = _state.value.item ?: return; line { all -> (all + items.filter { it.video != null && it.video != open.video }).distinctBy { it.video } } }
    fun moveInQueue(id: String, to: Int) = line { all -> val one = all.firstOrNull { it.video == id }; if (one == null) all else (all - one).toMutableList().apply { add(to.coerceIn(0, size), one) } }
    fun removeFromQueue(id: String) = line { all -> all.filter { it.video != id } }
    fun clearQueue() = line { emptyList() }
    /** Plays this one now. Those before it are passed over. */
    fun jumpTo(id: String) { val all = _queue.value; val n = all.indexOfFirst { it.video == id }; if (n >= 0) { _queue.value = all.drop(n + 1); start(all[n]) } }
    private fun line(how: (List<Item>) -> List<Item>) { _queue.update(how); _state.update { it.copy(next = coming(it)) }; keepOpen() }

    /** Stops after this many minutes. */
    fun sleepIn(minutes: Int) {
        awake(); _sleep.value = Sleep(System.currentTimeMillis() + minutes * 60_000L)
        sleeping = scope.launch {
            delay(minutes * 60_000L)
            // Quieter first, so it doesn't wake anyone up by stopping.
            try { if (_state.value.playing) for (n in FADE downTo 0) { _player.value?.volume = n / FADE.toFloat(); delay(250) }; stay(); pause() } finally { _player.value?.volume = 1f }
            _sleep.value = null
        }
    }
    fun sleepAtEnd() { awake(); _sleep.value = Sleep() }
    fun awake() { sleeping?.cancel(); sleeping = null; _sleep.value = null }

    /** Remembers the open video in [place], and brings back the one that's there. */
    internal fun remember(place: Kept<List<Item>>) { kept = place; place.state.value.let { all -> all.firstOrNull()?.let { _queue.value = all.drop(1); wait(it) } } }
    private fun wait(item: Item) { val at = prefs.watched.value[item.video]; waiting = true; _at.value = at?.atMs ?: 0; _state.update { PlayState(item, lengthMs = at?.lengthMs ?: 0, next = _queue.value.firstOrNull()).run { copy(speed = usual(this)) } } }
    private fun keepOpen() { val s = _state.value; kept?.change { if (s.item == null || (s.ended && _queue.value.isEmpty())) emptyList() else listOf(s.item) + _queue.value } }
    /** Goes on with a video from before. */
    fun wake() { if (waiting) _state.value.item?.let { start(it, back = true) } }

    /** The app was closed: everything stops, but the video is still there next time. */
    fun leave() { val s = _state.value; val q = _queue.value; close(); raised = opened; if (s.item != null && !s.ended) { _queue.value = q; wait(s.item); keepOpen() } }

    /** [back] goes to the one before, which then isn't counted as watched. */
    private fun start(item: Item, back: Boolean = false, at: Long? = null) {
        val id = item.video ?: return
        save()
        if (!back) _state.value.item?.let { history.addLast(it); if (history.size > 50) history.removeFirst() }
        opening?.cancel(); counting?.cancel(); skipped.clear(); retried = false; waiting = false; _queue.update { all -> all.filter { it.video != id } }
        val from = at ?: prefs.watched.value[id]?.atMs ?: item.leftAt()
        // The old video stops but stays loaded, so the notification lasts until the new one is there.
        _player.value?.stop()
        val saved = downloads.saved(id)
        _state.value = PlayState(item, about = saved?.about, segments = saved?.segments.orEmpty(), loading = true, playing = true, next = _queue.value.firstOrNull())
        pace = null; keepOpen(); prepare(); settleSpeed(); load(from)
        opening = scope.launch {
            launch { attempt { youtube.about(id) }.onSuccess { all -> val a = if (prefs.choices.value.shorts) all else all.withoutShorts(); _state.update { it.copy(item = it.item?.named(a), about = a, next = _queue.value.firstOrNull() ?: nextOf(a)) }; settleSpeed(); if (item.title.isEmpty()) keepOpen(); if (_state.value.ended) ended() } }
            launch { attempt { dislikes(id) }.getOrNull()?.let { n -> _state.update { it.copy(dislikes = short(n)) } } }
            launch { if (prefs.choices.value.skipping != Skipping.OFF) attempt { youtube.segments(id) }.onSuccess { s -> _state.update { it.copy(segments = s) } } }
        }
    }

    /** YouTube's own next one, unless it was already played: then the first suggestion that wasn't. */
    private fun nextOf(a: About): Item? {
        val seen = history.mapTo(HashSet()) { it.video } + _state.value.item?.video
        return (listOfNotNull(a.upNext) + a.next.flatMap { it.items }).firstOrNull { it.video != null && it.video !in seen && !it.live && !it.short }
    }

    private fun coming(s: PlayState) = _queue.value.firstOrNull() ?: s.about?.let(::nextOf)

    private fun load(at: Long) {
        val item = _state.value.item ?: return
        loading?.cancel(); asking = true; chosen = false; _at.value = at
        _state.update { it.copy(loading = true, trouble = null, ended = false, countdown = null) }
        loading = scope.launch {
            attempt { downloads.saved(item.video)?.let { it.video() to it.source(downloads, this@Playing.from) } ?: youtube.video(item.video!!).let { it to source(it, item, this@Playing.from, sabr = retried) } }.fold({ (video, source) ->
                val player = _player.value ?: return@fold
                asking = false
                _state.update { it.copy(video = video) }; settleSpeed()
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().clearOverrides().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                sizing?.begin(_state.value.size, largest())
                if (video.live) player.setMediaSource(source) else player.setMediaSource(source, at)
                player.prepare(); if (_state.value.playing) player.play()
            }, { e -> asking = false; _state.update { it.copy(loading = false, playing = false, trouble = trouble(e)) } })
        }
    }

    fun again() { retried = false; _state.update { it.copy(playing = true) }; load(position) }

    fun play() {
        if (waiting) return wake()
        val s = _state.value; counting?.cancel(); _state.update { it.copy(countdown = null) }
        when { asking -> _state.update { it.copy(playing = true) }; s.trouble != null -> again(); else -> _player.value?.run { if (playbackState == Player.STATE_ENDED) seekTo(0); if (playbackState == Player.STATE_IDLE) prepare(); play() } }
    }
    fun pause() { if (asking) _state.update { it.copy(playing = false) }; _player.value?.pause() }
    fun toggle() = if (_state.value.playing) pause() else play()
    fun seekTo(ms: Long) {
        val length = _state.value.lengthMs
        counting?.cancel(); _state.update { it.copy(countdown = null) }
        (if (length > 0) ms.coerceIn(0, length) else ms.coerceAtLeast(0)).let { _at.value = it; if (!asking) _player.value?.seekTo(it) }
    }
    fun seekBy(ms: Long) = seekTo(position + ms)

    fun comments(key: String) = Comments(youtube, scope, key)

    /** 1 is a like, 2 a dislike, 0 neither. Shown right away, and taken back if YouTube doesn't answer. */
    fun like(to: Int) {
        val s = _state.value; val id = s.item?.video ?: return; val from = s.about?.liked ?: return
        fun mark(x: Int) = _state.update { if (it.item?.video == id) it.copy(about = it.about?.copy(liked = x)) else it }
        mark(to)
        scope.launch { attempt { youtube.like(id, to, from) }.onFailure { mark(from); _notices.tryEmit(trouble(it)) } }
    }

    fun next() { _state.value.next?.let(::start) }
    val hasPrevious get() = history.isNotEmpty()
    /** Back to the start, or to the video before when it only just began. */
    fun previous() { if (position > 5_000 || history.isEmpty()) seekTo(0) else { val now = _state.value.item; val before = history.removeLast(); start(before, back = true); if (_queue.value.isNotEmpty() && now != null) line { listOf(now) + it } } }
    /** Leaves the ended video as it is. */
    fun stay() { counting?.cancel(); _state.update { it.copy(countdown = null) } }

    /** For this video and every other one of its channel. */
    fun speed(x: Float) { pace = x; settleSpeed() }
    private fun usual(s: PlayState) = if (s.live) 1f else s.maker?.let { speeds?.state?.value?.get(it) } ?: 1f
    /** Whenever more is known about the video. */
    private fun settleSpeed() {
        val s = _state.value; val x = pace ?: usual(s)
        if (pace != null && !s.live) s.maker?.let { c -> speeds?.change { if (x == 1f) it - c else it + (c to x) } }
        _state.update { it.copy(speed = x) }; if (!hurried) _player.value?.setPlaybackSpeed(x)
    }
    /** Double speed while a finger is held down. */
    fun hurry(on: Boolean) { hurried = on; _player.value?.setPlaybackSpeed(if (on) 2f else _state.value.speed) }

    /** One size for this video, or null for the one in Settings. */
    fun size(size: Int?) { _state.update { it.copy(size = size) }; sizing?.pick(size) }

    /** These subtitles, now and for the next videos; null turns them off. */
    fun subtitles(voice: Voice?) { prefs.change { copy(subtitles = voice?.label) }; applySubtitles(voice) }
    private fun applySubtitles(voice: Voice?) {
        val player = _player.value ?: return
        val one = voice?.let { only(player.currentTracks, C.TRACK_TYPE_TEXT, it.key) }
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, one == null).apply { if (one != null) addOverride(one) }.build()
    }

    fun audio(voice: Voice) {
        val player = _player.value ?: return
        val one = only(player.currentTracks, C.TRACK_TYPE_AUDIO, voice.key) ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setOverrideForType(one).build()
    }

    fun skip() { _state.value.segment?.let { skipped += it; seekTo(it.endMs) } }
    fun keep() { _state.value.segment?.let { s -> skipped += s; _state.update { it.copy(segment = null) } } }

    fun close() {
        save(); awake(); waiting = false; _queue.value = emptyList(); kept?.change { emptyList() }
        listOf(opening, loading, ticking, counting, fitting).forEach { it?.cancel() }; ticking = null; asking = false; hurried = false; history.clear()
        session?.let { PlaybackService.withdraw(app, it) }; session = null
        sizing = null; _player.value.let { p -> _player.value = null; p?.release() }
        _state.value = PlayState(); _at.value = 0
    }

    /** With nobody looking, only the sound is downloaded. */
    private fun showPicture(on: Boolean) { _player.value?.run { trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !on).build() } }

    private fun prepare() {
        if (_player.value != null) return
        // A TV box gives an app far less memory than a phone, so less of the video is kept ready there.
        val buffer = DefaultLoadControl.Builder().apply { if (app.isTv) setTargetBufferBytes(40 * 1024 * 1024) }.build()
        val player = ExoPlayer.Builder(app).setLoadControl(buffer).setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .setHandleAudioBecomingNoisy(true).setWakeMode(C.WAKE_MODE_NETWORK).setSeekBackIncrementMs(10_000).setSeekForwardIncrementMs(10_000).build()
        player.addListener(Listening(player)); player.setPlaybackSpeed(_state.value.speed)
        sizing = Sizing(player, scope, largest()); _player.value = player; showPicture(seen); fitting = scope.launch { resized.collect { sizing?.limit(largest()) } }
        session = MediaSession.Builder(app, Outside(player)).setSessionActivity(PendingIntent.getActivity(app, 0, Intent(app, if (app.isTv) TvActivity::class.java else MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build().also { PlaybackService.publish(app, it) }
    }

    private inner class Listening(private val player: ExoPlayer) : Player.Listener {
        override fun onEvents(p: Player, events: Player.Events) {
            if (asking || _player.value !== player || p.playbackState == Player.STATE_IDLE) return
            val over = p.playbackState == Player.STATE_ENDED; val before = _state.value.ended
            _state.update { it.copy(playing = p.playWhenReady && !over, loading = p.playbackState == Player.STATE_BUFFERING, ended = over, lengthMs = p.duration.takeIf { d -> d != C.TIME_UNSET && !it.live } ?: 0) }
            _at.value = p.currentPosition
            if (p.isPlaying) tick() else { ticking?.cancel(); ticking = null; save() }
            if (over && !before) ended()
        }
        override fun onVideoSizeChanged(size: VideoSize) { if (size.width > 0 && size.height > 0) _state.update { it.copy(aspect = size.width * size.pixelWidthHeightRatio / size.height, offer = it.offer.copy(showing = sizeOf(size.width, size.height))) } }
        override fun onTracksChanged(tracks: Tracks) {
            if (asking || tracks.isEmpty) return
            val offer = offerOf(tracks, _state.value.video)
            _state.update { it.copy(offer = offer.copy(showing = it.offer.showing)) }
            if (chosen) return
            chosen = true
            wanted(offer, prefs.choices.value.subtitles)?.let(::applySubtitles)
            original(offer)?.takeIf { !it.on }?.let(::audio)
        }
        override fun onPlayerError(e: PlaybackException) {
            // Addresses run out after a few hours, and YouTube refuses some: ask for new ones once.
            val s = _state.value
            if (asking) return
            if (retried) _state.update { it.copy(loading = false, playing = false, trouble = if (e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED) "Can't reach YouTube. Check your connection." else "This video stopped working. Try again.") }
            else { retried = true; _state.update { it.copy(playing = player.playWhenReady || s.playing) }; load(player.currentPosition) }
        }
    }

    /** Follows the video while it plays: marked parts, and where you were. */
    private fun tick() {
        if (ticking != null) return
        ticking = scope.launch {
            var played = 0
            while (true) {
                val now = position; _at.value = now
                val ahead = marked(now)
                // A minute of playing means the new addresses work, so they may be asked for again.
                if (++played > 120) retried = false
                if (System.currentTimeMillis() - savedAt > 15_000) save()
                delay(minOf(if (seen) 500L else 5_000L, ((ahead ?: Long.MAX_VALUE) / _state.value.speed).toLong().coerceAtLeast(50)))
            }
        }
    }

    /** Skips the marked part at [now] or offers to; returns how long until the next one. */
    private fun marked(now: Long): Long? {
        val s = _state.value; val c = prefs.choices.value
        if (c.skipping == Skipping.OFF || s.segments.isEmpty()) { if (s.segment != null) _state.update { it.copy(segment = null) }; return null }
        val mine = s.segments.filter { Part.of(it.kind) in c.parts }
        val here = mine.firstOrNull { now >= it.startMs && now < it.endMs - 500 }
        if (here != null && here !in skipped && c.skipping == Skipping.AUTO) {
            skipped += here; seekTo(here.endMs); _notices.tryEmit("Skipped ${Part.of(here.kind)!!.skipped}")
            return null
        }
        // Someone who goes back into a part that was skipped wants to see it, but can still leave it.
        val offered = here?.takeIf { it !in skipped || (c.skipping == Skipping.AUTO && now < it.startMs + OFFER_MS) }
        if (offered != s.segment) _state.update { it.copy(segment = offered) }
        return mine.filter { it.startMs > now }.minOfOrNull { it.startMs - now }
    }

    private fun ended() {
        // The video someone wanted to fall asleep with.
        if (_sleep.value?.until == null && _sleep.value != null) return awake()
        val next = _state.value.next; val queued = _queue.value.isNotEmpty()
        if (next == null || (!prefs.choices.value.autoplay && !queued) || counting?.isActive == true) return
        counting = scope.launch {
            if (canAsk && !queued) for (left in COUNTDOWN downTo 1) { _state.update { it.copy(countdown = left) }; delay(1_000) }
            start(next)
        }
    }

    private fun save() {
        val s = _state.value; val id = s.item?.video ?: return
        savedAt = System.currentTimeMillis()
        if (asking || waiting) return
        keepOpen()
        val at = if (s.ended) s.lengthMs else _player.value?.currentPosition ?: return
        if (s.lengthMs > 0) prefs.reached(id, at, s.lengthMs)
        if (at >= 10_000) { onWatched(s.item); if (!s.live) onReached(id, at) }
    }

    /** What the notification, the lock screen and headphones see. The next video isn't in the player's own list, so that button comes here. */
    private inner class Outside(player: Player) : ForwardingSimpleBasePlayer(player) {
        override fun getState(): State = super.getState().let { s -> s.buildUpon().setAvailableCommands(s.availableCommands.buildUpon().addAll(COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_PREVIOUS).build()).build() }
        override fun handleSeek(index: Int, positionMs: Long, command: Int): ListenableFuture<*> = when (command) {
            COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> { this@Playing.next(); Futures.immediateVoidFuture() }
            COMMAND_SEEK_TO_PREVIOUS, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> { this@Playing.previous(); Futures.immediateVoidFuture() }
            else -> super.handleSeek(index, positionMs, command)
        }
        // Android also asks for this when a notification goes away. That only happens to a paused video, so while one plays it's
        // about the video before it, and comes late.
        override fun handleStop(): ListenableFuture<*> {
            if (!_state.value.playing) return super.handleStop()
            val by = session?.controllerForCurrentRequest
            if (by == null || session?.isMediaNotificationController(by) != true) this@Playing.pause()
            return Futures.immediateVoidFuture()
        }
        override fun handleSetPlayWhenReady(on: Boolean): ListenableFuture<*> { if (on) this@Playing.play() else this@Playing.pause(); return Futures.immediateVoidFuture() }
    }

    private companion object {
        const val COUNTDOWN = 5
        const val FADE = 16
        const val OFFER_MS = 8_000
    }
}

/** Something opened from a link has no title until YouTube tells it. */
private fun About.withoutShorts() = copy(next = next.map { g -> g.copy(items = g.items.filter { !it.short }) })
private fun Item.named(a: About) = if (title.isNotEmpty()) this else copy(title = a.title.orEmpty(), about = listOfNotNull(a.author, a.views).joinToString(" • ").ifEmpty { null })

/** Where YouTube says it was left on another device, when it wasn't nearly over. */
internal fun Item.leftAt(): Long = if (watched in 1..94 && durationMs > 0) durationMs * watched / 100 else 0

/** A saved video, told the same way as one from YouTube. */
internal fun Download.video() = Video(id, about?.title ?: item.title, about?.author, durationMs = durationMs, play = Video.Play("saved"), subtitles = subtitles)

internal fun Download.source(files: Downloads, from: DataSource.Factory): MediaSource {
    fun at(name: String) = files.file(id, name).toUri()
    val media = MediaItem.Builder().setMediaId(id).setUri(at(picture!!)).setMediaMetadata(MediaMetadata.Builder().setTitle(about?.title ?: item.title).setArtist(about?.author).setArtworkUri(item.image?.toUri()).build())
        // By name, as in the manifest SmartTube writes.
        .setSubtitleConfigurations(subtitles.map { MediaItem.SubtitleConfiguration.Builder(at(it.url)).setMimeType(it.mime ?: MimeTypes.TEXT_VTT).setLanguage(it.name ?: it.language).build() }).build()
    val shown = DefaultMediaSourceFactory(from).createMediaSource(media)
    return if (sound == null) shown else MergingMediaSource(shown, ProgressiveMediaSource.Factory(from).createMediaSource(MediaItem.fromUri(at(sound))))
}

/** With [sabr], a video that can be had both ways is asked for that way, as its links were refused. */
internal fun source(v: Video, item: Item, from: DataSource.Factory, sabr: Boolean = false): MediaSource = v.play.run {
    val told = MediaMetadata.Builder().setTitle(v.title ?: item.title).setArtist(v.author).setArtworkUri(item.image?.toUri()).build()
    if (kind == "manifest" || kind == "sabr") return DashMediaSource.Factory(if (this.sabr != null && (sabr || kind == "sabr")) Sabr(from, this.sabr) else from).createMediaSource(DashManifestParser().parse("https://youtube.com/generated.mpd".toUri(), manifest.orEmpty().byteInputStream()), MediaItem.Builder().setMediaId(v.id).setMediaMetadata(told).build())
    val media = MediaItem.Builder().setMediaId(v.id).setUri(url ?: throw CoreTrouble("unplayable", "There's nothing to play")).setMediaMetadata(told).build()
    when (kind) {
        "hls" -> HlsMediaSource.Factory(from)
        "dash" -> DashMediaSource.Factory(from)
        "file" -> ProgressiveMediaSource.Factory(from)
        else -> throw CoreTrouble("unplayable", "Update MB Tube to play this video")
    }.createMediaSource(media)
}
