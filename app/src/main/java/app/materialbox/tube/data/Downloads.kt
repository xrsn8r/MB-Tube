package app.materialbox.tube.data

import androidx.annotation.OptIn
import androidx.compose.ui.unit.coerceAtLeast
import app.materialbox.common.attempt
import app.materialbox.tube.core.CoreTrouble
import app.materialbox.tube.player.Stream
import app.materialbox.tube.player.Streams
import app.materialbox.tube.player.bytes
import app.materialbox.tube.player.upTo
import app.materialbox.tube.player.video
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import okhttp3.OkHttpClient
import okhttp3.Request

/** A video that's saved on the phone, or on its way. */
@Serializable
data class Download(
    val item: Item, /** The size that was asked for, then the one it has. */ val size: Int,
    val about: About? = null, val segments: List<Segment>? = null, val durationMs: Long = 0,
    val picture: String? = null, /** Null when the picture has the sound in it. */ val sound: String? = null,
    /** Their addresses are files next to the picture. */ val subtitles: List<Video.Subtitle> = emptyList(),
    val bytes: Long = 0, val done: Boolean = false, val trouble: String? = null, val paused: Boolean = false,
) {
    val id get() = item.video!!
    /** On its way, or waiting its turn. */ val going get() = !done && trouble == null && !paused
}

