@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package app.materialbox.tube.player

import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.extractor.ChunkIndex
import androidx.media3.extractor.ChunkIndexProvider
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.DiscardingTrackOutput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.text.SubtitleParser
import app.materialbox.tube.data.Video
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.Executors
import kotlin.math.min

/**
 * YouTube's newer way of streaming (SABR). Instead of a link per size there's one address for everything, which is told the
 * sizes and the time that are wanted, and answers with the next few parts. Each part says where it belongs in the whole file,
 * so to the player this is a file it reads parts of, like with ordinary links.
 *
 * Learnt from SmartTube's player and yt-dlp (see NOTICE.md).
 */
internal class Sabr(private val from: DataSource.Factory, private val info: Video.Sabr) : DataSource.Factory {
    private val threads = Executors.newCachedThreadPool { Thread(it, "sabr").apply { isDaemon = true } }
    private val lock = Object()
    private val tracks = info.formats.map(::Track)
    // What YouTube wants to hear back.
    private var address = info.url; private var cookie: ByteArray? = null; private val contexts = HashMap<Long, ByteArray>(); private val sending = HashSet<Long>(); private var asked = 0; private var waitUntil = 0L

    /** Part of a track, which may still be coming in. */
    private class Piece(val start: Long, val size: Int, val head: Boolean) { val bytes = ByteArray(size); var have = 0; val end get() = start + size }

    private class Track(val format: Video.Sabr.Format) {
        var head: Piece? = null; var index: ChunkIndex? = null; val pieces = ArrayList<Piece>()
        var asking = false; var trouble: IOException? = null
    }

    override fun createDataSource(): DataSource = Source()

    /** What's received is counted where it's asked for, as parts are often here before the player reads them. */
    private inner class Source : DataSource {
        private var spec: DataSpec? = null; private var track: Track? = null; private var piece: Piece? = null; private var at = 0L; private var left = 0L
        private val listeners = ArrayList<TransferListener>()

        override fun addTransferListener(transferListener: TransferListener) { listeners += transferListener }
        override fun getUri(): Uri? = spec?.uri

        override fun open(dataSpec: DataSpec): Long {
            fun of(name: String) = dataSpec.uri.getQueryParameter(name)
            val t = tracks.firstOrNull { it.format.itag.toString() == of("itag") && it.format.clen.toString() == of("clen") && (of("lmt") ?: "${it.format.lmt}") == "${it.format.lmt}" } ?: throw IOException("Not one of the video's tracks")
            spec = dataSpec; track = t; at = dataSpec.position; piece = null
            left = if (dataSpec.length != C.LENGTH_UNSET.toLong()) dataSpec.length else t.format.clen - at
            // Asks for it now, so that opening takes the time it takes and not the first read.
            if (left > 0) piece = pieceAt(t, at, listeners)
            return left
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            if (left == 0L) return C.RESULT_END_OF_INPUT
            val t = track!!; val p = piece?.takeIf { at < it.end } ?: pieceAt(t, at, listeners).also { piece = it }
            val here = (at - p.start).toInt()
            val n = synchronized(lock) {
                while (p.have <= here) { if (!t.asking) throw t.trouble ?: EOFException("The part ended early").also { t.pieces -= p; if (t.head === p) t.head = null }; pause() }
                min(min(length, p.have - here).toLong(), left).toInt()
            }
            System.arraycopy(p.bytes, here, buffer, offset, n); at += n; left -= n
            return n
        }

        override fun close() { spec = null; piece = null }
    }

    private fun pause(ms: Long = 0) = try { lock.wait(ms) } catch (_: InterruptedException) { throw InterruptedIOException() }

    /** The part with this byte. Waits until there's at least the start of it. */
    private fun pieceAt(t: Track, at: Long, listeners: List<TransferListener>): Piece {
        val head = at < t.format.head
        var tries = 0
        while (true) {
            val time = if (head) 0L else timeAt(t, at, listeners)
            synchronized(lock) {
                while (true) {
                    (if (head) t.head else t.pieces.firstOrNull { at >= it.start && at < it.end })?.let { return it }
                    if (!t.asking) break
                    pause()
                }
                t.trouble?.takeIf { tries > 0 }?.let { throw it }
                if (tries++ == TRIES) throw IOException("YouTube didn't send this part")
                t.asking = true; t.trouble = null
            }
            threads.execute { ask(t, time, listeners) }
        }
    }

