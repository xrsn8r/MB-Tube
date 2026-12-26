package app.materialbox.tube

import app.materialbox.tube.data.Video
import app.materialbox.tube.player.Message
import app.materialbox.tube.player.Sabr
import app.materialbox.tube.player.bytes
import app.materialbox.tube.player.fields
import app.materialbox.tube.player.long
import app.materialbox.tube.player.message
import java.io.ByteArrayOutputStream
import java.util.Collections
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer

/** Streams a clip the way YouTube's newer servers do: a few parts at a time, from the moment that's asked for. */
class FakeSabr {
    private class Track(val itag: Int, val mime: String, file: String, val more: String, val codecs: String) {
        val all = FakeSabr::class.java.getResourceAsStream("/$file")!!.readBytes()
        /** The first part starts at the first "moof". */
        val head = all.toString(Charsets.ISO_8859_1).indexOf("moof") - 4
        val index = Sabr.indexOf(all.copyOf(head), mime)
    }
    private val tracks = listOf(Track(134, "video/mp4", "sabr-picture.mp4", "width=\"320\" height=\"180\"", "avc1.42C01E"), Track(140, "audio/mp4", "sabr-sound.mp4", "audioSamplingRate=\"44100\"", "mp4a.40.2"))
    val files = tracks.map { it.all }

    val info = Video.Sabr("https://sabr.test/play?x=1", "Y29uZmln", null, Video.Sabr.Client("VISIONOS", "1.0"), tracks.map { Video.Sabr.Format(it.itag, 7, null, it.all.size.toLong(), it.mime, it.head.toLong()) })
    fun url(n: Int) = "https://sabr.invalid/?itag=${tracks[n].itag}&lmt=7&clen=${tracks[n].all.size}"
    val manifest = """<MPD xmlns="urn:mpeg:DASH:schema:MPD:2011" type="static" mediaPresentationDuration="PT40S"><Period>""" + tracks.mapIndexed { n, t ->
        val sidx = t.all.toString(Charsets.ISO_8859_1).indexOf("sidx") - 4
        """<AdaptationSet mimeType="${t.mime}"><Representation id="${t.itag}" codecs="${t.codecs}" bandwidth="300000" ${t.more}><BaseURL>${url(n).replace("&", "&amp;")}</BaseURL><SegmentBase indexRange="$sidx-${t.head - 1}"><Initialization range="0-${sidx - 1}"/></SegmentBase></Representation></AdaptationSet>"""
    }.joinToString("") + "</Period></MPD>"

    /** The addresses that were asked, and what came with each. */
    val asked: MutableList<Pair<String, Map<Int, List<Any>>>> = Collections.synchronizedList(ArrayList())
    /** Comes before the parts; with true, it comes instead of them. */
    @Volatile var first: (Int) -> Pair<ByteArray, Boolean>? = { null }

    val http = OkHttpClient.Builder().addInterceptor(Interceptor { c ->
        val q = c.request(); val m = fields(Buffer().also { q.body!!.writeTo(it) }.readByteArray()); val n = synchronized(asked) { asked += q.url.toString() to m; asked.size }
        val out = ByteArrayOutputStream(); val extra = first(n); extra?.let { out.write(it.first) }
        if (extra?.second != true) parts(m, out)
        Response.Builder().request(q).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(out.toByteArray().toResponseBody()).build()
    }).build()

    private fun parts(m: Map<Int, List<Any>>, out: ByteArrayOutputStream) {
        val state = fields(m.bytes(1)!!); val time = state.long(28)!!
        val t = tracks.first { it.itag.toLong() == fields((if (state.long(40) == 1L) m.bytes(16) else m.bytes(17))!!).long(1) }
        var id = 0
        fun send(start: Long, size: Int, more: Message.() -> Unit) {
            out.write(part(20, message { number(1, (++id).toLong()); number(3, t.itag.toLong()); number(4, 7); number(6, start); number(14, size.toLong()); more() }))
            // In uneven pieces, so they don't line up with anything.
            var at = 0; while (at < size) { val n = minOf(size - at, 30_011); out.write(part(21, byteArrayOf(id.toByte()) + t.all.copyOfRange(start.toInt() + at, start.toInt() + at + n))); at += n }
            out.write(part(22, byteArrayOf(id.toByte())))
        }
        send(0, t.head) { number(8, 1) }
        val from = t.index.timesUs.indexOfLast { it / 1000 <= time }.coerceAtLeast(0)
        for (n in from..minOf(from + 1, t.index.length - 1)) send(t.index.offsets[n], t.index.sizes[n]) { number(9, n + 1L) }
    }

    companion object {
        /** A type, a length and the bytes. */
        fun part(type: Int, of: ByteArray) = number(type) + number(of.size) + of
        private fun number(n: Int): ByteArray = when {
            n < 128 -> byteArrayOf(n.toByte())
            n < 1 shl 14 -> byteArrayOf((n and 0x3f or 0x80).toByte(), (n shr 6).toByte())
            n < 1 shl 21 -> byteArrayOf((n and 0x1f or 0xc0).toByte(), (n shr 5).toByte(), (n shr 13).toByte())
            else -> byteArrayOf(0xf0.toByte(), n.toByte(), (n shr 8).toByte(), (n shr 16).toByte(), (n shr 24).toByte())
        }
    }
}
