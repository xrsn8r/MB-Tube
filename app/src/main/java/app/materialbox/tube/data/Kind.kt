package app.materialbox.tube.data

private val JUST = Regex("\\b\\d+\\s*(s|sec|secs|seconds?|m|min|mins|minutes?|h|hr|hrs|hours?)\\.? ago", RegexOption.IGNORE_CASE)

/** From the last day. */
fun Item.today(now: Long = System.currentTimeMillis()): Boolean = live || (published?.let { now - it < 86_400_000 } ?: about?.contains(JUST) ?: false)

/** What to show of the subscriptions. */
enum class Kind(val label: String, val has: (Item) -> Boolean) {
    ALL("All", { true }), TODAY("Today", { it.today() }), VIDEOS("Videos", { !it.short && !it.live }), SHORTS("Shorts", { it.short }), LIVE("Live", { it.live }),
}
