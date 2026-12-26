package app.materialbox.tube.core

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Base64

/** Shorts to swipe through, the way YouTube's website gets them: no account needed. SmartTube asks once more for each of them, which takes too long here. */
internal class Shorts(private val ask: (String, JSONObject) -> JSONObject = ::web) {
    /** Ones like [like], or just any. */
    fun first(like: String?): JSONObject {
        if (like != null) return more(startingWith(like))
        val all = ask("reel/reel_item_watch", JSONObject().put("disablePlayerResponse", true).put("inputType", "REEL_WATCH_INPUT_TYPE_SEEDLESS").put("params", "CA8%3D"))
        val one = all.optJSONObject("replacementEndpoint")?.optJSONObject("reelWatchEndpoint")
        val key = all.next() ?: throw Trouble("empty", "YouTube has no Shorts right now")
        val page = more(key)
        return if (one == null) page else page.put("items", JSONArray(listOfNotNull(item(one)) + page.getJSONArray("items").objects()))
    }

    fun more(key: String): JSONObject {
        val all = ask("reel/reel_watch_sequence", JSONObject().put("sequenceParams", key))
        val items = all.optJSONArray("entries").objects().mapNotNull { it.optJSONObject("command")?.optJSONObject("reelWatchEndpoint") }.filter { !it.has("adClientParams") }.mapNotNull(::item)
        return JSONObject().put("items", JSONArray(items)).put("list", all.next())
    }

    /** Its title and channel aren't in here. They come with "about", like any video's. */
    private fun item(o: JSONObject): JSONObject? {
        val id = o.optString("videoId").ifEmpty { return null }
        return JSONObject().put("video", id).put("title", "").put("image", o.picture() ?: "https://i.ytimg.com/vi/$id/frame0.jpg").put("short", true)
    }

    private fun JSONObject.next(): String? = listOf("sequenceContinuation", "continuation").firstNotNullOfOrNull { optString(it).ifEmpty { null } } ?: optJSONObject("continuationEndpoint")?.token()

    companion object {
        /** YouTube packs the video a feed starts from like this. */
        fun startingWith(id: String): String = URLEncoder.encode(Base64.getEncoder().encodeToString(byteArrayOf(10, id.length.toByte()) + id.encodeToByteArray() + byteArrayOf(42, 2, 24, 6)), "UTF-8")

        /** Which channel an address such as youtube.com/@name belongs to. */
        fun channelAt(url: String, ask: (String, JSONObject) -> JSONObject = ::web): String =
            ask("navigation/resolve_url", JSONObject().put("url", url)).optJSONObject("endpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")?.takeIf { it.startsWith("UC") } ?: throw Trouble("empty", "YouTube doesn't know that channel")
    }
}
