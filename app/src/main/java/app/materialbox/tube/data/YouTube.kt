package app.materialbox.tube.data

import android.provider.Settings
import androidx.media3.common.C
import app.materialbox.tube.core.Core
import app.materialbox.tube.core.CoreTrouble
import app.materialbox.tube.ui.Playlist
import app.materialbox.tube.ui.You
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/** Something in a list: a video, a channel or a playlist, by which of the first three it has. */
@Serializable
data class Item(
    val video: String? = null, val channel: String? = null, val playlist: String? = null,
    val title: String, val about: String? = null, val image: String? = null, val badge: String? = null,
    val durationMs: Long = 0, val live: Boolean = false, val short: Boolean = false, val watched: Int = -1,
    /** When it came out, if YouTube told it exactly. */
    val published: Long? = null,
    /** How to open a followed channel when YouTube doesn't say which one it is. */
    val key: String? = null, /** A followed channel with something new. */ val fresh: Boolean = false,
    val post: Post? = null,
    /** When it was watched here. */ val seen: Long? = null,
)

/** [list] is there when it goes on. */
@Serializable
data class Group(val title: String? = null, val items: List<Item> = emptyList(), val list: String? = null)

@Serializable
data class About(
    val title: String? = null, val author: String? = null, val authorImage: String? = null, val description: String? = null,
    val channelId: String? = null, val views: String? = null, val published: String? = null, val likes: String? = null, val subscribers: String? = null, val next: List<Group> = emptyList(),
    /** 1 for a like, 2 for a dislike. */
    val liked: Int = 0,
    /** Whether the account follows the channel. Only a yes is certain. */
    val subscribed: Boolean = false,
    /** Where its comments start; null when it has none. */
    val comments: String? = null,
    val upNext: Item? = null, val chapters: List<Chapter> = emptyList(),
)

@Serializable
data class Chapter(val title: String, val startMs: Long, val image: String? = null)

/** Part of a video that SponsorBlock's users marked; [kind] is one of [Part]'s ids. */
@Serializable
data class Segment(val startMs: Long, val endMs: Long, val kind: String)

@Serializable
data class Video(val id: String, val title: String? = null, val author: String? = null, val live: Boolean = false, val durationMs: Long = 0, val expiresAt: Long = 0, val play: Play, val subtitles: List<Subtitle> = emptyList(), /** From cores since December 2026. */ val previews: Previews? = null) {
    /** "manifest" comes as text in [manifest]; "hls", "dash" and "file" are at [url]. */
    @Serializable data class Subtitle(val url: String, val name: String? = null, val language: String? = null, val mime: String? = null)
    /** With [sabr] it can also be had that way; for the kind "sabr" that's the only way, and [manifest] is about its tracks. */
    @Serializable data class Play(val kind: String, val url: String? = null, val manifest: String? = null, val sabr: Sabr? = null)

    /** What's needed to ask for parts of a video (see the player's Sabr). */
    @Serializable data class Sabr(val url: String, val config: String, val token: String? = null, val client: Client, val formats: List<Format>) {
        @Serializable data class Client(val name: String, val version: String? = null, val osName: String? = null, val osVersion: String? = null, val userAgent: String? = null)
        /** [head] is how many bytes come before the video itself. */
        @Serializable data class Format(val itag: Int, val lmt: Long, val xtags: String? = null, val clen: Long, val mime: String, val head: Long) { val sound get() = mime.startsWith("audio") }
    }
}

/** Little pictures of a whole video, many on each of the [sheets], row by row. */
@Serializable
data class Previews(val eachMs: Long, val width: Int, val height: Int, val rows: Int, val columns: Int, val sheets: List<String>) {
    /** Which sheet has the picture for a moment, and where on it. */
    class Spot(val sheet: String, val column: Int, val row: Int)
    fun at(ms: Long): Spot? {
        val each = rows * columns; if (eachMs <= 0 || each <= 0) return null
        val n = ms.coerceAtLeast(0) / eachMs; val on = (n % each).toInt()
        return Spot(sheets.getOrNull((n / each).toInt()) ?: return null, on % columns, on / columns)
    }
}

/** An account, or a channel that belongs to it. */
@Serializable
data class Account(val name: String = "YouTube", val about: String? = null, val image: String? = null, val on: Boolean = false)

