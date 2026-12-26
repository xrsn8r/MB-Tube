package app.materialbox.tube.core

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import org.json.JSONArray
import org.json.JSONObject

/**
 * A channel's whole page, as YouTube's website gets it: SmartTube's own answer has no banner, handle, links or posts.
 * The website's answers are deep and change often, so everything is looked for by name and what's missing is left out.
 */
internal class Profile(private val ask: (JSONObject) -> JSONObject = ::browse) {
    /** Who it is and what the tabs are called, with what's on the first one. */
    fun of(id: String): JSONObject {
        val all = ask(JSONObject().put("browseId", id)); val head = all.find("pageHeaderViewModel") ?: throw Trouble("empty", "YouTube has no page for this channel")
        val about = all.find("channelMetadataRenderer")
        val rows = head.find("contentMetadataViewModel")?.optJSONArray("metadataRows").objects().flatMap { it.optJSONArray("metadataParts").objects() }.mapNotNull { it.text("text") }
        val tabs = all.tabs()
        return JSONObject().put("title", head.find("dynamicTextViewModel")?.text("text") ?: about?.optString("title")).put("image", head.optJSONObject("image")?.picture()).put("banner", head.optJSONObject("banner")?.picture())
            .put("handle", rows.firstOrNull { it.startsWith("@") }).put("subscribers", rows.firstOrNull { "subscriber" in it }).put("videos", rows.firstOrNull { it.endsWith("video") || it.endsWith("videos") })
            .put("verified", head.optJSONObject("title")?.toString().orEmpty().contains("CHECK_CIRCLE")).put("description", about?.text("description") ?: head.find("descriptionPreviewViewModel")?.text("description"))
            .put("more", (head.optJSONObject("description") ?: head.optJSONObject("attribution"))?.token()).put("link", head.find("attributionViewModel")?.run { listOfNotNull(text("text"), text("suffix")).joinToString(" ") })
            .put("search", tabs.firstOrNull { it.optString("title") == "Search" }?.find("browseEndpoint")?.optString("params"))
            .put("tabs", JSONArray(tabs.filter { it.optString("title") !in LEFT_OUT }.mapNotNull { t -> t.find("browseEndpoint")?.optString("params")?.let { JSONObject().put("title", t.optString("title")).put("key", it) } }))
            .put("first", tabs.firstOrNull { it.optBoolean("selected") }?.let(::page))
    }

    /** What's behind "more": the links, when it started and how often it was watched. */
    fun about(token: String): JSONObject {
        val a = ask(JSONObject().put("continuation", token)).find("aboutChannelViewModel") ?: throw Trouble("empty", "YouTube didn't answer")
        return JSONObject().put("description", a.text("description")).put("joined", a.text("joinedDateText")).put("views", a.text("viewCountText")).put("country", a.text("country"))
            .put("links", JSONArray(a.optJSONArray("links").objects().mapNotNull { it.optJSONObject("channelExternalLinkViewModel") }.map { l ->
                val shown = l.text("link").orEmpty()
                JSONObject().put("title", l.text("title") ?: shown).put("about", shown).put("url", l.find("urlEndpoint")?.optString("url")?.let(::direct) ?: "https://$shown")
            }))
    }

    fun tab(id: String, key: String, text: String?): JSONObject =
        page(ask(JSONObject().put("browseId", id).put("params", key).apply { if (text != null) put("query", text) }).tabs().firstOrNull { it.optBoolean("selected") } ?: throw Trouble("empty", "That tab isn't there any more"))

    /** The newest videos, told the way a channel's feed does. When they came out is only known roughly, such as "2 days ago". */
    fun newest(id: String, now: Long = System.currentTimeMillis()): List<JSONObject> {
        val all = ask(JSONObject().put("browseId", id).put("params", VIDEOS)); val name = all.find("channelMetadataRenderer")?.text("title")
        val tab = all.tabs().firstOrNull { it.optBoolean("selected") } ?: throw Trouble("empty", "YouTube has no page for this channel")
        return page(tab).getJSONArray("items").objects().filter { it.has("video") }.mapNotNull { v ->
            val about = v.optString("about"); val at = since(about) ?: return@mapNotNull null
            v.put("channel", id).put("author", name).put("published", now - at).put("about", listOfNotNull(name, about).joinToString(" • "))
        }
    }

