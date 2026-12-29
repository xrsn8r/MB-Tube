package app.materialbox.tube.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import app.materialbox.common.attempt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** Shorts someone liked or watched to the end, and those that were shown, the last ones first. */
@Serializable data class ShortsMemory(val liked: List<String> = emptyList(), val seen: List<String> = emptyList())

data class ShortsState(val items: List<Item> = emptyList(), val abouts: Map<String, About> = emptyMap(), val loading: Boolean = false, val trouble: String? = null)

/** Shorts without an end. YouTube finds ones like those that were liked here, so it needs no account. */
class ShortsFeed(private val youtube: YouTube, private val memory: Kept<ShortsMemory>, private val scope: CoroutineScope, private val signedIn: () -> Boolean) {
    private val _state = MutableStateFlow(ShortsState())
    val state: StateFlow<ShortsState> = _state
    /** The one that's shown. */
    var at by mutableIntStateOf(0); private set
    /** Goes up when the feed starts over. */
    var round by mutableIntStateOf(0); private set
    private var next: String? = null; private var pages = 0; private var job: Job? = null
    private val videos = LinkedHashMap<String, Deferred<Result<Video>>>(); private val asked = HashSet<String>()

    fun start() { if (_state.value.items.isEmpty() && job?.isActive != true) more() }

    /** Starts over at this one, and goes on with others like it. */
    fun from(id: String) {
        reset(); _state.value = ShortsState(listOf(Item(id, title = "", image = "https://i.ytimg.com/vi/$id/frame0.jpg", short = true)))
        more(like = id)
    }
    fun again() { reset(); more() }
    private fun reset() { job?.cancel(); job = null; next = null; pages = 0; at = 0; round++; videos.clear(); asked.clear(); _state.value = ShortsState() }

    private fun more(like: String? = null) {
        if (job?.isActive == true) return
        _state.update { it.copy(loading = true, trouble = null) }
        job = scope.launch {
            attempt {
                var got = emptyList<Item>(); var tries = 0
                // YouTube repeats itself now and then.
                while (got.isEmpty() && tries++ < 4) {
                    val taste = like ?: memory.state.value.liked.take(20).randomOrNull(); val key = next
                    // Every other page starts from another one that was liked, for some variety.
                    val page = if (like != null && tries == 1) youtube.shorts(like) else if (key != null && (pages % 2 == 1 || taste == null)) youtube.moreShorts(key) else youtube.shorts(taste)
                    pages++; next = page.list
                    val had = _state.value.items.mapTo(HashSet()) { it.video } + memory.state.value.seen
                    got = page.items.filter { it.video != null && it.video !in had }.distinctBy { it.video }
                    // Better one from before than nothing at all.
                    if (got.isEmpty() && tries == 4) got = page.items.filter { p -> p.video != null && _state.value.items.none { it.video == p.video } }.distinctBy { it.video }
                }
                got
            }.fold({ got -> _state.update { it.copy(items = it.items + got, loading = false, trouble = if (it.items.isEmpty() && got.isEmpty()) "YouTube has no Shorts right now" else null) }; ready(at) }, { e -> _state.update { it.copy(loading = false, trouble = trouble(e)) } })
        }
    }

    /** This one is on the screen now. The one after it is looked up, so it starts quickly. */
    fun show(n: Int) {
        val s = _state.value; at = n
        s.items.getOrNull(n)?.video?.let { id -> memory.change { m -> m.copy(seen = (listOf(id) + (m.seen - id)).take(600)) } }
        ready(n)
        if (n >= s.items.size - 4) more()
    }
    private fun ready(n: Int) {
        for (v in listOfNotNull(_state.value.items.getOrNull(n), _state.value.items.getOrNull(n + 1))) { find(v.video!!); tell(v.video) }
    }

    private fun find(id: String) = videos.getOrPut(id) { if (videos.size > 6) videos.remove(videos.keys.first()); scope.async { attempt { youtube.video(id) } } }
    /** [fresh] asks again, since addresses run out. */
    suspend fun video(id: String, fresh: Boolean = false): Video {
        if (fresh) videos.remove(id)
        return find(id).await().onFailure { videos.remove(id) }.getOrThrow()
    }

    /** Its title, channel and numbers. */
    private fun tell(id: String) {
        if (!asked.add(id)) return
        scope.launch { attempt { youtube.about(id) }.onSuccess { a -> _state.update { s -> s.copy(abouts = s.abouts + (id to if (id in memory.state.value.liked && !signedIn()) a.copy(liked = 1) else a)) } }.onFailure { asked -= id } }
    }

    /** Watched to the end. */
    fun enjoyed(id: String) = memory.change { m -> if (id in m.liked) m else m.copy(liked = (listOf(id) + m.liked).take(100)) }

    /** Without an account it only counts for what's shown here. */
    fun like(id: String, on: Boolean, onTrouble: (String) -> Unit) {
        val from = _state.value.abouts[id]?.liked ?: return
        fun mark(x: Int) = _state.update { s -> s.copy(abouts = s.abouts + (id to s.abouts.getValue(id).copy(liked = x))) }
        mark(if (on) 1 else 0); memory.change { m -> m.copy(liked = if (on) (listOf(id) + (m.liked - id)).take(100) else m.liked - id) }
        if (signedIn()) scope.launch { attempt { youtube.like(id, if (on) 1 else 0, from) }.onFailure { mark(from); onTrouble(trouble(it)) } }
    }

    internal val liked get() = memory.state.value.liked
    val taste: List<String> get() = memory.state.value.liked
    fun addLiked(some: List<String>) = memory.change { it.copy(liked = (it.liked + some).distinct()) }
    fun forget() { memory.change { ShortsMemory() }; reset() }
}
