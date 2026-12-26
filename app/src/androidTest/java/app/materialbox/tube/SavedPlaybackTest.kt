package app.materialbox.tube

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.materialbox.tube.core.Core
import app.materialbox.tube.core.CoreInfo
import app.materialbox.tube.data.Downloads
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.YouTube
import app.materialbox.tube.player.Playing
import app.materialbox.tube.player.Stream
import app.materialbox.tube.player.Streams
import java.io.File
import java.util.function.BiFunction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A video is saved, and then plays with picture, sound and subtitles while YouTube can't be reached. */
@RunWith(AndroidJUnit4::class)
class SavedPlaybackTest {
    private val on = InstrumentationRegistry.getInstrumentation()
    private val app = on.targetContext.applicationContext as TubeApp
    private fun <T> main(what: () -> T): T { var r: Result<T>? = null; on.runOnMainSync { r = runCatching(what) }; return r!!.getOrThrow() }
    private fun until(what: String, seconds: Int = 30, met: () -> Boolean) {
        val end = System.currentTimeMillis() + seconds * 1_000
        while (System.currentTimeMillis() < end) { if (main(met)) return; Thread.sleep(100) }
        throw AssertionError("Not in $seconds s: $what")
    }

    @Test fun playsWithoutAConnection() {
        val folder = File(app.cacheDir, "saved-test").also { it.deleteRecursively() }
        var online = true
        val vtt = "WEBVTT\n\n00:00.000 --> 00:30.000\nHello there\n".toByteArray()
        val http = OkHttpClient.Builder().addInterceptor { c ->
            val name = c.request().url.pathSegments.last()
            val all = if (name == "subs.vtt") vtt else on.context.assets.open(name).use { it.readBytes() }
            Response.Builder().request(c.request()).protocol(Protocol.HTTP_1_1).code(200).message("x").body(all.toResponseBody()).build()
        }.build()
        val youtube = YouTube { Core(CoreInfo(1, 1, "", "", ""), BiFunction { call, _ -> when {
            !online -> """{"error":{"kind":"offline","message":"x"}}"""
            call == "video" -> """{"ok":{"id":"kept","durationMs":40000,"play":{"kind":"manifest"},"subtitles":[{"url":"https://x.test/subs.vtt","name":"English","mime":"text/vtt"}]}}"""
            call == "about" -> """{"ok":{"title":"Kept clip","author":"Ivy Lane"}}"""
            else -> """{"ok":[]}"""
        } }) }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val downloads = main { Downloads(folder, youtube, http, scope, flowOf(true), { Streams(listOf(Stream("1", "https://x.test/picture.mp4", 0, 360)), Stream("2", "https://x.test/sound.m4a", 0)) }) }
        val playing = main { Playing(app, youtube, http, app.container.prefs, scope, downloads) }
        try {
            main { downloads.add(Item("kept", title = "Kept"), 720, null, null) }; until("saved: ${downloads.all.value}") { downloads.saved("kept") != null }
            online = false
            main { playing.open(Item("kept", title = "Kept")) }; until("plays") { playing.state.value.playing && !playing.state.value.loading && playing.position > 1_500 }
            main {
                val s = playing.state.value
                assertEquals("Kept clip", s.about?.title); assertEquals(listOf(360), s.offer.sizes); assertTrue("${s.offer}", s.offer.subtitles.any { it.label.startsWith("English") })
                assertTrue("It has sound", playing.player.value!!.currentTracks.isTypeSelected(androidx.media3.common.C.TRACK_TYPE_AUDIO))
                playing.seekTo(30_000)
            }
            until("goes on from there") { playing.position > 31_000 && playing.state.value.trouble == null }
        } finally { main { playing.close() }; scope.cancel(); folder.deleteRecursively() }
    }
}