    /** The next page, or the same tab in another order. */
    fun more(token: String): JSONObject {
        val all = ask(JSONObject().put("continuation", token)); val list = JSONArray()
        for (k in listOf("onResponseReceivedActions", "onResponseReceivedEndpoints")) all.optJSONArray(k).objects().forEach { a ->
            (a.optJSONObject("appendContinuationItemsAction") ?: a.optJSONObject("reloadContinuationItemsCommand"))?.optJSONArray("continuationItems").objects().forEach(list::put)
        }
        return page(JSONObject().put("items", list))
    }

    private fun JSONObject.tabs() = optJSONObject("contents")?.find("tabs", "twoColumnBrowseResultsRenderer")?.optJSONArray("tabs").objects().mapNotNull { it.optJSONObject("tabRenderer") ?: it.optJSONObject("expandableTabRenderer") }

    private fun page(of: JSONObject): JSONObject {
        val shelves = JSONArray(); val loose = JSONArray(); val orders = JSONArray(); var next: String? = null
        fun walk(o: Any?) {
            when (o) {
                is JSONArray -> (0 until o.length()).forEach { walk(o.opt(it)) }
                is JSONObject -> for (k in o.keys()) {
                    val v = o.opt(k)
                    if (v is JSONObject) when (k) {
                        "shelfRenderer", "reelShelfRenderer", "richShelfRenderer" -> {
                            val items = v.items()
                            if (items.length() > 0) shelves.put(JSONObject().put("title", v.text("title")).put("items", items).put("playlist", v.optJSONObject("title")?.find("browseEndpoint")?.optString("browseId")?.takeIf { it.startsWith("VL") }?.drop(2)))
                            continue
                        }
                        "chipBarViewModel" -> { v.optJSONArray("chips").objects().mapNotNull { it.optJSONObject("chipViewModel") }.forEach { c -> c.token()?.let { orders.put(JSONObject().put("title", c.optString("text")).put("key", it).put("on", c.optBoolean("selected"))) } }; continue }
                        "continuationItemRenderer" -> { next = v.token() ?: next; continue }
                    }
                    if (v is JSONObject) { val i = item(k, v); if (i != null) { loose.put(i); continue } }
                    if (k !in NOT_CONTENT) walk(v)
                }
            }
        }
        walk(of)
        return JSONObject().put("shelves", shelves).put("items", loose).put("orders", orders).put("next", next)
    }

    private fun JSONObject.items(): JSONArray {
        val all = JSONArray()
        fun walk(o: Any?) { when (o) { is JSONArray -> (0 until o.length()).forEach { walk(o.opt(it)) }; is JSONObject -> for (k in o.keys()) { val v = o.opt(k); val i = (v as? JSONObject)?.let { item(k, it) }; if (i != null) all.put(i) else if (k !in NOT_CONTENT && k != "title") walk(v) } } }
        walk(this); return all
    }

