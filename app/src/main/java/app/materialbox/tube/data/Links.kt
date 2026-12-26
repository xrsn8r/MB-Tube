package app.materialbox.tube.data

import java.net.URLDecoder

/** What an address of YouTube's leads to. */
sealed interface Link {
    /** [list] is the playlist it was opened from. */
    data class Watch(val id: String, val atMs: Long? = null, val list: String? = null) : Link
    data class Short(val id: String) : Link
    data class Playlist(val id: String) : Link
    /** [id] is only there when the address has it; one with a name has to be looked up. */
    data class Maker(val url: String, val id: String? = null) : Link
}

private val ADDRESS = Regex("(?<![\\w.@/-])(?:https?://)?((?:[a-z0-9-]+\\.)?(?:youtube(?:-nocookie)?\\.com|youtu\\.be))/([^\\s<>\"#]*)", RegexOption.IGNORE_CASE)
private val VIDEO = Regex("[\\w-]{11}")
private val TIME = Regex("(?:(\\d+)h)?(?:(\\d+)m)?(?:(\\d+)s?)?")

/** The first of YouTube's addresses in [text], which can be a whole message that somebody shared. */
fun linkIn(text: String): Link? = ADDRESS.findAll(text).firstNotNullOfOrNull { read(it.groupValues[1].lowercase(), it.groupValues[2]) }

private fun read(host: String, rest: String): Link? {
    val path = rest.substringBefore('?').split('/').filter { it.isNotEmpty() }
    val asked = rest.substringAfter('?', "").split('&').filter { '=' in it }.associate { it.substringBefore('=') to runCatching { URLDecoder.decode(it.substringAfter('='), "UTF-8") }.getOrDefault("") }
    // YouTube makes up its mixes for each person, so they can't be opened as a list.
    val list = asked["list"]?.takeIf { it.isNotEmpty() && !it.startsWith("RD") }
    fun watch(id: String?) = id?.let(VIDEO::matchAt0)?.let { Link.Watch(it, time(asked["t"] ?: asked["start"] ?: asked["time_continue"]), list) }
    if (host.endsWith("youtu.be")) return watch(path.firstOrNull())
    val first = path.firstOrNull().orEmpty()
    return when {
        first == "watch" -> watch(asked["v"] ?: path.getOrNull(1)) ?: list?.let(Link::Playlist)
        first == "shorts" -> path.getOrNull(1)?.let(VIDEO::matchAt0)?.let(Link::Short)
        first == "live" || first == "embed" || first == "v" -> watch(path.getOrNull(1))
        first == "playlist" -> list?.let(Link::Playlist)
        first == "channel" -> path.getOrNull(1)?.takeIf { it.startsWith("UC") }?.let { Link.Maker("https://www.youtube.com/channel/$it", it) }
        first.startsWith("@") -> Link.Maker("https://www.youtube.com/$first")
        first == "c" || first == "user" -> path.getOrNull(1)?.let { Link.Maker("https://www.youtube.com/$first/$it") }
        else -> null
    }
}

private fun Regex.matchAt0(text: String) = matchAt(text, 0)?.value

/** "90", "90s" or "1h2m3s". */
private fun time(text: String?): Long? = text?.let(TIME::matchEntire)?.groupValues?.drop(1)?.map { it.toLongOrNull() ?: 0 }?.let { (h, m, s) -> ((h * 60 + m) * 60 + s) * 1_000 }?.takeIf { it > 0 }
