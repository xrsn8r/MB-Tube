package app.materialbox.tube.core

import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import android.content.Context
import com.liskovsoft.youtubeapi.service.data
.YouTubeMediaFormat
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemStoryboard
import com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment
import com.liskovsoft.sharedutils.prefs.GlobalPreferences
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager
import io.reactivex.Observable
import java.io.IOException
import java.util.LinkedHashMap
import java.util.function.BiFunction
import org.json.JSONArray
import org.json.JSONObject

/**
 * The only class the app knows by name. It takes the name of a call and its arguments as JSON, and gives JSON back:
 * {"ok": …} or {"error": {"kind", "message"}}. Everything SmartTube might rename stays behind this.
 * When a call changes so that older apps can't use it, raise contract.txt.
 */
class Entry(app: Context, pack: String) : BiFunction<String, String, String> {
    private val context = PackContext(app, pack, javaClass.classLoader!!)
    private val youtube by lazy { YouTubeServiceManager.instance().also { restored() } }
    /** Lists that can go on: SmartTube wants its own object back for the next page. */
    private val lists = object : LinkedHashMap<String, MediaGroup>() { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, MediaGroup>) = size > 60 }
    private var given = 0
    private val profile = Profile()
    private val shorts = Shorts()
    private val account by lazy { AccountCalls(youtube) }

    init { GlobalPreferences.instance(context) }

    override fun apply(call: String, arguments: String): String = try {
        val a = JSONObject(arguments)
        JSONObject().put("ok", try { answer(call, a) } catch (e: Exception) {
            if (!refused(e)) throw e
            // Google may have taken the sign-in back, for instance in the account's settings. Everything else still works without it.
            if (account.ended()) account.forget()
            answer(call, a)
        }).toString()
    } catch (e: Throwable) {
        if (e is OutOfMemoryError) throw e
        JSONObject().put("error", JSONObject().put("kind", kindOf(e)).put("message", messageOf(e))).toString()
    }

    private fun answer(call: String, a: JSONObject): Any = when (call) {
        // Proof that the pack's code, its settings and the JavaScript engine work together, without the internet.
        "check" -> JSONObject().put("engine", engine()).put("asset", context.assets.open("nsigsolver/polyfill.js").use { it.available() > 0 })
        "search" -> groups(youtube.contentService.getSearch(a.getString("text")))
        "tags" -> JSONArray(youtube.contentService.getSearchTags(a.getString("text")).orEmpty())
        "home" -> groups(youtube.contentService.home)
        "topic" -> groups(topic(a.getString("name")))
        "channel" -> groups(firstPage(youtube.contentService.getChannelObserve(a.getString("id"))))
        // A channel's page the way the website has it, and what's on each of its tabs.
        "profile" -> profile.of(a.getString("id"))
        "profileAbout" -> profile.about(a.getString("key"))
        "profileTab" -> profile.tab(a.getString("id"), a.getString("key"), a.optString("text").ifEmpty { null })
        "profileMore" -> profile.more(a.getString("key"))
        // The newest videos of these channels, from their public feeds: no account needed.
        "feed" -> feed(a.getJSONArray("channels").let { c -> List(c.length(), c::getString) })
        // To swipe through: the next ones of a feed, or a new one with Shorts like the one that's named.
        "shorts" -> a.optString("list").ifEmpty { null }?.let(shorts::more) ?: shorts.first(a.optString("like").ifEmpty { null })
        "channelAt" -> JSONObject().put("id", Shorts.channelAt(a.getString("url")))
        "more" -> {
            val list = synchronized(lists) { lists[a.getString("list")] } ?: throw Trouble("gone", "That list isn't kept any more")
            youtube.contentService.continueGroup(list)?.let(::group) ?: JSONObject().put("items", JSONArray())
        }
        "video" -> video(a.getString("id"))
        "about" -> about(a.getString("id"))
        "comments" -> comments(a.getString("key"))
        "segments" -> segments(a.getString("id"))
        "signIn" -> account.signIn()
        "signing" -> account.signing()
        "stopSignIn" -> { account.stop(); true }
        "accounts" -> account.all()
        "useAccount" -> { account.use(a.getInt("at")); account.all() }
        "signOut" -> { account.signOut(); true }
        "recommended" -> mine { youtube.contentService.recommended }
        "subscriptions" -> mine { youtube.contentService.subscriptions }
        "channels" -> JSONObject().put("items", JSONArray((own { youtube.contentService.subscribedChannels } ?: throw Trouble("empty", "YouTube didn't answer")).mediaItems.orEmpty().filterNotNull().filter { it.title != null }.map {
            // A TV is told how to open a channel, not which one it is.
            JSONObject().put("channel", it.channelId ?: it.reloadPageKey?.let(::channelIn)).put("key", it.reloadPageKey).put("title", it.title).put("image", it.cardImageUrl).put("fresh", it.hasNewContent())
        }))
        "page" -> group(youtube.contentService.getGroup(a.getString("key")) ?: throw Trouble("empty", "YouTube didn't answer"))
        "history" -> mine { youtube.contentService.history }
        "playlists" -> mine { youtube.contentService.playlistsObserve.blockingIterable().firstOrNull() }
        "playlist" -> groups(firstPage(youtube.contentService.getChannelObserve(a.getString("id"))))
        "subscribe" -> { own { youtube.mediaItemService.run { if (a.getBoolean("on")) subscribe(a.getString("id")) else unsubscribe(a.getString("id")) } }; true }
        "like" -> { own { account.like(a.getString("id"), a.getInt("to"), a.getInt("from")) }; true }
        "watched" -> { own { youtube.mediaItemService.updateHistoryPosition(a.getString("id"), a.getLong("atMs") / 1000f) }; true }
        "saves" -> JSONArray(own { youtube.mediaItemService.getPlaylistsInfo(a.getString("id")) }.orEmpty().filterNotNull().map { JSONObject().put("id", it.playlistId).put("title", it.title).put("on", it.isSelected) })
        "save" -> {
            val list = a.getString("list"); val id = a.getString("id")
            own { youtube.mediaItemService.run { if (a.getBoolean("on")) addToPlaylistObserve(list, id) else removeFromPlaylistObserve(list, id) }.ignoreElements().blockingAwait() }
            true
        }
        "retry" -> { youtube.switchNextClientNow(); true }
        else -> throw Trouble("unknown", "This core doesn't know \"$call\"")
    }

    /** Something that only works for someone who's signed in. */
    private fun <T> own(ask: () -> T): T {
        account.required()
        try { return ask() } catch (e: IllegalStateException) {
            // SmartTube's way of saying that YouTube refused. That's not the core's fault.
            throw if (refused(e) || kindOf(e) != "broken") e else Trouble("empty", "YouTube didn't answer")
        }
    }

    private fun mine(ask: () -> MediaGroup?): JSONObject = group(own(ask) ?: throw Trouble("empty", "YouTube didn't answer"))

    private fun topic(name: String): List<MediaGroup> = youtube.contentService.run {
        firstPage(when (name) {
            "trending" -> trendingObserve; "music" -> musicObserve; "gaming" -> gamingObserve; "news" -> newsObserve; "sports" -> sportsObserve; "live" -> liveObserve
            else -> throw Trouble("unknown", "This core doesn't know the topic \"$name\"")
        })
    }
    /** SmartTube would go on through page after page. */
    private fun firstPage(all: Observable<List<MediaGroup>>): List<MediaGroup> = all.filter { page -> page.any { it != null && !it.isEmpty } }.blockingFirst(emptyList())

    private fun engine(): Boolean = com.eclipsesource.v8.V8.createV8Runtime().let { v8 -> try { v8.executeIntegerScript("[20, 22].reduce((a, b) => a + b)") == 42 } finally { v8.close() } }

    /**
     * Where to play a video from. YouTube answers each kind of player (client) differently, and SmartTube stops at the
     * first that gives anything. Some only give one small 360p file, so the others are asked until one has every size.
     * SmartTube starts with that one the next time.
     */
    private fun video(id: String): JSONObject {
        var info: MediaItemFormatInfo? = null; var small: JSONObject? = null
        val until = System.currentTimeMillis() + 8_000
        val asked = mutableSetOf<Any?>()
        while (true) {
            info = youtube.mediaItemService.getFormatInfo(id)
            // SmartTube has already asked all of them when nothing plays, and it's back at the start when one comes again.
            if (info == null || info.isUnplayable || !asked.add(info.clientInfo)) break
            val play = info.play()
            if (play == null) { youtube.switchNextClientNow(); continue }
            val answer = JSONObject().put("id", id).put("title", info.title).put("author", info.author).put("channelId", info.channelId).put("description", info.description)
                .put("live", info.isLive).put("durationMs", info.mediaDurationMs).put("expiresAt", info.streamsExpireTimeMs).put("client", info.clientInfo?.clientName).put("play", play)
                .put("subtitles", JSONArray(info.subtitles.orEmpty().mapNotNull { s -> s?.baseUrl?.let { JSONObject().put("url", it).put("name", s.name).put("language", s.languageCode).put("mime", s.mimeType) } }))
            // They're for a finger on the line, so a video without them plays all the same.
            if (!info.isLive) try { answer.put("previews", previews(info.createStoryboard(), info.mediaDurationMs)) } catch (_: RuntimeException) { }
            if (play.getString("kind") != "file") return answer
            if (small == null) small = answer
            if (System.currentTimeMillis() > until) break
            youtube.switchNextClientNow()
        }
        return small ?: throw Trouble(if (info?.containsSabrFormats() == true) "sabr" else "unplayable", info?.playabilityReason?.ifBlank { null } ?: "YouTube didn't give anything to play")
    }

    /** Little pictures of the whole video, many on each sheet, or null when YouTube made none. */
    internal fun previews(board: MediaItemStoryboard?, lengthMs: Long): JSONObject? {
        // Its size has to be asked for first.
        val size = board?.groupSize ?: return null; val sheet = size.durationEachMS.toLong() * size.rowCount * size.colCount
        if (sheet <= 0 || lengthMs <= 0) return null
        return JSONObject().put("eachMs", size.durationEachMS).put("width", size.width).put("height", size.height).put("rows", size.rowCount).put("columns", size.colCount)
            .put("sheets", JSONArray((0..((lengthMs - 1) / sheet).toInt().coerceAtMost(2_000)).map(board::getGroupUrl)))
    }

    private fun MediaItemFormatInfo.play(): JSONObject? {
        fun at(kind: String, url: String?) = url?.takeIf { it.isNotBlank() }?.let { JSONObject().put("kind", kind).put("url", it) }
        if (isUnplayable) return null
        if (isLive) return at("hls", hlsManifestUrl) ?: at("dash", dashManifestUrl)
        if (containsDashFormats()) createMpdStream()?.use { it.readBytes().decodeToString() }?.takeIf { it.isNotBlank() }?.let { return JSONObject().put("kind", "manifest").put("manifest", it).put("sabr", sabr()) }
        return at("hls", hlsManifestUrl) ?: at("dash", dashManifestUrl) ?: onlySabr() ?: at("file", createUrlList()?.firstOrNull())
    }

    /** What's needed to ask YouTube for parts of the video, its newer way of streaming, or null when it doesn't offer that. */
    private fun MediaItemFormatInfo.sabr(): JSONObject? {
        val url = serverAbrStreamingUrl?.ifBlank { null } ?: return null; val config = videoPlaybackUstreamerConfig?.ifBlank { null } ?: return null; val c = clientInfo ?: return null
        val formats = adaptiveFormats.orEmpty().mapNotNull { f ->
            val end = f?.index?.substringAfter('-')?.toLongOrNull() ?: return@mapNotNull null
            JSONObject().put("itag", f.iTag?.toIntOrNull() ?: return@mapNotNull null).put("lmt", f.lmt?.toLongOrNull() ?: return@mapNotNull null).put("clen", f.clen?.toLongOrNull() ?: return@mapNotNull null)
                .put("xtags", f.xtags?.ifBlank { null }).put("mime", f.mimeType).put("head", end + 1)
        }
        if (formats.isEmpty()) return null
        return JSONObject().put("url", url).put("config", config).put("token", poToken?.ifBlank { null }).put("formats", JSONArray(formats))
            .put("client", JSONObject().put("name", c.clientName).put("version", c.clientVersion).put("osName", c.osName).put("osVersion", c.osVersion).put("userAgent", c.userAgent))
    }

    /** Its tracks have no links. In the manifest they get ones that only say which track it is. */
    private fun MediaItemFormatInfo.onlySabr(): JSONObject? {
        if (!containsSabrFormats()) return null
        val sabr = sabr() ?: return null
        adaptiveFormats.forEach { f -> if (f.url.isNullOrBlank()) (f as? YouTubeMediaFormat)?.url = "https://sabr.invalid/?itag=${f.iTag}&lmt=${f.lmt}&clen=${f.clen}" }
        return createMpdStream()?.use { it.readBytes().decodeToString() }?.takeIf { it.isNotBlank() }?.let { JSONObject().put("kind", "sabr").put("manifest", it).put("sabr", sabr) }
    }

    private fun about(id: String): JSONObject {
        val m = again { youtube.mediaItemService.getMetadata(id) ?: throw Trouble("empty", "YouTube said nothing about this video") }
        return JSONObject().put("title", m.title).put("author", m.author).put("authorImage", m.authorImageUrl).put("channelId", m.channelId).put("description", m.description)
            .put("views", m.viewCount).put("published", m.publishedDate).put("likes", m.likeCount).put("subscribers", m.subscriberCount).put("next", groups(m.suggestions))
            .put("liked", m.likeStatus).put("comments", m.commentsKey).put("subscribed", m.isSubscribed)
            .put("upNext", m.nextVideo?.let(::item))
            .put("chapters", JSONArray(m.chapters.orEmpty().filterNotNull().filter { it.title != null }.map { JSONObject().put("title", it.title).put("startMs", it.startTimeMs).put("image", it.cardImageUrl) }))
    }

    /** What SponsorBlock's users marked in a video: parts to skip, by what they are. */
    private fun segments(id: String) = JSONArray(youtube.mediaItemService.getSponsorSegments(id, SEGMENTS).orEmpty().filterNotNull()
        .filter { (it.action == null || it.action == SponsorSegment.ACTION_SKIP) && it.endMs > it.startMs }
        .map { JSONObject().put("startMs", it.startMs).put("endMs", it.endMs).put("kind", it.category) })

    /** [key] comes with a video, a page of comments or a comment that has replies. */
    private fun comments(key: String): JSONObject {
        val g = try { youtube.commentsService.getCommentsObserve(key).blockingIterable().firstOrNull() } catch (e: Exception) { if (kindOf(e) == "broken") null else throw e }
        return JSONObject().put("next", (g ?: throw Trouble("empty", "YouTube didn't answer")).nextCommentsKey).put("items", JSONArray(g.comments.orEmpty().filterNotNull().filter { it.message != null }.map {
            JSONObject().put("id", it.id).put("author", it.authorName).put("image", it.authorPhoto).put("text", it.message).put("date", it.publishedDate).put("likes", it.likeCount).put("replies", it.replyCount).put("list", if (it.replyCount == null) null else it.nestedCommentsKey)
        }))
    }

    /** YouTube's feeds often don't answer. Those channels' own pages have the same videos. */
    private fun feed(channels: List<String>): JSONObject {
        val got = youtube.contentService.getRssFeed(*channels.toTypedArray())?.let(::group)?.getJSONArray("items") ?: JSONArray()
        val all = (0 until got.length()).mapTo(ArrayList(), got::getJSONObject); val there = all.mapTo(HashSet()) { it.optString("channel") }
        val missing = channels.filter { it !in there }.ifEmpty { return JSONObject().put("items", got) }
        val pool = Executors.newFixedThreadPool(minOf(missing.size, 6)); var trouble: Throwable? = null
        try { missing.map { id -> pool.submit(Callable { profile.newest(id) }) }.forEach { f -> try { all += f.get() } catch (e: ExecutionException) { trouble = e.cause } } } finally { pool.shutdown() }
        if (all.isEmpty()) trouble?.let { throw it }
        return JSONObject().put("items", JSONArray(all.sortedByDescending { it.optLong("published") }))
    }

    private fun groups(all: List<MediaGroup?>?) = JSONArray(all.orEmpty().filterNotNull().filter { !it.isEmpty }.map(::group))
    private fun group(g: MediaGroup) = JSONObject().put("title", g.title).put("items", JSONArray(g.mediaItems.orEmpty().filterNotNull().mapNotNull(::item))).apply {
        if (g.nextPageKey != null) put("list", synchronized(lists) { "${++given}".also { lists[it] = g } })
    }
    private fun item(i: MediaItem): JSONObject? {
        if (i.videoId == null && i.channelId == null && i.playlistId == null) return null
        return JSONObject().put("video", i.videoId).put("channel", i.channelId).put("playlist", i.playlistId).put("title", i.title ?: return null).put("about", i.secondTitle?.toString()).put("author", i.author)
            .put("image", i.cardImageUrl).put("badge", i.badgeText).put("durationMs", i.durationMs).put("live", i.isLive).put("short", i.isShorts).put("watched", i.percentWatched).apply { if (i.publishedDate > 0) put("published", i.publishedDate) }
    }
}