    /** One thing on the page, or null for anything that isn't one. */
    private fun item(kind: String, v: JSONObject): JSONObject? = when (kind) {
        "lockupViewModel" -> {
            val id = v.optString("contentId"); val meta = v.find("lockupMetadataViewModel")
            val rows = meta?.find("contentMetadataViewModel")?.optJSONArray("metadataRows").objects().map { r -> r.optJSONArray("metadataParts").objects().mapNotNull { it.text("text") } }
            val badge = v.optJSONObject("contentImage")?.find("thumbnailBadgeViewModel")?.optString("text")
            val video = "VIDEO" in v.optString("contentType")
            if (id.isEmpty() || !video && listOf("PLAYLIST", "SHOW", "PODCAST", "COURSE", "ALBUM").none { it in v.optString("contentType") }) null
            else JSONObject().put(if (video) "video" else "playlist", id).put("title", meta?.text("title") ?: "").put("about", if (video) rows.flatten().joinToString(" • ") else badge)
                .put("image", if (video) "https://i.ytimg.com/vi/$id/hqdefault.jpg".takeIf { v.optJSONObject("contentImage")?.picture() == null } ?: v.optJSONObject("contentImage")?.picture() else v.optJSONObject("contentImage")?.picture())
                .put("badge", badge.takeIf { video }).put("live", video && badge.equals("LIVE", true))
        }
        "videoRenderer", "gridVideoRenderer", "channelVideoPlayerRenderer" -> v.optString("videoId").takeIf { it.isNotEmpty() }?.let { id ->
            val length = v.text("lengthText") ?: v.find("thumbnailOverlayTimeStatusRenderer")?.text("text")
            JSONObject().put("video", id).put("title", v.text("title") ?: "").put("about", listOfNotNull(v.text("shortViewCountText") ?: v.text("viewCountText"), v.text("publishedTimeText")).joinToString(" • "))
                .put("image", v.optJSONObject("thumbnail")?.picture() ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg").put("badge", length).put("live", length.equals("LIVE", true))
        }
        "shortsLockupViewModel" -> v.find("reelWatchEndpoint")?.optString("videoId")?.takeIf { it.isNotEmpty() }?.let { id ->
            val o = v.optJSONObject("overlayMetadata")
            JSONObject().put("video", id).put("title", o?.text("primaryText") ?: v.optString("accessibilityText")).put("about", o?.text("secondaryText") ?: o?.find("metadataParts", "secondRow")?.optJSONArray("metadataParts").objects().firstNotNullOfOrNull { it.text("text") })
                .put("image", v.find("thumbnailViewModel")?.picture() ?: v.find("reelWatchEndpoint")?.optJSONObject("thumbnail")?.picture()).put("short", true)
        }
        "gridShowRenderer" -> v.optJSONObject("navigationEndpoint")?.find("browseEndpoint")?.optString("browseId")?.takeIf { it.startsWith("VL") }?.let {
            JSONObject().put("playlist", it.drop(2)).put("title", v.text("title") ?: "").put("image", v.optJSONObject("thumbnailRenderer")?.picture()).put("about", v.find("thumbnailOverlayBottomPanelRenderer")?.text("text"))
        }
        "gridPlaylistRenderer", "playlistRenderer" -> JSONObject().put("playlist", v.optString("playlistId")).put("title", v.text("title") ?: "").put("image", v.optJSONObject("thumbnail")?.picture()).put("about", v.text("videoCountText") ?: v.text("videoCountShortText"))
        "gridChannelRenderer", "channelRenderer" -> JSONObject().put("channel", v.optString("channelId")).put("title", v.text("title") ?: "").put("image", v.optJSONObject("thumbnail")?.picture()).put("about", v.text("subscriberCountText"))
        "backstagePostRenderer", "postRenderer" -> post(v)
        else -> null
    }

    private fun post(v: JSONObject): JSONObject {
        val with = v.optJSONObject("backstageAttachment"); val images = JSONArray()
        with?.let { a -> (a.optJSONObject("postMultiImageRenderer")?.optJSONArray("images").objects() + a).mapNotNull { it.optJSONObject("backstageImageRenderer")?.optJSONObject("image")?.picture() }.forEach(images::put) }
        val poll = with?.optJSONObject("pollRenderer")
        return JSONObject().put("title", "").put("post", JSONObject().put("id", v.optString("postId")).put("text", v.text("contentText")).put("date", v.text("publishedTimeText")).put("likes", v.text("voteCount"))
            .put("comments", v.text("commentCount") ?: v.find("replyButton")?.find("buttonRenderer")?.text("text")).put("images", images).put("with", with?.optJSONObject("videoRenderer")?.let { item("videoRenderer", it) })
            .put("poll", poll?.let { p -> JSONArray(p.optJSONArray("choices").objects().mapNotNull { it.text("text") }) }).put("votes", poll?.text("totalVotes")))
    }

    companion object {
        /** Shops aren't for watching. */
        private val LEFT_OUT = setOf("Store", "Community store", "Membership", "Playables", "Search")
        private val NOT_CONTENT = setOf("menu", "menuOnTap", "actionButtons", "trackingParams", "endpoint", "navigationEndpoint", "onTap", "subMenu", "playAllButton")
        /** What the website calls the tab with a channel's videos. */
        private const val VIDEOS = "EgZ2aWRlb3PyBgQKAjoA"
        private val AGO = Regex("(\\d+) (second|minute|hour|day|week|month|year)s? ago")
        private val LENGTH = mapOf("second" to 1L, "minute" to 60L, "hour" to 3_600L, "day" to 86_400L, "week" to 604_800L, "month" to 2_629_800L, "year" to 31_557_600L)

        /** How long ago, in ms, or null for a video that isn't out yet. */
        internal fun since(about: String): Long? = AGO.find(about)?.let { it.groupValues[1].toLong() * LENGTH.getValue(it.groupValues[2]) * 1_000 }

        /** Links go by way of YouTube, which would only slow them down and count them. */
        internal fun direct(url: String): String = if ("youtube.com/redirect" !in url) url else url.substringAfter("&q=", "").substringBefore('&').takeIf { it.isNotEmpty() }?.let { URLDecoder.decode(it, "UTF-8") } ?: url

        private fun browse(about: JSONObject) = web("browse", about)
    }
}

/** What YouTube's website would be told. */
internal fun web(path: String, about: JSONObject): JSONObject = again { askWeb(path, about) }

/** YouTube drops a request now and then, and answers the same one a moment later. */
internal fun <T> again(ask: () -> T): T = try { ask() } catch (e: Exception) { if (e !is IOException && e !is Trouble) throw e; Thread.sleep(700); ask() }

private fun askWeb(path: String, about: JSONObject): JSONObject {
    about.put("context", JSONObject().put("client", JSONObject().put("clientName", "WEB").put("clientVersion", "2.20261201.00.00").put("hl", "en").put("gl", "US")))
    val c = URL("https://www.youtube.com/youtubei/v1/$path?prettyPrint=false").openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 15_000; c.readTimeout = 20_000; c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("Origin", "https://www.youtube.com")
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36")
        c.outputStream.use { it.write(about.toString().encodeToByteArray()) }
        if (c.responseCode != 200) throw IOException("YouTube answered ${c.responseCode}")
        return JSONObject(c.inputStream.use { it.readBytes().decodeToString() })
    } finally { c.disconnect() }
}

