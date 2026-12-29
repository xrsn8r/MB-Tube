package app.materialbox.tube.data

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import app.materialbox.common.attempt
import app.materialbox.tube.core.Core
import app.materialbox.tube.core.CoreTrouble
import app.materialbox.tube.ui.channels
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class Channel(
    /** YouTube's id, or for some of an account's channels the key to their page, until the id is known. */
    val id: String, val title: String, val image: String? = null,
    /** Whether YouTube says there's something new; null when it isn't asked. */
    val fresh: Boolean? = null,
) { val known get() = Subscriptions.ID.matches(id) }

@Serializable
data class News(val at: Long = 0, val videos: List<Item> = emptyList())

data class NewsState(val loading: Boolean = false, val trouble: String? = null)

/**
 * The channels someone follows, and their newest videos. Without an account they're kept on this phone. With one they're
 * YouTube's, and the phone's own wait until it's signed out.
 */
class Subscriptions(folder: File, private val youtube: YouTube, private val scope: CoroutineScope, private val me: StateFlow<Account?> = MutableStateFlow(null)) {
    private inner class Set(name: String, folder: File) {
        val channels = Kept(File(folder, "${name}channels.json"), ListSerializer(Channel.serializer()), emptyList(), scope)
        val news = Kept(File(folder, "${name}news.json"), News.serializer(), News(), scope)
    }
    private val here = Set("", folder); private val theirs = Set("account-", folder)
    private val now get() = if (me.value == null) here else theirs
    private val channels get() = now.channels
    private val kept get() = now.news
    val all: StateFlow<List<Channel>> = combine(me, here.channels.state, theirs.channels.state) { m, a, b -> if (m == null) a else b }.stateIn(scope, SharingStarted.Eagerly, channels.state.value)
    /** May still have videos of channels that aren't followed any more. */
    val news: StateFlow<News> = combine(me, here.news.state, theirs.news.state) { m, a, b -> if (m == null) a else b }.stateIn(scope, SharingStarted.Eagerly, kept.state.value)
    /** Where YouTube's own list goes on. Only the running core knows it. */
    private var further: String? = null
    private var job: Job? = null
    private val opened = Kept(File(folder, "seen.json"), MapSerializer(String.serializer(), String.serializer()), emptyMap(), scope)
    /** The newest video of a channel when its page was last opened. */
    val seen: StateFlow<Map<String, String>> = opened.state

    fun saw(id: String) = opened.change { it + (id to newest(id, kept.state.value.videos)?.video.orEmpty()) }

    /** A page told more about a channel that the account follows, such as its real id. */
    fun learn(c: Channel) {
        if (me.value == null || !c.known || has(c.id)) return
        theirs.channels.change { l -> if (l.any { !it.known && it.title == c.title }) l.map { if (!it.known && it.title == c.title) it.copy(id = c.id) else it } else listOf(c) + l }
    }

    /** Someone else is signed in now, or nobody. */
    fun changed() {
        job?.cancel(); further = null; _state.value = NewsState()
        theirs.channels.change { emptyList() }; theirs.news.change { News() }
        if (me.value != null) refresh(manual = true)
    }
    private val _state = MutableStateFlow(NewsState())
    val state: StateFlow<NewsState> = _state
    private val pictured = HashSet<String>()

    /** Those followed on this phone, also while someone is signed in. */
    val own: StateFlow<List<Channel>> get() = here.channels.state
    val unreadable get() = here.channels.unreadable

    /** As another device left them. */
    internal fun merge(new: List<Channel>, gone: kotlin.collections.Set<String>) {
        val ids = new.mapTo(HashSet()) { it.id }; val had = own.value.associateBy { it.id }
        here.channels.change { l -> (new.map { if (it.image == null) it.copy(image = had[it.id]?.image) else it } + l.filter { it.id !in ids && it.id !in gone }).sortedBy { it.title.lowercase() } }
        here.news.change { n -> n.copy(videos = n.videos.filter { it.channel !in gone }) }
        if (me.value == null && ids.any { it !in had }) scope.launch { refresh(manual = true) }
    }
    fun has(id: String) = channels.state.value.any { it.id == id }

    fun toggle(channel: Channel) {
        if (me.value != null) {
            val on = !has(channel.id)
            fun mark(on: Boolean) = theirs.channels.change { l -> if (on) (listOf(channel) + l).distinctBy { it.id } else l.filter { it.id != channel.id } }
            mark(on)
            scope.launch { attempt { youtube.subscribe(channel.id, on) }.onFailure { mark(!on) } }
            return
        }
        if (has(channel.id)) { channels.change { l -> l.filter { it.id != channel.id } }; kept.change { n -> n.copy(videos = n.videos.filter { it.channel != channel.id }) } }
        else { add(listOf(channel)); scope.launch { attempt { fetch(listOf(channel.id)) } } }
    }

    /** How many of them are new. */
    fun add(some: List<Channel>): Int {
        val before = here.channels.state.value.size
        here.channels.change { l -> (l + some).distinctBy { it.id }.sortedBy { it.title.lowercase() } }
        return here.channels.state.value.size - before
    }