private val SEGMENTS = setOf("sponsor", "selfpromo", "interaction", "intro", "outro", "preview", "filler", "music_offtopic")

internal class Trouble(val kind: String, message: String) : Exception(message)

private fun causes(e: Throwable) = generateSequence(e) { it.cause.takeIf { c -> c !== it } }.take(8)

/** "broken" is what counts against a new core: its code failed, not the connection or the video. */
internal fun kindOf(e: Throwable): String = causes(e).firstNotNullOfOrNull {
    when (it) {
        is Trouble -> it.kind
        is IOException -> "offline"
        else -> null
    }
} ?: "broken"

/** Addresses can hold private keys, so they never leave in a message. */
internal fun messageOf(e: Throwable) = (causes(e).last().let { it.message ?: it.javaClass.simpleName }).replace(Regex("https?://\\S+"), "…").take(300)

/** The channel that's named inside one of YouTube's page keys. They're packed in each other, each as text of its own. */
internal fun channelIn(key: String, depth: Int = 0): String? {
    val open = runCatching { String(java.util.Base64.getUrlDecoder().decode(java.net.URLDecoder.decode(key, "UTF-8").replace('+', '-').replace('/', '_').trimEnd('=')), Charsets.ISO_8859_1) }.getOrNull() ?: return null
    // 24 long, and it says so in front.
    Regex("\u0018(UC[\\w-]{22})").find(open)?.let { return it.groupValues[1] }
    return if (depth > 3) null else Regex("[\\w%=-]{30,}").findAll(open).firstNotNullOfOrNull { m -> channelIn(m.value, depth + 1) ?: channelIn(m.value.drop(1), depth + 1) }
}
