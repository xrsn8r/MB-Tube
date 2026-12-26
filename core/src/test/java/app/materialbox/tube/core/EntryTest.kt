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

    @Test fun accountCallsNeedAnAccount() {
        assertEquals(0, ask("accounts").getJSONArray("ok").length())
        for (call in listOf("recommended", "subscriptions", "channels", "history", "playlists")) assertEquals(call, "signedOut", ask(call).getJSONObject("error").getString("kind"))
        assertEquals("signedOut", ask("like", "id" to "a", "to" to 1, "from" to 0).getJSONObject("error").getString("kind"))
        assertEquals("signedOut", ask("subscribe", "id" to "a", "on" to true).getJSONObject("error").getString("kind"))
        assertTrue(ask("signOut").getBoolean("ok"))
        assertTrue(refused(IllegalStateException(RuntimeException("{\"error\": \"invalid_grant\"}")))); assertTrue(!refused(IOException("reset")))
    }

    @Test fun getsASignInCode() {
        assumeTrue(System.getenv("MB_LIVE") != null)
        // The code comes by way of the main thread, which is this one.
        val asked = java.util.concurrent.CompletableFuture.supplyAsync { ask("signIn") }
        while (!asked.isDone) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(20) }
        val got = asked.get(); println("SIGNIN " + got.toString().replace(Regex("[A-Z0-9]"), "X"))
        assertTrue(got.getJSONObject("ok").getString("code").length > 8)
        ask("signing").getJSONObject("ok").let { assertTrue(it.getBoolean("waiting")); assertEquals(0, it.getJSONArray("accounts").length()) }
        ask("stopSignIn"); assertTrue(!ask("signing").getJSONObject("ok").getBoolean("waiting"))
    }

    @Test fun findsPagesOnYouTube() {
        assumeTrue(System.getenv("MB_LIVE") != null)
        fun tell(call: String, vararg a: Pair<String, Any>) {
            val t = System.currentTimeMillis(); val r = ask(call, *a); val ms = System.currentTimeMillis() - t
            val ok = r.opt("ok") ?: return println("$call ${a.toList()} $ms ms $r".take(400))
            val all = if (ok is org.json.JSONArray) (0 until ok.length()).map(ok::getJSONObject) else listOf(ok as JSONObject)
            println("$call ${a.toList().toString().take(60)} $ms ms: " + all.joinToString { "${it.opt("title")} ${it.getJSONArray("items").length()}${if (it.has("list")) "+" else ""}" })
            println("   " + all.firstOrNull { it.getJSONArray("items").length() > 0 }?.getJSONArray("items")?.getJSONObject(0))
        }
        val all = listOf("trending", "music", "gaming", "news", "sports", "live").map { t -> { tell("topic", "name" to t) } } + listOf(
            { tell("home") }, { tell("channel", "id" to "UCYO_jab_esuFRV4b17AJtAw") }, { tell("search", "text" to "3blue1brown channel") },
            { tell("feed", "channels" to org.json.JSONArray(listOf("UCYO_jab_esuFRV4b17AJtAw", "UCsooa4yRKGN_zEE8iknghZA"))) },
            { println("about " + ask("about", "id" to "aircAruvnKk").getJSONObject("ok").let { listOf(it.opt("channelId"), it.opt("authorImage"), it.opt("subscribers")) }) },
        )
        // Some pages may never answer.
        val threads = all.map { Thread { it() }.apply { isDaemon = true; start() } }
        val until = System.currentTimeMillis() + 45_000
        // SmartTube hands some answers over on the main thread, which is this one.
        while (threads.any { it.isAlive } && System.currentTimeMillis() < until) { org.robolectric.shadows.ShadowLooper.idleMainLooper(); Thread.sleep(20) }
        threads.forEachIndexed { n, t -> if (t.isAlive) println("NO ANSWER $n") }
    }
}