@Serializable data class Code(val code: String)
@Serializable internal data class Found(val id: String)
@Serializable data class Signing(val waiting: Boolean, val accounts: List<Account> = emptyList())
/** A playlist a video can be put in; [on] when it's in there. */
@Serializable data class Save(val id: String, val title: String = "Playlist", val on: Boolean = false)

/** [replies] is written out, such as "12 replies"; they're at [list]. */
@Serializable
data class Comment(val id: String? = null, val author: String? = null, val image: String? = null, val text: String = "", val date: String? = null, val likes: String? = null, val replies: String? = null, val list: String? = null)
@Serializable data class CommentPage(val items: List<Comment> = emptyList(), val next: String? = null)

/** YouTube, as the core tells it. */
class YouTube(private val core: suspend () -> Core) {
    suspend fun search(text: String): List<Group> = ask("search", ListSerializer(Group.serializer()), "text" to JsonPrimitive(text))
    suspend fun tags(text: String): List<String> = ask("tags", ListSerializer(String.serializer()), "text" to JsonPrimitive(text))
    suspend fun more(list: String): Group = ask("more", Group.serializer(), "list" to JsonPrimitive(list))
    suspend fun video(id: String): Video = ask("video", Video.serializer(), "id" to JsonPrimitive(id))
    suspend fun about(id: String): About = ask("about", About.serializer(), "id" to JsonPrimitive(id))

    suspend fun segments(id: String): List<Segment> = ask("segments", ListSerializer(Segment.serializer()), "id" to JsonPrimitive(id))

    /** "gaming", "news", "sports" or "live". The others need an account. */
    suspend fun topic(name: String): List<Group> = ask("topic", ListSerializer(Group.serializer()), "name" to JsonPrimitive(name))
    /** Everything on a channel's page, in the parts YouTube shows. */
    suspend fun channel(id: String): List<Group> = ask("channel", ListSerializer(Group.serializer()), "id" to JsonPrimitive(id))
    /** A channel's picture and how many follow it, which its own page doesn't tell. */
    suspend fun card(id: String, title: String): Item? = search(title).flatMap { it.items }.firstOrNull { it.video == null && it.channel == id }
    suspend fun profile(id: String): Profile = ask("profile", Profile.serializer(), "id" to JsonPrimitive(id))
    suspend fun profileAbout(key: String): ProfileAbout = ask("profileAbout", ProfileAbout.serializer(), "key" to JsonPrimitive(key))
    suspend fun profileTab(id: String, key: String, text: String? = null): ProfilePage = ask("profileTab", ProfilePage.serializer(), "id" to JsonPrimitive(id), "key" to JsonPrimitive(key), "text" to JsonPrimitive(text.orEmpty()))
    suspend fun profileMore(key: String): ProfilePage = ask("profileMore", ProfilePage.serializer(), "key" to JsonPrimitive(key))
    /** The newest videos of these channels together. */
    suspend fun feed(channels: List<String>): Group = ask("feed", Group.serializer(), "channels" to JsonArray(channels.map(::JsonPrimitive)))

    /** Shorts to swipe through: ones like the video [like], or just any. */
    suspend fun shorts(like: String? = null): Group = ask("shorts", Group.serializer(), "like" to JsonPrimitive(like.orEmpty()))
    suspend fun moreShorts(list: String): Group = ask("shorts", Group.serializer(), "list" to JsonPrimitive(list))
    /** The id of the channel at an address such as youtube.com/@name. */
    suspend fun channelAt(url: String): String = ask("channelAt", Found.serializer(), "url" to JsonPrimitive(url)).id

    suspend fun comments(key: String): CommentPage = ask("comments", CommentPage.serializer(), "key" to JsonPrimitive(key))
    suspend fun page(key: String): Group = ask("page", Group.serializer(), "key" to JsonPrimitive(key))

    // The rest needs an account.

    suspend fun signIn(): String = ask("signIn", Code.serializer()).code
    suspend fun signing(): Signing = ask("signing", Signing.serializer())
    suspend fun stopSignIn() { core().call("stopSignIn") }
    suspend fun accounts(): List<Account> = ask("accounts", ListSerializer(Account.serializer()))
    suspend fun useAccount(at: Int): List<Account> = ask("useAccount", ListSerializer(Account.serializer()), "at" to JsonPrimitive(at))
    suspend fun signOut() { core().call("signOut") }