    /** When the part with this byte starts, from the list at the start of the file. */
    private fun timeAt(t: Track, at: Long, listeners: List<TransferListener>): Long {
        val index = t.index ?: run {
            val p = pieceAt(t, 0, listeners)
            synchronized(lock) { while (p.have < p.size) { if (!t.asking) throw t.trouble ?: EOFException("The start ended early").also { t.head = null }; pause() } }
            indexOf(p.bytes, t.format.mime).also { t.index = it }
        }
        val n = index.offsets.indexOfLast { it <= at }.coerceAtLeast(0)
        return (index.timesUs[n] + 999) / 1000
    }

    private fun ask(t: Track, time: Long, listeners: List<TransferListener>) {
        val source = from.createDataSource().also { s -> listeners.forEach(s::addTransferListener) }
        var trouble: IOException? = null
        try {
            val wait = synchronized(lock) { waitUntil } - System.currentTimeMillis()
            if (wait > 0) Thread.sleep(min(wait, 10_000))
            val (to, body) = synchronized(lock) { address.toUri().buildUpon().appendQueryParameter("rn", "${asked++}").build() to question(t, time) }
            val headers = buildMap { put("Content-Type", "application/x-protobuf"); put("Accept", "application/vnd.yt-ump"); put("Accept-Encoding", "identity"); info.client.userAgent?.let { put("User-Agent", it) } }
            source.open(DataSpec.Builder().setUri(to).setHttpMethod(DataSpec.HTTP_METHOD_POST).setHttpBody(body).setHttpRequestHeaders(headers).build())
            answer(Parts(source))
        } catch (e: IOException) { trouble = e } catch (e: RuntimeException) { trouble = IOException("YouTube's answer couldn't be read", e) }
        finally {
            runCatching { source.close() }
            synchronized(lock) { t.asking = false; t.trouble = trouble; lock.notifyAll() }
        }
    }

    private fun question(t: Track, time: Long): ByteArray {
        val sound = t.format.sound
        // YouTube always sends sound with a picture, unless it's told that all of it is already there.
        val other = if (sound) null else info.formats.firstOrNull { it.sound }?.id()
        val c = info.client
        return message {
            bytes(1, message { number(28, time); number(40, if (sound) 1 else 2) })
            if (other != null) { bytes(2, other); bytes(3, message { bytes(1, other); number(2, 0); number(3, Long.MAX_VALUE / 1024); number(4, 0); number(5, Int.MAX_VALUE.toLong()) }) }
            bytes(5, info.config.unBase64())
            (if (sound) t.format.id() else other)?.let { bytes(16, it) }
            if (!sound) bytes(17, t.format.id())
            bytes(19, message {
                bytes(1, message { CLIENTS[c.name]?.let { number(16, it) }; c.version?.let { text(17, it) }; c.osName?.let { text(18, it) }; c.osVersion?.let { text(19, it) } })
                info.token?.let { bytes(2, it.unBase64()) }; cookie?.let { bytes(3, it) }
                contexts.forEach { (type, value) -> if (type in sending) bytes(5, message { number(1, type); bytes(2, value) }) else number(6, type) }
            })
        }
    }

    private fun Video.Sabr.Format.id() = message { number(1, itag.toLong()); number(2, lmt); xtags?.let { text(3, it) } }

    private fun answer(parts: Parts) {
        val coming = HashMap<Int, Piece>()
        while (true) {
            val type = parts.number(); if (type < 0) return
            var size = parts.number().also { if (it < 0) throw EOFException() }
            if (type == MEDIA) {
                val p = coming[parts.byte()]; size--
                while (size > 0) {
                    if (p == null) { parts.skip(size); break }
                    if (p.have + size > p.size) throw IOException("A part is too long")
                    // Only this thread adds to it, and readers stay before [have].
                    val n = parts.read(p.bytes, p.have, size); size -= n
                    synchronized(lock) { p.have += n; lock.notifyAll() }
                }
                continue
            }
            // Others may not even be messages.
            if (type !in READ) { parts.skip(size); continue }
            val m = fields(parts.all(size))
            when (type) {
                MEDIA_HEADER -> begin(m)?.let { coming[(m.long(1) ?: 0).toInt()] = it }
                NEXT_REQUEST -> synchronized(lock) { m.long(4)?.takeIf { it > 0 }?.let { waitUntil = System.currentTimeMillis() + it }; m.bytes(7)?.let { cookie = it } }
                REDIRECT -> m.bytes(1)?.let { synchronized(lock) { address = it.decodeToString() } }
                ERROR -> throw IOException("YouTube refused: ${m.bytes(1)?.decodeToString()}")
                RELOAD -> throw IOException("YouTube wants the video to be asked for again")
                CONTEXT -> synchronized(lock) {
                    val kind = m.long(1); val value = m.bytes(3)
                    if (kind != null && value != null && !(m.long(5) == 2L && kind in contexts)) { contexts[kind] = value; if (m.long(4) == 1L) sending += kind }
                }
                CONTEXT_POLICY -> synchronized(lock) { sending += m.longs(1); sending -= m.longs(2).toSet(); m.longs(3).forEach { contexts -= it; sending -= it } }
                PROTECTION -> if (m.long(1) == 3L) throw IOException("YouTube wants proof that this is one of its players")
            }
        }
    }