/**
 * Videos saved to watch without a connection, one at a time. Each has a folder with its picture, sound and subtitles, got
 * in pieces, so it goes on where it stopped.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class Downloads internal constructor(
    private val folder: File, private val youtube: YouTube, private val http: OkHttpClient, private val scope: CoroutineScope,
    /** Whether there's a connection that may be used. */ private val usable: Flow<Boolean>,
    private val streams: (Video) -> Streams, /** Keeps the app alive meanwhile. */ private val onStart: () -> Unit = {},
) {
    private val kept = Kept(File(folder, "downloads.json").also { folder.mkdirs() }, ListSerializer(Download.serializer()), emptyList(), scope)
    /** The newest first. */
    val all: StateFlow<List<Download>> = kept.state
    private val _got = MutableStateFlow<Map<String, Long>>(emptyMap())
    /** How many bytes there are of those on their way. */
    val got: StateFlow<Map<String, Long>> = _got
    private val _waiting = MutableStateFlow(false)
    /** For a connection. */
    val waiting: StateFlow<Boolean> = _waiting
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy
    private var job: Job? = null; private var current: Pair<String, Job>? = null

    fun find(id: String?) = all.value.firstOrNull { it.id == id }
    fun saved(id: String?) = find(id)?.takeIf { it.done && file(it.id, it.picture!!).exists() }
    fun file(id: String, name: String) = File(File(folder, id), name)

    fun add(item: Item, size: Int, about: About?, segments: List<Segment>?) {
        if (item.video == null || find(item.video) != null) return
        kept.change { listOf(Download(item, size, about?.copy(next = emptyList(), upNext = null), segments?.takeIf { it.isNotEmpty() })) + it }
        start()
    }

    fun remove(id: String) {
        val loading = current?.takeIf { it.first == id }?.second
        kept.change { l -> l.filter { it.id != id } }; _got.update { it - id }
        scope.launch { loading?.run { cancel(); join() }; withContext(Dispatchers.IO) { if (find(id) == null) File(folder, id).deleteRecursively() } }
    }

    fun again(id: String) { change(id) { copy(trouble = null, paused = false) }; start() }

    /** What there is of it stays, and the next one goes on. */
    fun pause(id: String) { change(id) { copy(paused = true) }; current?.takeIf { it.first == id }?.second?.cancel() }

    /** Goes on with what isn't finished, also after the app was closed. */
    fun start() {
        if (_busy.value || next() == null) return
        _busy.value = true; onStart()
        job = scope.launch {
            try {
                usable.distinctUntilChanged().mapLatest { ok ->
                    _waiting.value = !ok
                    if (!ok) awaitCancellation()
                    while (true) { val d = next() ?: break; coroutineScope { launch { load(d) }.also { current = d.id to it }.join() } }
                }.first()
            } finally { current = null; _waiting.value = false; _busy.value = false }
            // One that was added just as the last one ended.
            start()
        }
    }

    private fun next() = all.value.lastOrNull { it.going }
    private fun change(id: String, how: Download.() -> Download) = kept.change { l -> l.map { if (it.id == id) it.how() else it } }

    private suspend fun load(d: Download) {
        var tries = 0; var had = -1L
        while (true) {
            val e = attempt { fetch(d) }.exceptionOrNull() ?: return
            val now = _got.value[d.id] ?: 0
            // As long as it gets further, a bad connection is no reason to give up.
            if (now > had) { had = now; tries = 0 }
            if (e is Full || (e !is IOException && (e as? CoreTrouble)?.kind != "offline") || ++tries >= 4) return change(d.id) { copy(trouble = if (e is Full || e is Old) e.message else if (e is IOException) "The connection was lost" else trouble(e)) }
            delay(tries * 3_000L)
        }
    }

    private class Full : IOException("There isn't enough space on the phone")
    /** An address that no longer works. New ones can be asked for. */
    private class Old : IOException("YouTube refused the download")

    private suspend fun fetch(d: Download) {
        val id = d.id; val dir = File(folder, id)
        if (d.segments == null) attempt { youtube.segments(id) }.onSuccess { s -> change(id) { copy(segments = s) } }
        if (d.about == null) attempt { youtube.about(id) }.onSuccess { a -> change(id) { copy(about = a.copy(next = emptyList(), upNext = null)) } }
        val v = youtube.video(id); val from = withContext(Dispatchers.Default) { streams(v) }
        val picture = from.upTo(d.size) ?: throw CoreTrouble("unplayable", if (v.live) "Live videos can't be downloaded" else "YouTube doesn't offer this video in a form that can be saved")
        val sound = from.sound
        withContext(Dispatchers.IO) {
            dir.mkdirs()
            val names = listOfNotNull(picture, sound).associateWith { name(it) }
            // What's left of another size, or of a form that's no longer offered, is no use.
            dir.listFiles()?.filter { it.name !in names.values && (it.name.startsWith("video-") || it.name.startsWith("sound-")) }?.forEach { it.delete() }
            change(id) { copy(size = picture.size!!, bytes = from.bytes(picture), durationMs = v.durationMs) }
            val lengths = HashMap<Stream, Long>()
            fun tell() { _got.update { it + (id to names.values.sumOf { n -> File(dir, n).length() }) } }
            tell()
            val left = from.bytes(picture) - (_got.value[id] ?: 0)
            if (left > dir.usableSpace - SPARE) throw Full()
            for ((s, name) in names) lengths[s] = get(s.url, File(dir, name), ::tell)
            val subtitles = v.subtitles.take(MOST_SUBTITLES).mapIndexedNotNull { n, s -> attempt { File(dir, "subtitles-$n").let { f -> f.delete(); get(s.url, f) {}; s.copy(url = f.name) } }.getOrNull() }
            val image = d.item.image?.takeIf { it.startsWith("http") }?.let { url -> attempt { File(dir, "image").also { it.delete(); get(url, it) {} } }.getOrNull() }
            change(id) {
                copy(item = if (image != null) item.copy(image = "file://${image.path}") else item, picture = names[picture], sound = sound?.let(names::get), subtitles = subtitles, bytes = lengths.values.sum(), done = true)
            }
            _got.update { it - id }
        }
    }

    /** With its length, so the rest of one is never added to another. */
    private fun name(s: Stream) = (if (s.size != null) "video-" else "sound-") + s.id.replace(Regex("[^A-Za-z0-9]"), "_").take(60) + "-" + s.bytes

    /** Gets a file, or the rest of it, and returns how long it is. YouTube is quicker with pieces than with a whole file. */
    private suspend fun get(url: String, file: File, onMore: () -> Unit): Long {
        while (true) {
            currentCoroutineContext().ensureActive()
            val at = file.length()
            val total = answer(Request.Builder().url(url).header("Range", "bytes=$at-${at + PIECE - 1}").build()) { r ->
                when (r.code) {
                    206 -> {
                        val whole = r.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull() ?: throw IOException("No length")
                        write(r.body.byteStream(), file, append = true, onMore); whole
                    }
                    // Without pieces it comes from the start.
                    200 -> { write(r.body.byteStream(), file, append = false, onMore); r.body.contentLength().takeIf { it >= 0 } ?: file.length() }
                    416 -> at.takeIf { it > 0 && r.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull() == it } ?: run { file.delete(); throw IOException("Doesn't fit") }
                    403, 404, 410 -> throw Old()
                    else -> throw IOException("HTTP ${r.code}")
                }
            }
            if (file.length() == total) return total
            if (file.length() > total || file.length() == at) { file.delete(); throw IOException("Doesn't fit") }
        }
    }

    /** Stops asking as soon as the download is stopped. */
    private suspend fun <T> answer(q: Request, read: suspend (okhttp3.Response) -> T): T = coroutineScope {
        val call = http.newCall(q); val stop = launch(start = CoroutineStart.UNDISPATCHED) { try { awaitCancellation() } finally { call.cancel() } }
        try { call.execute().use { read(it) } }
        catch (e: IOException) { currentCoroutineContext().ensureActive(); throw e }
        finally { stop.cancel() }
    }

    private suspend fun write(from: java.io.InputStream, file: File, append: Boolean, onMore: () -> Unit) = FileOutputStream(file, append).use { to ->
        val some = ByteArray(64 * 1024); var told = System.nanoTime()
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = from.read(some); if (n < 0) break
            try { to.write(some, 0, n) } catch (e: IOException) { throw if (file.usableSpace < SPARE / 4) Full() else e }
            if (System.nanoTime() - told > 500_000_000) { told = System.nanoTime(); onMore() }
        }
        onMore()
    }

    internal companion object {
        const val PIECE = 8L * 1024 * 1024
        /** Left free for everything else on the phone. */
        const val SPARE = 200L * 1024 * 1024
        const val MOST_SUBTITLES = 40
    }
}

/** "240 MB" */
fun bytesName(bytes: Long): String = if (bytes >= 1_000_000_000) "%.1f GB".format(bytes / 1e9) else "${(bytes / 1_000_000).coerceAtLeast(1)} MB"
