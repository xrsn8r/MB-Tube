package app.materialbox.tube

import androidx.media3.common.C
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.materialbox.tube.core.Core
import app.materialbox.tube.core.CoreInfo
import app.materialbox.tube.data.Downloads
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Video
import app.materialbox.tube.data.YouTube
import app.materialbox.tube.player.Playing
import app.materialbox.tube.player.Streams
import java.io.File
import java.util.function.BiFunction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.json.Json
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A video that YouTube only gives in its newer way plays, and jumps, with picture and sound. */
@RunWith(AndroidJUnit4::class)
class SabrPlaybackTest {
    private val on = InstrumentationRegistry.getInstrumentation()
    private val app = on.targetContext.applicationContext as TubeApp
    private fun <T> main(what: () -> T): T { var r: Result<T>? = null; on.runOnMainSync { r = runCatching(what) }; return r!!.getOrThrow() }
    private fun until(what: String, seconds: Int = 30, met: () -> Boolean) {
        val end = System.currentTimeMillis() + seconds * 1_000
        while (System.currentTimeMillis() < end) { if (main(met)) return; Thread.sleep(100) }
        throw AssertionError("Not in $seconds s: $what")
    }

    @Test fun playsAndJumps() {
        val fake = FakeSabr(); val play = JSONObject().put("kind", "sabr").put("manifest", fake.manifest).put("sabr", JSONObject(Json.encodeToString(Video.Sabr.serializer(), fake.info)))
        val youtube = YouTube { Core(CoreInfo(1, 1, "", "", ""), BiFunction { call, _ -> if (call == "video") JSONObject().put("ok", JSONObject().put("id", "new").put("durationMs", 40_000).put("play", play)).toString() else """{"ok":[]}""" }) }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate); val folder = File(app.cacheDir, "sabr-test")
        val playing = main { Playing(app, youtube, fake.http, app.container.prefs, scope, Downloads(folder, youtube, fake.http, scope, flowOf(true), { Streams(emptyList(), null) })) }
        try {
            main { playing.open(Item("new", title = "New")) }
            until("plays: ${main { playing.state.value.trouble }}") { playing.state.value.playing && !playing.state.value.loading && playing.position > 1_500 }
            main { val t = playing.player.value!!.currentTracks; assertTrue("picture", t.isTypeSelected(C.TRACK_TYPE_VIDEO)); assertTrue("sound", t.isTypeSelected(C.TRACK_TYPE_AUDIO)); playing.seekTo(30_000) }
            until("goes on from there") { playing.position > 31_500 && playing.state.value.trouble == null }
            main { playing.seekTo(8_000) }; until("and back") { playing.position in 9_000..20_000 && playing.state.value.trouble == null }
        } finally { main { playing.close() }; scope.cancel(); folder.deleteRecursively() }
    }
}