    /** A part that's about to come, or null when it isn't wanted. */
    private fun begin(m: Map<Int, List<Any>>): Piece? = synchronized(lock) {
        val t = tracks.firstOrNull { it.format.itag.toLong() == m.long(3) && it.format.lmt == m.long(4) && it.format.xtags.orEmpty() == m.bytes(5)?.decodeToString().orEmpty() } ?: return null
        val size = m.long(14) ?: return null; val head = m.long(8) == 1L; val start = m.long(6) ?: 0
        if (size !in 1..MOST_BYTES) throw IOException("A part of $size bytes")
        if ((head && t.head != null) || (!head && t.pieces.any { it.start == start })) return null
        Piece(start, size.toInt(), head).also { p ->
            if (head) t.head = p else {
                t.pieces += p
                // The player keeps what it has read, so only the latest parts are needed here.
                while (t.pieces.size > KEPT || (t.pieces.size > 1 && t.pieces.sumOf { it.size.toLong() } > MOST_BYTES)) t.pieces.removeAt(0)
            }
            lock.notifyAll()
        }
    }

    /** What YouTube wraps its answer in: a type, a length and that many bytes, over and over. */
    private class Parts(private val from: DataReader) {
        private val some = ByteArray(16 * 1024); private var at = 0; private var have = 0

        private fun more(): Boolean { if (at < have) return true; at = 0; have = from.read(some, 0, some.size); return have > 0 }
        fun byte(): Int { if (!more()) throw EOFException(); return some[at++].toInt() and 0xff }
        fun read(to: ByteArray, offset: Int, length: Int): Int {
            if (at < have || length < some.size) { if (!more()) throw EOFException(); return min(length, have - at).also { System.arraycopy(some, at, to, offset, it); at += it } }
            return from.read(to, offset, length).also { if (it < 0) throw EOFException() }
        }
        fun all(size: Int): ByteArray { if (size > MOST_BYTES) throw IOException("$size bytes"); val b = ByteArray(size); var n = 0; while (n < size) n += read(b, n, size - n); return b }
        fun skip(size: Int) { var left = size; while (left > 0) { if (!more()) throw EOFException(); val n = min(left, have - at); at += n; left -= n } }
        /** The first byte says how many follow. -1 at the end. */
        fun number(): Int {
            if (!more()) return -1
            val a = byte()
            return when {
                a < 0x80 -> a
                a < 0xc0 -> (a and 0x3f) or (byte() shl 6)
                a < 0xe0 -> (a and 0x1f) or (byte() shl 5) or (byte() shl 13)
                a < 0xf0 -> (a and 0x0f) or (byte() shl 4) or (byte() shl 12) or (byte() shl 20)
                else -> byte() or (byte() shl 8) or (byte() shl 16) or (byte() shl 24)
            }
        }
    }

