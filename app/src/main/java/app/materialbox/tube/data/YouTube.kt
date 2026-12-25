package app.materialbox.tube.data

import app.materialbox.tube.core.Core
import app.materialbox.tube.core.CoreTrouble
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/** Something in a list: a video, a channel or a playlist, by which of the first three it has. */
@Serializable
data class Item(
    val video: String? = null, val channel: String? = null, val playlist: String? = null,
    val title: String, val about: String? = null, val image: String? = null, val badge: String? = null,
    val durationMs: Long = 0, val live: Boolean = false, val short: Boolean = false, val watched: Int = -1,
)

/** [list] is there when it goes on. */
@Serializable
data class Group(val title: String? = null, val items: List<Item> = emptyList(), val list: String? = null)

@Serializable
data class About(
    val title: String? = null, val author: String? = null, val authorImage: String? = null, val description: String? = null,
    val views: String? = null, val published: String? = null, val likes: String? = null, val subscribers: String? = null, val next: List<Group> = emptyList(),
    val upNext: Item? = null, val chapters: List<Chapter> = emptyList(),
)

@Serializable
data class Chapter(val title: String, val startMs: Long, val image: String? = null)

/** Part of a video that SponsorBlock's users marked; [kind] is one of [Part]'s ids. */
@Serializable
data class Segment(val startMs: Long, val endMs: Long, val kind: String)

@Serializable
data class Video(val id: String, val title: String? = null, val author: String? = null, val live: Boolean = false, val durationMs: Long = 0, val expiresAt: Long = 0, val play: Play, val subtitles: List<Subtitle> = emptyList()) {
    /** "manifest" comes as text in [manifest]; "hls", "dash" and "file" are at [url]. */
    @Serializable data class Subtitle(val url: String, val name: String? = null, val language: String? = null, val mime: String? = null)
    @Serializable data class Play(val kind: String, val url: String? = null, val manifest: String? = null)
}

/** YouTube, as the core tells it. */
class YouTube(private val core: suspend () -> Core) {
    suspend fun search(text: String): List<Group> = ask("search", ListSerializer(Group.serializer()), "text" to JsonPrimitive(text))
    suspend fun tags(text: String): List<String> = ask("tags", ListSerializer(String.serializer()), "text" to JsonPrimitive(text))
    suspend fun more(list: String): Group = ask("more", Group.serializer(), "list" to JsonPrimitive(list))
    suspend fun video(id: String): Video = ask("video", Video.serializer(), "id" to JsonPrimitive(id))
    suspend fun about(id: String): About = ask("about", About.serializer(), "id" to JsonPrimitive(id))

    suspend fun segments(id: String): List<Segment> = ask("segments", ListSerializer(Segment.serializer()), "id" to JsonPrimitive(id))

    private suspend fun <T> ask(call: String, form: DeserializationStrategy<T>, vararg arguments: Pair<String, JsonElement>): T {
        val answer = core().call(call, *arguments)
        return runCatching { Core.json.decodeFromJsonElement(form, answer) }.getOrElse { throw CoreTrouble("broken", "The core's answer couldn't be read") }
    }
}

/** What to tell someone about it. */
fun trouble(e: Throwable): String = when ((e as? CoreTrouble)?.kind) {
    "offline" -> "Can't reach YouTube. Check your connection."
    "sabr" -> "YouTube only offers this video in a format MB Tube can't play yet."
    "unplayable", "empty" -> e.message ?: "This video can't be played"
    else -> "Something went wrong with YouTube. Try again."
}
