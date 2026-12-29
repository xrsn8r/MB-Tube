package app.materialbox.tube.data

import app.materialbox.common.attempt
import app.materialbox.tube.core.CoreTrouble
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** A list that's fetched bit by bit. An empty answer is the end. */
fun interface Pages { suspend fun next(): List<Item> }

/** One of each, then the next of each. */
internal fun <T> mixed(lists: List<List<T>>): List<T> = (0 until (lists.maxOfOrNull { it.size } ?: 0)).flatMap { n -> lists.mapNotNull { it.getOrNull(n) } }

/** One answer of YouTube's, with every list in it carried on. */
class GroupPages(private val youtube: YouTube, private val first: suspend () -> List<Group>) : Pages {
    private var started = false
    private val going = ArrayDeque<String>()

    override suspend fun next(): List<Item> {
        if (!started) { val all = first(); started = true; all.forEach { g -> g.list?.let(going::add) }; mixed(all.map { it.playable() }).ifEmpty { null }?.let { return it } }
        while (going.isNotEmpty()) {
            val g = youtube.more(going.first()); going.removeFirst(); g.list?.let(going::add)
            if (g.playable().isNotEmpty()) return g.playable()
        }
        return emptyList()
    }
}

/**
 * YouTube only makes a Home page for people who are signed in, so this is the app's own: what YouTube suggests next to
 * videos that were watched here, mixed with new ones from followed channels. It goes on with suggestions of its own.
 */
class ForYou(private val youtube: YouTube, watched: List<Item>, private val fresh: List<Item>) : Pages {
    private val seeds = ArrayDeque((watched.take(8) + fresh.take(4)).mapNotNull { it.video }.distinct())
    private val seen = watched.mapNotNullTo(HashSet()) { it.video }
    private var started = false

    override suspend fun next(): List<Item> = coroutineScope {
        if (!started && seeds.isEmpty()) return@coroutineScope popular().also { page -> started = true; follow(page) }
        var trouble: Throwable? = null
        while (seeds.isNotEmpty()) {
            val some = List(minOf(4, seeds.size)) { seeds[it] }
            val answers = some.map { id -> async { attempt { youtube.about(id) } } }.awaitAll()
            if (answers.all { it.isFailure }) { trouble = answers.first().exceptionOrNull(); break }
            repeat(some.size) { seeds.removeFirst() }
            val suggested = answers.mapNotNull { it.getOrNull() }.map { a -> a.next.flatMap { it.playable() }.filter { !it.live && !it.short }.take(10) }
            val page = pick(mixed(if (started) suggested else suggested + listOf(fresh.take(12))))
            started = true
            if (page.isNotEmpty()) { follow(page); return@coroutineScope page }
        }
        trouble?.let { throw it }
        emptyList()
    }

    /** For someone new here: the best of what YouTube shows everyone. */
    private suspend fun popular(): List<Item> = coroutineScope {
        val answers = listOf("news", "sports", "gaming", "live").map { t -> async { attempt { youtube.topic(t) } } }.awaitAll()
        if (answers.all { it.isFailure }) throw answers.first().exceptionOrNull()!!
        pick(mixed(answers.mapNotNull { it.getOrNull() }.map { groups -> groups.flatMap { it.playable() }.filter { !it.live && !it.short }.take(10) }))
    }

    private fun pick(all: List<Item>) = all.filter { seen.add(it.video!!) }
    private fun follow(page: List<Item>) { seeds += page.take(3).mapNotNull { it.video } }
}

/** YouTube's own recommendations for whoever is signed in. [other] takes over when it has none. */
class Recommended(private val youtube: YouTube, private val other: () -> Pages) : Pages {
    private var from: Pages? = null
    override suspend fun next(): List<Item> {
        from?.let { return it.next() }
        val own = GroupPages(youtube) { listOf(youtube.recommended()) }
        val page = attempt { own.next() }.getOrElse { if ((it as? CoreTrouble)?.kind == "offline") throw it else emptyList() }
        if (page.isNotEmpty()) { from = own; return page }
        return other().let { val some = it.next(); from = it; some }
    }
}

internal fun Group.playable() = items.filter { it.video != null }
