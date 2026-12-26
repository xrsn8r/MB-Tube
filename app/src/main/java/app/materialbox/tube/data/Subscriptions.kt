package app.materialbox.tube.data

import app.materialbox.tube.attempt
import app.materialbox.tube.core.Core
import app.materialbox.tube.core.CoreTrouble
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class Channel(val id: String, val title: String, val image: String? = null)

@Serializable
data class News(val at: Long = 0, val videos: List<Item> = emptyList())

data class NewsState(val loading: Boolean = false, val trouble: String? = null)

/** The channels someone follows, and their newest videos. Kept on this phone. */
class Subscriptions(folder: File, private val youtube: YouTube, private val scope: CoroutineScope) {
    private val channels = Kept(File(folder, "channels.json"), ListSerializer(Channel.serializer()), emptyList(), scope)
    private val kept = Kept(File(folder, "news.json"), News.serializer(), News(), scope)
    val all: StateFlow<List<Channel>> = channels.state
    /** May still have videos of channels that aren't followed any more. */
    val news: StateFlow<News> = kept.state
    private val _state = MutableStateFlow(NewsState())
    val state: StateFlow<NewsState> = _state
    private val pictured = HashSet<String>()

    fun has(id: String) = all.value.any { it.id == id }

    fun toggle(channel: Channel) {
        if (has(channel.id)) { channels.change { l -> l.filter { it.id != channel.id } }; kept.change { n -> n.copy(videos = n.videos.filter { it.channel != channel.id }) } }
        else { add(listOf(channel)); scope.launch { attempt { fetch(listOf(channel.id)) } } }
    }

    /** How many of them are new. */
    fun add(some: List<Channel>): Int {
        val before = all.value.size
        channels.change { l -> (l + some).distinctBy { it.id }.sortedBy { it.title.lowercase() } }
        return all.value.size - before
    }

    /** Unless it was done a moment ago. */
    fun refresh(manual: Boolean = false) {
        if (_state.value.loading || all.value.isEmpty() || !manual && System.currentTimeMillis() - news.value.at < 15 * 60_000) return
        _state.value = NewsState(loading = true)
        scope.launch {
            var found = false; var trouble: Throwable? = null
            // SmartTube asks for a whole group at once, so a long list is split up.
            for (some in all.value.map { it.id }.chunked(GROUP)) attempt { fetch(some) }.fold({ if (it) found = true }, { trouble = it })
            if (found) kept.change { it.copy(at = System.currentTimeMillis()) }
            _state.value = NewsState(trouble = if (found) null else trouble(trouble ?: CoreTrouble("offline", "")))
            pictures()
        }
    }

    private suspend fun fetch(ids: List<String>): Boolean {
        val new = youtube.feed(ids).items.filter { it.video != null }
        kept.change { n -> n.copy(videos = merge(n.videos, new)) }
        return new.isNotEmpty()
    }

    /** Channels from a file come without a picture. A few at a time, so YouTube isn't asked for hundreds. */
    private suspend fun pictures() {
        for (c in all.value.filter { it.image == null && it.id !in pictured }.take(8)) { pictured += c.id; attempt { youtube.card(c.id, c.title) }.getOrNull()?.image?.let { picture(c.id, it) } }
    }

    fun picture(id: String, image: String) = channels.change { l -> l.map { if (it.id == id) it.copy(image = image) else it } }

    companion object {
        private const val GROUP = 40

        /** A channel that gave no answer this time keeps what it had. */
        fun merge(old: List<Item>, new: List<Item>): List<Item> {
            val answered = new.mapTo(HashSet()) { it.channel }
            return (new + old.filter { it.channel !in answered }).distinctBy { it.video }.sortedByDescending { it.published ?: 0 }.take(400)
        }

        /** From Google Takeout (the zip or its subscriptions.csv), or an export of NewPipe and apps like it. */
        fun read(from: InputStream): List<Channel> {
            val input = BufferedInputStream(from); input.mark(4); val zip = input.read() == 'P'.code && input.read() == 'K'.code; input.reset()
            if (!zip) return parse(input.readAtMost())
            return ZipInputStream(input).let { z -> generateSequence { z.nextEntry }.filter { it.name.endsWith(".csv", true) || it.name.endsWith(".json", true) }.map { parse(z.readAtMost()) }.maxByOrNull { it.size }.orEmpty() }
        }

        private fun InputStream.readAtMost(): String {
            val out = java.io.ByteArrayOutputStream(); val part = ByteArray(64 * 1024)
            while (out.size() < 8_000_000) { val n = read(part); if (n < 0) break; out.write(part, 0, n) }
            return out.toString("UTF-8")
        }

        private val ID = Regex("UC[\\w-]{22}")
        fun parse(text: String): List<Channel> = (if (text.trimStart('\uFEFF', ' ', '\n', '\r').startsWith("{")) runCatching {
            Core.json.parseToJsonElement(text.trimStart('\uFEFF')).jsonObject["subscriptions"]!!.jsonArray.mapNotNull { s ->
                val o = s.jsonObject; val id = ID.find(o["url"]?.jsonPrimitive?.content.orEmpty())?.value ?: return@mapNotNull null
                Channel(id, o["name"]?.jsonPrimitive?.content.orEmpty().ifBlank { "Channel" })
            }
        }.getOrDefault(emptyList()) else text.lineSequence().mapNotNull { line ->
            val cells = line.trimStart('\uFEFF').split(',', limit = 3)
            if (cells.size < 3 || !ID.matches(cells[0].trim())) null else Channel(cells[0].trim(), cells[2].trim().removeSurrounding("\"").replace("\"\"", "\"").ifBlank { "Channel" })
        }.toList()).distinctBy { it.id }
    }
}