    suspend fun recommended(): Group = ask("recommended", Group.serializer())
    suspend fun subscriptions(): Group = ask("subscriptions", Group.serializer())
    suspend fun channels(): Group = ask("channels", Group.serializer())
    suspend fun history(): Group = ask("history", Group.serializer())
    suspend fun playlists(): Group = ask("playlists", Group.serializer())
    suspend fun playlist(id: String): List<Group> = ask("playlist", ListSerializer(Group.serializer()), "id" to JsonPrimitive(id))
    suspend fun subscribe(id: String, on: Boolean) { core().call("subscribe", "id" to JsonPrimitive(id), "on" to JsonPrimitive(on)) }
    suspend fun like(id: String, to: Int, from: Int) { core().call("like", "id" to JsonPrimitive(id), "to" to JsonPrimitive(to), "from" to JsonPrimitive(from)) }
    suspend fun watched(id: String, atMs: Long) { core().call("watched", "id" to JsonPrimitive(id), "atMs" to JsonPrimitive(atMs)) }
    suspend fun saves(id: String): List<Save> = ask("saves", ListSerializer(Save.serializer()), "id" to JsonPrimitive(id))
    suspend fun save(id: String, list: String, on: Boolean) { core().call("save", "id" to JsonPrimitive(id), "list" to JsonPrimitive(list), "on" to JsonPrimitive(on)) }

    private suspend fun <T> ask(call: String, form: DeserializationStrategy<T>, vararg arguments: Pair<String, JsonElement>): T {
        val answer = core().call(call, *arguments)
        return runCatching { Core.json.decodeFromJsonElement(form, answer) }.getOrElse { throw CoreTrouble("broken", "The core's answer couldn't be read") }
    }
}

/** What to tell someone about it. */
fun trouble(e: Throwable): String = when ((e as? CoreTrouble)?.kind) {
    "offline" -> "Can't reach YouTube. Check your connection."
    "sabr" -> "YouTube only offers this video in a format MB Tube can't play yet."
    "signedOut" -> "You're signed out of YouTube. Sign in again under You."
    "unknown" -> "This needs a newer YouTube core. Check for one in Settings."
    "unplayable", "empty" -> e.message ?: "This video can't be played"
    else -> "Something went wrong with YouTube. Try again."
}

private val GAP = Regex("[\\s\\p{Z}\\p{C}]*[•·][\\s\\p{Z}\\p{C}]*|[\\s\\p{Z}\\p{C}]{2,}")
private val COUNT = Regex("[\\d.,]+[KMB]?")

/** The line under a title: who made it, how often it was watched and when it came out. */
fun Item.line(now: Long = System.currentTimeMillis()): String? {
    val parts = about?.split(GAP)?.filter { it.isNotBlank() }?.map { if (COUNT.matches(it)) "$it views" else it } ?: return null
    // With an exact time, the last part is that same day written out.
    return (if (published != null && parts.size > 1) parts.dropLast(1) + ago(published, now) else parts).joinToString(" · ").ifBlank { null }
}

fun ago(then: Long, now: Long): String {
    val minutes = (now - then) / 60_000; val days = minutes / 1440
    fun n(n: Long, what: String) = "$n $what${if (n == 1L) "" else "s"} ago"
    return when { minutes < 1 -> "just now"; minutes < 60 -> n(minutes, "minute"); days < 1 -> n(minutes / 60, "hour"); days < 7 -> n(days, "day"); days < 30 -> n(days / 7, "week"); days < 365 -> n(days / 30, "month"); else -> n(days / 365, "year") }
}

/** The day it came out, as YouTube writes it. */
fun About.day(): String? = published?.removePrefix("Published on ")?.trim()?.ifEmpty { null }

private val DAY = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
private val UNITS = Regex("(\\d+) (minute|hour|day|week|month|year)s? ago")

/** How long ago that was, as short as it gets: "4mo ago". */
fun About.age(now: Long = System.currentTimeMillis()): String? {
    val day = day() ?: return null
    val then = runCatching { LocalDate.parse(day, DAY).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull()
    val told = if (then == null) day else if (now - then < 86_400_000) "today" else ago(then, now)
    return UNITS.replace(told) { m -> m.groupValues[1] + when (m.groupValues[2]) { "minute" -> "min"; "month" -> "mo"; else -> m.groupValues[2].take(1) } + " ago" }
}
