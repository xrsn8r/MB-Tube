package app.materialbox.tube.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val JUST = Regex("\\b\\d+\\s*(s|sec|secs|seconds?|m|min|mins|minutes?|h|hr|hrs|hours?)\\.? ago", RegexOption.IGNORE_CASE)

/** From the last day. */
fun Item.today(now: Long = System.currentTimeMillis()): Boolean = live || (published?.let { now - it < 86_400_000 } ?: about?.contains(JUST) ?: false)

/** What to show of the subscriptions. */
enum class Kind(val label: String, val has: (Item) -> Boolean) {
    ALL("All", { true }), TODAY("Today", { it.today() }), VIDEOS("Videos", { !it.short && !it.live }), SHORTS("Shorts", { it.short }), LIVE("Live", { it.live }),
}

private val AGE = Regex("\\b(\\d+)\\s*(d|days?|w|wk|weeks?|mo|months?|y|yr|years?)\\.? ago", RegexOption.IGNORE_CASE)

/** How many days ago it came out, or null when nothing says so. */
fun Item.daysAgo(now: Long = System.currentTimeMillis()): Int? {
    if (today(now)) return 0
    published?.let { return ((now - it) / 86_400_000).toInt() }
    val (n, what) = about?.let(AGE::find)?.destructured ?: return null
    return n.toInt() * when (what.lowercase().first()) { 'd' -> 1; 'w' -> 7; 'y' -> 365; else -> 30 }
}

/** The days a list is split by. */
enum class Day(val label: String) {
    TODAY("Today"), YESTERDAY("Yesterday"), WEEK("This week"), EARLIER("Earlier");
    companion object { fun of(daysAgo: Int) = when { daysAgo <= 0 -> TODAY; daysAgo == 1 -> YESTERDAY; daysAgo < 7 -> WEEK; else -> EARLIER } }
}

/** [items], newest first, split by day. One that doesn't say when stays with the ones before it. Without any that do there's one part, without a day. */
fun byDay(items: List<Item>, daysAgo: (Item) -> Int?): List<Pair<Day?, List<Item>>> {
    val days = ArrayList<Day?>(items.size); var last: Day? = null
    for (i in items) { daysAgo(i)?.let { d -> last = maxOf(last ?: Day.TODAY, Day.of(d)) }; days += last }
    return items.indices.groupBy { days[it] }.map { (d, at) -> d to at.map(items::get) }
}

/** Days since it was watched here, counted from midnight. */
fun Item.seenDaysAgo(today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): Int? = seen?.let { ChronoUnit.DAYS.between(Instant.ofEpochMilli(it).atZone(zone).toLocalDate(), today).toInt() }

/** A watch history in its order. Those from before the time was kept come last. */
fun List<Item>.newestFirst(): List<Item> = sortedByDescending { it.seen ?: 0 }.take(300)