    /** Unless it was done a moment ago. */
    fun refresh(manual: Boolean = false) {
        val signedIn = me.value != null
        if (_state.value.loading || !signedIn && channels.state.value.isEmpty() || !manual && System.currentTimeMillis() - kept.state.value.at < 15 * 60_000) return
        _state.value = NewsState(loading = true)
        job = scope.launch {
            if (signedIn) { _state.value = NewsState(trouble = attempt { ask() }.exceptionOrNull()?.let(::trouble)); return@launch }
            var found = false; var trouble: Throwable? = null
            // SmartTube asks for a whole group at once, so a long list is split up.
            for (some in channels.state.value.map { it.id }.chunked(GROUP)) attempt { fetch(some) }.fold({ if (it) found = true }, { trouble = it })
            if (found) kept.change { it.copy(at = System.currentTimeMillis()) }
            _state.value = NewsState(trouble = if (found) null else trouble(trouble ?: CoreTrouble("offline", "")))
            pictures()
        }
    }

    /** YouTube's own lists. */
    private suspend fun ask() = coroutineScope {
        val follows = async { attempt { youtube.channels() } }
        val new = youtube.subscriptions(); further = new.list
        theirs.news.change { News(System.currentTimeMillis(), new.playable().distinctBy { it.video }) }
        follows.await().onSuccess { g -> theirs.channels.change { old ->
            val ids = (old.filter { it.known }.map { it.title to it.id } + new.items.mapNotNull { i -> i.channel?.takeIf(ID::matches)?.let { i.about?.substringBefore(" \u2022")?.trim().orEmpty() to it } }).toMap()
            g.items.mapNotNull { i -> (i.channel?.takeIf(ID::matches) ?: ids[i.title] ?: i.key)?.let { Channel(it, i.title, i.image, i.fresh) } }.distinctBy { it.id }
        } }
    }

    /**
     * For the check in the background: the newest videos of [wanted] that weren't here before. Without an account only those
     * channels are asked for. A channel that had no videos here yet only gets a start.
     */
    suspend fun look(wanted: kotlin.collections.Set<String>, now: Long = System.currentTimeMillis()): List<Item> {
        if (wanted.isEmpty() || _state.value.loading || job?.isActive == true) return emptyList()
        val old = kept.state.value.videos
        if (me.value != null) {
            ask()
            // Some only say the channel's name.
            val byName = channels.state.value.filter { it.id in wanted }.associate { it.title to it.id }
            return newer(old, theirs.news.state.value.videos).mapNotNull { v -> (v.channel?.takeIf(ID::matches) ?: byName[v.about?.substringBefore(" \u2022")?.trim()])?.takeIf { it in wanted }?.let { v.copy(channel = it) } }
        }
        return wanted.chunked(GROUP).flatMap { some ->
            val new = attempt { youtube.feed(some) }.getOrNull()?.items.orEmpty().filter { it.video != null }
            here.news.change { n -> n.copy(videos = merge(n.videos, new)) }
            newer(old, new, now)
        }
    }

    fun more() {
        val list = further ?: return
        if (_state.value.loading || job?.isActive == true) return
        job = scope.launch { attempt { youtube.more(list) }.fold({ g -> further = g.list; theirs.news.change { n -> n.copy(videos = (n.videos + g.playable()).distinctBy { it.video }.take(400)) } }, { further = null }) }
    }

    private suspend fun fetch(ids: List<String>): Boolean {
        val new = youtube.feed(ids).items.filter { it.video != null }
        here.news.change { n -> n.copy(videos = merge(n.videos, new)) }
        return new.isNotEmpty()
    }

    /** Channels from a file come without a picture. A few at a time, so YouTube isn't asked for hundreds. */
    private suspend fun pictures() {
        for (c in here.channels.state.value.filter { it.image == null && it.id !in pictured }.take(8)) { pictured += c.id; attempt { youtube.card(c.id, c.title) }.getOrNull()?.image?.let { picture(c.id, it) } }
    }

    fun picture(id: String, image: String) = channels.change { l -> l.map { if (it.id == id) it.copy(image = image) else it } }

    companion object {
        private const val GROUP = 40

        private fun newest(id: String, videos: List<Item>) = videos.firstOrNull { it.channel == id }

        /** Those with something new since their page was opened. Without an account, new means from the last three days. */
        fun fresh(channels: List<Channel>, videos: List<Item>, now: Long = System.currentTimeMillis()): kotlin.collections.Set<String> {
            val newest = videos.asReversed().associateBy { it.channel }
            return channels.filter { c -> c.fresh ?: ((newest[c.id]?.published ?: 0) > now - 3 * 86_400_000L) }.mapTo(HashSet()) { it.id }
        }
        fun unseen(fresh: kotlin.collections.Set<String>, videos: List<Item>, seen: Map<String, String>): kotlin.collections.Set<String> = fresh.filterTo(HashSet()) { id -> seen[id].let { it == null || it != newest(id, videos)?.video.orEmpty() } }

        /** From an account's list, which has the newest ones first. Anything after those that were here is older. */
        fun newer(old: List<Item>, new: List<Item>): List<Item> {
            val ids = old.mapTo(HashSet()) { it.video }; if (ids.isEmpty()) return emptyList()
            val end = new.indexOfLast { it.video in ids }.let { if (it < 0) new.size else it }
            return new.take(end).filter { it.video !in ids && !it.short }
        }

        /** From feeds, which tell when a video came out, though sometimes only about. */
        fun newer(old: List<Item>, new: List<Item>, now: Long): List<Item> {
            val ids = old.mapTo(HashSet()) { it.video }; val last = old.groupBy { it.channel }.mapValues { (_, v) -> v.maxOf { it.published ?: 0 } }
            return new.filter { i -> i.video !in ids && !i.short && (i.published ?: 0).let { at -> at > now - 3 * 86_400_000L && at > (last[i.channel] ?: return@let false) } }
        }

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

        internal val ID = Regex("UC[\\w-]{22}")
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
