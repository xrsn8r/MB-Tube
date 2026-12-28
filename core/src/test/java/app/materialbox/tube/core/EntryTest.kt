package app.materialbox.tube.core

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    /** Off the main thread, as the app does: that's where SmartTube gives some of its answers. */
    private fun ask(call: String, vararg a: Pair<String, Any>): JSONObject {
        val answer = java.util.concurrent.CompletableFuture.supplyAsync { entry.apply(call, JSONObject(a.toMap()).toString()) }
        while (!answer.isDone) { org.robolectric.shadows.ShadowLooper.idleMainLooper(); Thread.sleep(5) }
        return JSONObject(answer.get())
    }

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
        val video = ask("video", "id" to "aqz-KE-bpKQ"); println("video " + video.toString().take(900)); println("previews " + video.optJSONObject("ok")?.opt("previews").toString().take(500))
    }

    @Test fun listsThePreviewSheets() {
        fun board(each: Int) = object : com.liskovsoft.mediaserviceinterfaces.data.MediaItemStoryboard {
            override fun getGroupDurationMS() = each * 25
            override fun getGroupSize() = object : com.liskovsoft.mediaserviceinterfaces.data.MediaItemStoryboard.Size {
                override fun getDurationEachMS() = each; override fun getStartNum() = 0; override fun getWidth() = 160; override fun getHeight() = 90; override fun getRowCount() = 5; override fun getColCount() = 5
            }
            override fun getGroupUrl(n: Int) = "M$n"
        }
        val p = entry.previews(board(2_000), 120_000)!!
        assertEquals("""["M0","M1","M2"]""", p.getJSONArray("sheets").toString()); assertEquals(5, p.getInt("columns"))
        assertEquals("Exactly two", 2, entry.previews(board(2_000), 100_000)!!.getJSONArray("sheets").length())
        assertNull(entry.previews(board(0), 100_000)); assertNull(entry.previews(null, 100_000))
    }

    @Test fun accountCallsNeedAnAccount() {
        assertEquals(0, ask("accounts").getJSONArray("ok").length())
        for (call in listOf("recommended", "subscriptions", "channels", "history", "playlists")) assertEquals(call, "signedOut", ask(call).getJSONObject("error").getString("kind"))
        assertEquals("signedOut", ask("like", "id" to "a", "to" to 1, "from" to 0).getJSONObject("error").getString("kind"))
        assertEquals("signedOut", ask("subscribe", "id" to "a", "on" to true).getJSONObject("error").getString("kind"))
        assertTrue(ask("signOut").getBoolean("ok"))
        assertTrue(refused(IllegalStateException(RuntimeException("{\"error\": \"invalid_grant\"}")))); assertTrue(!refused(IOException("reset")))
    }

    @Test fun showsAWholeChannel() {
        assumeTrue(System.getenv("MB_LIVE") != null)
        for (id in System.getenv("MB_CHANNELS").orEmpty().ifEmpty { "UCBJycsmduvYEL83R_U4JriQ" }.split(",")) {
            fun keep(n: String, o: JSONObject) = System.getenv("MB_DUMP")?.let { java.io.File(it, "$n-$id.json").writeText(o.toString()) }
            val p = ask("profile", "id" to id).getJSONObject("ok"); keep("profile", p); keep("about", ask("profileAbout", "key" to p.getString("more")).getJSONObject("ok"))
            fun JSONObject.tell() = "shelves " + getJSONArray("shelves").let { a -> (0 until a.length()).map { a.getJSONObject(it).run { optString("title") + ":" + getJSONArray("items").length() } } } + " items " + getJSONArray("items").length() + " orders " + getJSONArray("orders").length() + " next " + has("next") + " like " + getJSONArray("items").optJSONObject(0)
            println("PROFILE " + JSONObject(p.toString()).apply { remove("first"); remove("tabs"); remove("more") }); println("PROFILE first " + p.getJSONObject("first").tell().take(700))
            println("PROFILE about " + ask("profileAbout", "key" to p.getString("more")).toString().take(900))
            val tabs = p.getJSONArray("tabs")
            for (i in 0 until tabs.length()) { val t = tabs.getJSONObject(i); val page = ask("profileTab", "id" to id, "key" to t.getString("key")).getJSONObject("ok"); keep("tab" + t.getString("title"), page); println("PROFILE tab " + t.getString("title") + " " + page.tell().take(700))
                if (page.has("next")) println("PROFILE   more " + ask("profileMore", "key" to page.getString("next")).getJSONObject("ok").tell().take(160))
                if (page.getJSONArray("orders").length() > 1) println("PROFILE   ordered " + ask("profileMore", "key" to page.getJSONArray("orders").getJSONObject(1).getString("key")).getJSONObject("ok").tell().take(260)) }
            ask("profileTab", "id" to id, "key" to (0 until tabs.length()).map(tabs::getJSONObject).first { it.getString("title") == "Playlists" }.getString("key")).getJSONObject("ok").getJSONArray("items").getJSONObject(0).getString("playlist").let { println("PROFILE list " + ask("playlist", "id" to "VL$it").toString().take(300)) }
            println("PROFILE found " + ask("profileTab", "id" to id, "key" to p.getString("search"), "text" to "best").getJSONObject("ok").tell().take(300))
        }
    }

    @Test fun aChannelsPageStandsInForItsFeed() {
        fun video(id: String, about: String) = """{"richItemRenderer":{"content":{"lockupViewModel":{"contentId":"$id","contentType":"LOCKUP_CONTENT_TYPE_VIDEO","metadata":{"lockupMetadataViewModel":{"title":{"content":"Boat $id"},"metadata":{"contentMetadataViewModel":{"metadataRows":[{"metadataParts":[{"text":{"content":"12K views"}},{"text":{"content":"$about"}}]}]}}}}}}}}"""
        val asked = ArrayList<JSONObject>()
        val page = Profile { asked += it; JSONObject("""{"metadata":{"channelMetadataRenderer":{"title":"Saltwind Workshop"}},"contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"title":"Home"}},{"tabRenderer":{"title":"Videos","selected":true,"content":{"richGridRenderer":{"contents":[${video("a", "3 hours ago")},${video("b", "Premieres tomorrow")},${video("c", "1 week ago")}]}}}}]}}}""") }
        val got = page.newest("UC1", 1_000_000_000_000)
        assertEquals("UC1", asked.single().getString("browseId")); assertEquals(listOf("a", "c"), got.map { it.getString("video") }); assertEquals(listOf(1_000_000_000_000 - 10_800_000, 1_000_000_000_000 - 604_800_000), got.map { it.getLong("published") })
        assertEquals("Saltwind Workshop • 12K views • 3 hours ago", got[0].getString("about")); assertEquals("UC1", got[0].getString("channel")); assertEquals("Boat a", got[0].getString("title"))
    }

    @Test fun findsNewVideosWhenTheFeedsFail() {
        assumeTrue(System.getenv("MB_LIVE") != null)
        val ids = listOf("UCYO_jab_esuFRV4b17AJtAw", "UCBJycsmduvYEL83R_U4JriQ", "UCHnyfMqiRRG1u-2MsSQLbXA")
        repeat(5) { val i = ask("feed", "channels" to JSONArray(ids)).getJSONObject("ok").getJSONArray("items"); val all = List(i.length(), i::getJSONObject); println("FEED ${all.size} ${all.groupingBy { it.getString("channel") }.eachCount()} ${all.first()}"); assertEquals(ids.toSet(), all.map { it.getString("channel") }.toSet()); assertTrue(all.all { it.getLong("published") > 0 }) }
    }

    @Test fun getsASignInCode() {
        assumeTrue(System.getenv("MB_LIVE") != null)
        val got = ask("signIn"); println("SIGNIN " + got.toString().replace(Regex("[A-Z0-9]"), "X"))
        assertTrue(got.getJSONObject("ok").getString("code").length > 8)
        ask("signing").getJSONObject("ok").let { assertTrue(it.getBoolean("waiting")); assertEquals(0, it.getJSONArray("accounts").length()) }
        ask("stopSignIn"); assertTrue(!ask("signing").getJSONObject("ok").getBoolean("waiting"))
    }

    @Test fun findsTheChannelInAPageKey() {
        val id = "UC" + "aB3_-xYz".repeat(3).take(22)
        fun pack(field: Int, text: String) = String(charArrayOf(field.toChar(), text.length.toChar()), 0, 2) + text
        fun wrap(s: String) = java.util.Base64.getUrlEncoder().encodeToString(s.toByteArray(Charsets.ISO_8859_1))
        val inner = wrap(pack(0x12, id) + "\u0001"); val outer = java.net.URLEncoder.encode(wrap("\u00e2\u00a9" + pack(0x12, "FEsubscriptions") + pack(0x1a, java.net.URLEncoder.encode(inner, "UTF-8"))), "UTF-8")
        assertEquals(id, channelIn(inner)); assertEquals(id, channelIn(outer))
        assertEquals(null, channelIn(wrap(pack(0x12, "FEsubscriptions")))); assertEquals(null, channelIn("not a key!"))
    }

    @Test fun readsComments() {
        assumeTrue(System.getenv("MB_LIVE") != null)
        val first = ask("comments", "key" to ask("about", "id" to "aircAruvnKk").getJSONObject("ok").getString("comments")).getJSONObject("ok")
        val all = first.getJSONArray("items").let { i -> (0 until i.length()).map(i::getJSONObject) }
        println("COMMENTS ${all.size} next ${first.has("next")}"); all.take(3).forEach { println("COMMENTS " + JSONObject(it.toString()).apply { put("text", getString("text").take(40)); if (has("list")) put("list", "yes"); put("id", "x"); put("image", optString("image").take(30)); remove("author") }) }
        assertTrue(all.size > 3)
        val more = ask("comments", "key" to first.getString("next")).getJSONObject("ok").getJSONArray("items").length()
        val replies = ask("comments", "key" to all.first { it.has("list") && it.optString("replies").isNotEmpty() }.getString("list")).getJSONObject("ok")
        println("COMMENTS more $more replies ${replies.getJSONArray("items").length()} next ${replies.has("next")}"); assertTrue(more > 0 && replies.getJSONArray("items").length() > 0)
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

    @Test fun asksOnceMore() {
        var n = 0; assertEquals("b", again { if (n++ == 0) throw java.io.IOException("dropped"); "b" }); assertEquals(2, n)
        n = 0; assertTrue(runCatching { again { n++; throw Trouble("empty", "nothing") } }.isFailure); assertEquals("Only once", 2, n)
        n = 0; runCatching { again { n++; error("a mistake") } }; assertEquals("A mistake stays one", 1, n)
    }

    @Test fun readsShorts() {
        val asked = ArrayList<String>()
        val shorts = Shorts { path, a ->
            asked += path + " " + a.optString("sequenceParams")
            if (path.endsWith("item_watch")) JSONObject("""{"replacementEndpoint":{"reelWatchEndpoint":{"videoId":"one"}},"sequenceContinuation":"k1"}""")
            else JSONObject("""{"entries":[{"command":{"reelWatchEndpoint":{"videoId":"two","thumbnail":{"thumbnails":[{"url":"https://a/b.jpg"}]}}}},{"command":{"reelWatchEndpoint":{"videoId":"ad","adClientParams":{}}}},{}],"continuationEndpoint":{"continuationCommand":{"token":"k2"}}}""")
        }
        val any = shorts.first(null)
        assertEquals(listOf("one", "two"), any.getJSONArray("items").objects().map { it.getString("video") }); assertEquals("k2", any.getString("list"))
        assertEquals("https://a/b.jpg", any.getJSONArray("items").getJSONObject(1).getString("image")); assertEquals("reel/reel_watch_sequence k1", asked.last())
        shorts.first("tPTbWbo8apQ"); assertEquals("reel/reel_watch_sequence Cgt0UFRiV2JvOGFwUSoCGAY%3D", asked.last())
        assertEquals("UCabc", Shorts.channelAt("https://www.youtube.com/@x") { _, _ -> JSONObject("""{"endpoint":{"browseEndpoint":{"browseId":"UCabc"}}}""") })
    }

    @Test fun findsShortsOnYouTube() {
        assumeTrue(System.getenv("MB_LIVE") != null)
        fun ids(o: JSONObject) = o.getJSONObject("ok").getJSONArray("items").objects().map { it.getString("video") }
        val first = ask("shorts"); val more = ask("shorts", "list" to first.getJSONObject("ok").getString("list")); val like = ask("shorts", "like" to ids(first)[1])
        println("SHORTS ${ids(first)} | ${ids(more)} | ${ids(like)}"); assertTrue(ids(first).size > 3 && ids(more).size > 3 && ids(like).size > 3)
        println("SHORT about " + ask("about", "id" to ids(first)[1]).getJSONObject("ok").let { a -> listOf("title", "author", "channelId", "likes", "views", "comments").map { k -> k + "=" + a.optString(k).take(40) } })
        println("AT " + ask("channelAt", "url" to "https://www.youtube.com/@Blender"))
    }
}
