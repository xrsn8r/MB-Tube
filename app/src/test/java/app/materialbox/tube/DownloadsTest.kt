package app.materialbox.tube

import android.app.Application
import app.materialbox.tube.core.Core
import app.materialbox.tube.core.CoreInfo
import app.materialbox.tube.data.Download
import app.materialbox.tube.data.Downloads
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Video
import app.materialbox.tube.data.YouTube
import app.materialbox.tube.player.Stream
import app.materialbox.tube.player.Streams
import app.materialbox.tube.player.streamsOf
import java.io.File
import java.io.IOException
import java.util.function.BiFunction
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class DownloadsTest {
    @get:Rule val tmp = TemporaryFolder()
    private val picture = Random(1).nextBytes(20_000_000); private val sound = Random(2).nextBytes(900_000)
    private val asked = ArrayList<String>()
    private var links = 0
    private val online = MutableStateFlow(true)
    private val scopes = ArrayList<CoroutineScope>()
    /** Answers instead of the real thing, if it wants to. */
    @Volatile private var instead: (Request) -> Response? = { null }

    private fun answer(q: Request, code: Int, body: ByteArray = ByteArray(0), range: String? = null) = Response.Builder().request(q).protocol(Protocol.HTTP_1_1).code(code).message("x").body(body.toResponseBody()).apply { if (range != null) header("Content-Range", range) }.build()
    private val http = OkHttpClient.Builder().addInterceptor { c ->
        val q = c.request(); val path = q.url.encodedPath; synchronized(asked) { asked += "$path ${q.header("Range")}" }
        instead(q) ?: when (path) {
            "/picture", "/sound" -> {
                val all = if (path == "/picture") picture else sound; val (a, b) = q.header("Range")!!.removePrefix("bytes=").split('-').map { it.toInt() }
                if (a >= all.size) answer(q, 416, range = "bytes */${all.size}") else minOf(b, all.size - 1).let { answer(q, 206, all.copyOfRange(a, it + 1), "bytes $a-$it/${all.size}") }
            }
            "/subs" -> answer(q, 200, "WEBVTT".toByteArray())
            else -> answer(q, 404)
        }
    }.build()
    private val youtube = YouTube { Core(CoreInfo(1, 2, "", "", ""), BiFunction { call, _ -> when (call) {
        "video" -> { links++; """{"ok":{"id":"a","durationMs":60000,"play":{"kind":"manifest"},"subtitles":[{"url":"https://x.test/subs","name":"English","mime":"text/vtt"},{"url":"https://x.test/gone","name":"Dutch"}]}}""" }
        "about" -> """{"ok":{"title":"How a lens is made","author":"Ivy Lane","next":[{"items":[{"video":"b","title":"B"}]}]}}"""
        else -> """{"ok":[{"startMs":1000,"endMs":2000,"kind":"sponsor"}]}"""
    } }) }
    private val streams = Streams(listOf(Stream("137", "https://x.test/picture", 20_000_000, 1080), Stream("136", "https://x.test/small", 9_000_000, 720)), Stream("140", "https://x.test/sound", 900_000))

    private fun downloads(): Downloads { val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1)).also { scopes += it }; return Downloads(File(tmp.root, "d"), youtube, http, scope, online, { streams }) }
    private fun until(what: String, met: () -> Boolean) { val end = System.currentTimeMillis() + 20_000; while (!met()) { if (System.currentTimeMillis() > end) throw AssertionError(what); Thread.sleep(20) } }
    private val item = Item("a", title = "A")
    @After fun end() = scopes.forEach { it.cancel() }

    @Test fun savesEverythingOfAVideo() {
        val d = downloads(); d.add(item, 1440, null, null); until("done") { d.find("a")!!.done && !d.busy.value }
        val a = d.saved("a")!!
        assertArrayEquals(picture, d.file("a", a.picture!!).readBytes()); assertArrayEquals(sound, d.file("a", a.sound!!).readBytes())
        assertEquals(1080, a.size); assertEquals(20_900_000L, a.bytes); assertEquals("Ivy Lane", a.about!!.author); assertTrue(a.about!!.next.isEmpty()); assertEquals(1, a.segments!!.size)
        assertEquals("One that's gone doesn't stop the rest", listOf("English"), a.subtitles.map { it.name }); assertEquals("WEBVTT", d.file("a", a.subtitles[0].url).readText())
        assertEquals("In pieces", 3, asked.count { it.startsWith("/picture") }); assertTrue(d.got.value.isEmpty())
        until("remembered") { runCatching { downloads().saved("a") != null }.getOrDefault(false) }
        d.remove("a"); until("gone") { !File(tmp.root, "d/a").exists() }; assertNull(d.find("a"))
    }

    @Test fun goesOnWhereItStopped() {
        // The connection goes in the second piece.
        instead = { q -> if (q.url.encodedPath == "/picture" && !q.header("Range")!!.startsWith("bytes=0-")) { online.value = false; throw IOException("gone") } else null }
        val d = downloads(); d.add(item, 1080, null, null); until("waiting") { d.waiting.value }
        assertFalse(d.find("a")!!.done); assertNull(d.find("a")!!.trouble); val before = links
        instead = { null }; synchronized(asked) { asked.clear() }; online.value = true; until("done") { d.find("a")!!.done }
        assertEquals("/picture bytes=8388608-16777215", asked.first { it.startsWith("/picture") }); assertTrue("With new links", links > before)
        assertArrayEquals(picture, d.file("a", d.saved("a")!!.picture!!).readBytes())
    }

    @Test fun asksForNewLinksWhenTheOldOnesEnd() {
        var refused = 0
        instead = { q -> if (q.url.encodedPath == "/picture" && !q.header("Range")!!.startsWith("bytes=0-") && refused++ == 0) answer(q, 403) else null }
        val d = downloads(); d.add(item, 1080, null, null); until("done") { d.find("a")!!.done }
        assertEquals(2, links); assertArrayEquals(picture, d.file("a", d.saved("a")!!.picture!!).readBytes())
    }

    @Test fun stoppingOneGoesOnWithTheNext() {
        instead = { q -> if (q.url.encodedPath == "/picture") { Thread.sleep(300); null } else null }
        val d = downloads(); d.add(item, 1080, null, null); until("busy") { d.got.value["a"] != null }
        d.add(Item("b", title = "B"), 1080, null, null); d.add(item, 720, null, null); assertEquals("Not twice", 2, d.all.value.size)
        d.remove("a"); until("the next") { d.find("b")?.done == true }; assertNull(d.find("a")); assertFalse(File(tmp.root, "d/a").exists())
    }

    @Test fun whatCanBeSaved() {
        fun rep(id: Int, codec: String, more: String, clen: Int, set: String = "<SegmentBase indexRange=\"700-900\"><Initialization range=\"0-699\"/></SegmentBase>") = """<Representation id="$id" codecs="$codec" bandwidth="1000" $more><BaseURL>https://x.test/v?itag=$id&amp;clen=$clen</BaseURL>$set</Representation>"""
        val mpd = """<MPD xmlns="urn:mpeg:DASH:schema:MPD:2011" type="static" mediaPresentationDuration="PT60S"><Period>
            <AdaptationSet mimeType="video/mp4">${rep(137, "avc1.640028", "width=\"1920\" height=\"1080\"", 9000)}${rep(136, "avc1.4d401f", "width=\"1280\" height=\"720\"", 5000)}</AdaptationSet>
            <AdaptationSet mimeType="video/webm">${rep(248, "vp9", "width=\"1920\" height=\"1080\"", 6000)}${rep(337, "vp9.2", "width=\"3840\" height=\"2160\"", 90000)}</AdaptationSet>
            <AdaptationSet mimeType="audio/mp4" lang="de">${rep(141, "mp4a.40.2", "audioSamplingRate=\"44100\"", 800)}</AdaptationSet>
            <AdaptationSet mimeType="audio/mp4" lang="en (original)">${rep(140, "mp4a.40.2", "audioSamplingRate=\"44100\"", 700)}</AdaptationSet></Period></MPD>"""
        val v = Video("a", durationMs = 60_000, play = Video.Play("manifest", manifest = mpd))
        val s = streamsOf(v) { true }
        assertEquals("The smallest of each size, without HDR", listOf("248", "136"), s.sizes.map { it.id }); assertEquals("140", s.sound!!.id); assertEquals(6700L, s.bytes(s.sizes[0]))
        assertEquals("What the phone decodes goes first", "137", streamsOf(v) { it.codecs!!.startsWith("avc") }.sizes[0].id)
        assertEquals(720, s.upTo(800)!!.size); assertEquals("Nothing smaller", 720, s.upTo(144)!!.size)
        assertTrue(streamsOf(v.copy(live = true)) { true }.sizes.isEmpty()); assertTrue(streamsOf(v.copy(play = Video.Play("hls", "https://x.test/x.m3u8"))).sizes.isEmpty())
        assertNull(streamsOf(v.copy(play = Video.Play("file", "https://x.test/v?clen=5"))).sound)
    }
}