internal fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull(::optJSONObject)

/** The first [name] anywhere inside, or with [holding], the first [holding] that has [name] in it. */
private fun JSONObject.find(name: String, holding: String? = null): JSONObject? {
    val wanted = holding ?: name
    fun look(o: Any?): JSONObject? = when (o) {
        is JSONObject -> o.optJSONObject(wanted)?.takeIf { holding == null || it.has(name) } ?: o.keys().asSequence().firstNotNullOfOrNull { look(o.opt(it)) }
        is JSONArray -> (0 until o.length()).firstNotNullOfOrNull { look(o.opt(it)) }
        else -> null
    }
    return look(this)
}

/** YouTube writes a text in one of four ways. */
private fun JSONObject.text(name: String): String? = when (val t = opt(name)) {
    is String -> t
    is JSONObject -> (t.optString("content").ifEmpty { t.optString("simpleText") }.ifEmpty { t.optJSONArray("runs").objects().joinToString("") { it.optString("text") } })
    else -> null
}?.trim()?.ifEmpty { null }

internal fun JSONObject.token(): String? = find("continuationCommand")?.optString("token")?.ifEmpty { null }

/** The largest picture inside. */
internal fun JSONObject.picture(): String? {
    fun look(o: Any?): JSONArray? = when (o) {
        is JSONObject -> (o.optJSONArray("sources") ?: o.optJSONArray("thumbnails"))?.takeIf { it.optJSONObject(0)?.has("url") == true } ?: o.keys().asSequence().firstNotNullOfOrNull { look(o.opt(it)) }
        is JSONArray -> (0 until o.length()).firstNotNullOfOrNull { look(o.opt(it)) }
        else -> null
    }
    return look(this).objects().maxByOrNull { it.optInt("width") }?.optString("url")?.let { if (it.startsWith("//")) "https:$it" else it }
}
