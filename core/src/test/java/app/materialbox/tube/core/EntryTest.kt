package app.materialbox.tube.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException
import java.net.UnknownHostException

/** The core behind its entry point. With MB_LIVE it asks YouTube itself. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EntryTest {
    private val entry = Entry(RuntimeEnvironment.getApplication(), RuntimeEnvironment.getApplication().applicationInfo.sourceDir ?: "")
    private fun ask(call: String, vararg a: Pair<String, Any>) = JSONObject(entry.apply(call, JSONObject(a.toMap()).toString()))

    @Test fun troubleIsToldApart() {
        assertEquals("unknown", ask("dance").getJSONObject("error").getString("kind"))
        assertEquals("gone", ask("more", "list" to "7").getJSONObject("error").getString("kind"))
        assertEquals("offline", kindOf(IllegalStateException(UnknownHostException("x"))))
        assertEquals("broken", kindOf(NullPointerException()))
        assertEquals("Not at …", messageOf(RuntimeException(IOException("Not at https://a.b/c?key=1"))))
    }

    @Test fun findsVideosOnYouTube() {
        assumeTrue(System.getenv("MB_LIVE") != null)
        val found = ask("search", "text" to "big buck bunny"); println(found.toString().take(1500))
        val list = found.getJSONArray("ok").let { all -> (0 until all.length()).map(all::getJSONObject) }
        val items = list.flatMap { g -> g.getJSONArray("items").let { i -> (0 until i.length()).map(i::getJSONObject) } }
        assertTrue(items.count { it.optString("video").length == 11 } > 5)
        val more = ask("more", "list" to list.first { it.has("list") }.getString("list")); println("more " + more.toString().take(300))
        assertTrue(more.getJSONObject("ok").getJSONArray("items").length() > 0)
        println("home " + ask("home").toString().take(400)); println("tags " + ask("tags", "text" to "big buck")); println("about " + ask("about", "id" to "aqz-KE-bpKQ").toString().take(900))
        // A video with marked parts and chapters.
        println("segments " + ask("segments", "id" to "aircAruvnKk").toString().take(600))
        println("chapters " + ask("about", "id" to "aircAruvnKk").getJSONObject("ok").let { "${it.getJSONArray("chapters")} next ${it.opt("upNext")}" }.take(900))
        println("video " + ask("video", "id" to "aqz-KE-bpKQ").toString().take(900))
    }
}