    internal companion object {
        private const val TRIES = 4; private const val KEPT = 6; private const val MOST_BYTES = 48L * 1024 * 1024
        private const val MEDIA_HEADER = 20; private const val MEDIA = 21; private const val NEXT_REQUEST = 35; private const val REDIRECT = 43; private const val ERROR = 44
        private const val RELOAD = 46; private const val CONTEXT = 57; private const val PROTECTION = 58; private const val CONTEXT_POLICY = 59
        private val READ = setOf(MEDIA_HEADER, NEXT_REQUEST, REDIRECT, ERROR, RELOAD, CONTEXT, PROTECTION, CONTEXT_POLICY)
        private val CLIENTS = mapOf("WEB" to 1L, "MWEB" to 2L, "ANDROID" to 3L, "IOS" to 5L, "TVHTML5" to 7L, "TVLITE" to 8L, "ANDROID_CREATOR" to 14L, "ANDROID_MUSIC" to 21L, "ANDROID_TV" to 23L, "IOS_MUSIC" to 26L, "ANDROID_VR" to 28L, "ANDROID_TESTSUITE" to 30L, "WEB_EMBEDDED_PLAYER" to 56L, "WEB_CREATOR" to 62L, "WEB_REMIX" to 67L, "TVHTML5_SIMPLY" to 75L, "TVHTML5_SIMPLY_EMBEDDED_PLAYER" to 85L, "VISIONOS" to 101L)

        private fun String.unBase64(): ByteArray = android.util.Base64.decode(replace('+', '-').replace('/', '_').trimEnd('='), android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP)

        /** Which bytes hold which time, read by the player's own code. */
        internal fun indexOf(head: ByteArray, mime: String): ChunkIndex {
            var found: SeekMap? = null
            val extractor: Extractor = if (mime.contains("webm")) MatroskaExtractor(SubtitleParser.Factory.UNSUPPORTED) else FragmentedMp4Extractor(SubtitleParser.Factory.UNSUPPORTED)
            extractor.init(object : ExtractorOutput {
                override fun track(id: Int, type: Int): TrackOutput = DiscardingTrackOutput()
                override fun endTracks() {}
                override fun seekMap(seekMap: SeekMap) { found = seekMap }
            })
            var at = 0
            val input = DefaultExtractorInput({ b, o, n -> if (at == head.size) C.RESULT_END_OF_INPUT else min(n, head.size - at).also { System.arraycopy(head, at, b, o, it); at += it } }, 0, C.LENGTH_UNSET.toLong())
            val position = PositionHolder()
            fun index() = found.let { it as? ChunkIndex ?: (it as? ChunkIndexProvider)?.chunkIndex }
            try { while (index() == null) if (extractor.read(input, position) != Extractor.RESULT_CONTINUE) break } catch (_: EOFException) {}
            return index() ?: throw IOException("The video doesn't say where its parts are")
        }
    }
}

// Just enough of Google's protobuf format for the messages above.

internal class Message { val to = ByteArrayOutputStream()
    private fun raw(n: Long) { var x = n; while (x and 0x7f.inv().toLong() != 0L) { to.write((x.toInt() and 0x7f) or 0x80); x = x ushr 7 }; to.write(x.toInt()) }
    fun number(field: Int, value: Long) { raw((field shl 3).toLong()); raw(value) }
    fun bytes(field: Int, value: ByteArray) { raw((field shl 3 or 2).toLong()); raw(value.size.toLong()); to.write(value) }
    fun text(field: Int, value: String) = bytes(field, value.encodeToByteArray())
}
internal fun message(what: Message.() -> Unit): ByteArray = Message().apply(what).to.toByteArray()

/** Numbers as Long, everything else as bytes. */
internal fun fields(of: ByteArray): Map<Int, List<Any>> {
    val all = HashMap<Int, ArrayList<Any>>(); var at = 0
    fun raw(): Long { var x = 0L; var s = 0; while (true) { val b = of[at++].toInt(); x = x or ((b and 0x7f).toLong() shl s); if (b >= 0) return x; s += 7 } }
    while (at < of.size) {
        val key = raw().toInt()
        val value: Any = when (key and 7) { 0 -> raw(); 1 -> of.copyOfRange(at, at + 8).also { at += 8 }; 2 -> { val n = raw().toInt(); of.copyOfRange(at, at + n).also { at += n } }; 5 -> of.copyOfRange(at, at + 4).also { at += 4 }; else -> throw IOException("Not a message") }
        all.getOrPut(key ushr 3) { ArrayList() } += value
    }
    return all
}
internal fun Map<Int, List<Any>>.long(n: Int) = get(n)?.lastOrNull() as? Long
internal fun Map<Int, List<Any>>.longs(n: Int): List<Long> = get(n).orEmpty().flatMap { if (it is ByteArray) emptyList() else listOf(it as Long) }
internal fun Map<Int, List<Any>>.bytes(n: Int) = get(n)?.lastOrNull() as? ByteArray
