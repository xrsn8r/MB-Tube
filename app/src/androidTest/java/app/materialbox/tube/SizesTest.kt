package app.materialbox.tube

import android.graphics.ImageFormat
import android.media.ImageReader
import android.os.Handler
import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.materialbox.tube.core.Core
import app.materialbox.tube.core.CoreInfo
import app.materialbox.tube.data.Downloads
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.YouTube
import app.materialbox.tube.player.Playing
import app.materialbox.tube.player.Streams
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.function.BiFunction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A video that comes in 360p, 720p and 1080p opens in the size that was asked for. */
@RunWith(AndroidJUnit4::class)
class SizesTest {
    private val on = InstrumentationRegistry.getInstrumentation()
    private val app = on.targetContext.applicationContext as TubeApp
    /** The size that doesn't get through. */
    @Volatile private var stuck: String? = null
    private val asked = CopyOnWriteArrayList<String>()
    private val http = OkHttpClient.Builder().addInterceptor { c ->
        val name = c.request().url.pathSegments.last(); asked += name
        while (name == stuck) { if (c.call().isCanceled()) throw java.io.IOException("cancelled"); Thread.sleep(50) }
        val all = on.context.assets.open("sizes/$name").use { it.readBytes() }
        val range = c.request().header("Range")?.removePrefix("bytes=")?.split('-'); val from = range?.get(0)?.toInt() ?: 0; val to = range?.getOrNull(1)?.toIntOrNull() ?: all.lastIndex
        Response.Builder().request(c.request()).protocol(Protocol.HTTP_1_1).code(if (range == null) 200 else 206).message("").header("Content-Range", "bytes $from-$to/${all.size}").body(all.copyOfRange(from, to + 1).toResponseBody()).build()
    }.build()

    private fun <T> main(what: () -> T): T { var r: Result<T>? = null; on.runOnMainSync { r = runCatching(what) }; return r!!.getOrThrow() }
    private fun with(size: Int, what: (Playing, MutableStateFlow<Int>, (String, () -> Boolean) -> Unit) -> Unit) {
        val youtube = YouTube { Core(CoreInfo(1, 1, "", "", ""), BiFunction { call, _ -> if (call == "video") """{"ok":{"id":"s","durationMs":30000,"play":{"kind":"dash","url":"http://sizes.test/sizes.mpd"}}}""" else """{"ok":[]}""" }) }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate); val folder = File(app.cacheDir, "sizes-test"); val limit = MutableStateFlow(size)
        val playing = main { Playing(app, youtube, http, app.container.prefs, scope, Downloads(folder, youtube, http, scope, flowOf(true), { Streams(emptyList(), null) })).apply { largest = { limit.value }; resized = limit } }
        fun until(met: String, m: () -> Boolean) { val end = System.currentTimeMillis() + 30_000; while (System.currentTimeMillis() < end) { if (main(m)) return; Thread.sleep(50) }; throw AssertionError("Not in 30 s: $met. ${main { "${playing.state.value}" }} $asked") }
        // Somewhere to draw: without that the player doesn't tell the size.
        val screen = ImageReader.newInstance(1920, 1080, ImageFormat.PRIVATE, 4).apply { setOnImageAvailableListener({ it.acquireLatestImage()?.close() }, Handler(Looper.getMainLooper())) }
        try { main { playing.open(Item("s", title = "Sizes")); playing.player.value!!.setVideoSurface(screen.surface) }; what(playing, limit, ::until) } finally { stuck = null; main { playing.close() }; scope.cancel(); screen.close(); folder.deleteRecursively() }
    }

    @Test fun opensInTheSizeThatWasAskedFor() = with(1080) { playing, limit, until ->
        val shown = ArrayList<Int?>()
        until("plays") { playing.state.value.offer.showing?.let { if (shown.lastOrNull() != it) shown += it }; playing.position > 2_000 }
        assertEquals("Nothing smaller comes first", listOf<Int?>(1080), shown)
        main { limit.value = 720 }; until("720p on mobile data") { playing.state.value.offer.showing == 720 }
        val at = main { playing.position }; until("goes on") { playing.position > at + 1_500 }
        main { playing.size(360) }; until("one that's picked") { playing.state.value.offer.showing == 360 }
    }

    @Test fun getsSmallerOnlyWhenItCantKeepUp() { stuck = "sizes-stream2.mp4"; with(1080) { playing, _, until ->
        until("plays smaller") { playing.position > 1_000 && playing.state.value.offer.showing != null }; main { assertTrue("${playing.state.value.offer}", playing.state.value.offer.showing in listOf(360, 720)) }
    } }
}
