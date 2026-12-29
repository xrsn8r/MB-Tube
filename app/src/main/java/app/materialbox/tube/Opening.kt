package app.materialbox.tube

import app.materialbox.common.attempt
import app.materialbox.tube.data.GroupPages
import app.materialbox.tube.data.Item
import kotlinx.coroutines.launch

/** YouTube gives a playlist in pages of about a hundred. */
private const val PAGES = 20

/** Lines up a whole playlist behind what's playing, leaving out [had] and, with [after], everything up to that video. */
internal fun AppContainer.lineUpList(id: String, had: Set<String?>, after: String? = null) = scope.launch {
    val pages = GroupPages(youtube) { youtube.playlist(if (id.startsWith("VL")) id else "VL$id") }
    val mine = had + after; var passed = after == null; val waiting = ArrayList<Item>()
    attempt {
        repeat(PAGES) {
            var page = pages.next(); if (page.isEmpty()) return@attempt
            if (!passed) { waiting += page; val n = page.indexOfFirst { it.video == after }; if (n < 0) return@repeat; passed = true; waiting.clear(); page = page.drop(n + 1) }
            // Someone who went on to something else doesn't want the rest.
            if (playing.state.value.item == null) return@attempt
            playing.goOnWith(page.filter { it.video !in mine })
        }
    }
    // The video isn't in it any more, so there's no place to go on from.
    if (!passed && playing.state.value.item?.video == after) playing.goOnWith(waiting.filter { it.video !in mine })
}
