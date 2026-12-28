package app.materialbox.tube.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.materialbox.tube.data.Comment
import app.materialbox.tube.data.Comments
import app.materialbox.tube.ui.Face
import app.materialbox.tube.ui.Spinner
import app.materialbox.tube.ui.WhenNearEnd
import kotlinx.coroutines.launch

/** One line of the list. [all] is the list a comment belongs to, or the one there's more of. */
private class TalkLine(val key: String, val all: Comments, val comment: Comment? = null, val reply: Boolean = false, val says: String? = null)

/** The comments at the side, so the video stays in view. OK opens a comment: all of its text, and its replies under it. */
@Composable
internal fun BoxScope.TvComments(comments: Comments) {
    val s by comments.state.collectAsStateWithLifecycle(); val list = rememberLazyListState(); val scope = rememberCoroutineScope()
    val opened = remember { mutableStateSetOf<String>() }; val first = remember { FocusRequester() }
    var on by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(comments) { comments.start() }
    LaunchedEffect(s.comments.isEmpty()) { first.take() }
    if (s.trouble == null) WhenNearEnd(list, s.comments.size, comments::more)

    val lines = buildList {
        s.comments.forEachIndexed { i, c ->
            add(TalkLine("$i", comments, c))
            if ("$i" in opened) comments.repliesTo(c)?.let { all -> key(i) {
                val r by all.state.collectAsStateWithLifecycle(); LaunchedEffect(all) { all.start() }
                r.comments.forEachIndexed { j, reply -> add(TalkLine("$i-$j", all, reply, reply = true)) }
                if (r.trouble != null) add(TalkLine("$i-again", all, reply = true, says = "${r.trouble} Try again"))
                else if (r.loading) add(TalkLine("$i-wait", all, reply = true))
                else if (r.more && r.comments.isNotEmpty()) add(TalkLine("$i-more", all, reply = true, says = "More replies"))
            } }
        }
        if (s.trouble != null) add(TalkLine("again", comments, says = "${s.trouble} Try again"))
        else if (s.loading) add(TalkLine("wait", comments))
        else if (s.comments.isEmpty() && !s.more) add(TalkLine("none", comments, says = "No comments yet"))
    }
    /** Goes on through a comment that's taller than the screen before leaving it. */
    fun through(down: Boolean): Boolean {
        val info = list.layoutInfo; val at = info.visibleItemsInfo.firstOrNull { it.key == on } ?: return false; val end = info.viewportEndOffset - info.afterContentPadding
        val rest = if (down) at.offset + at.size - end else -at.offset
        if (rest <= 1) return false
        scope.launch { list.animateScrollBy(rest.coerceAtMost(end / 2) * if (down) 1f else -1f) }
        return true
    }
    Column(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(460.dp).background(Color.Black.copy(alpha = 0.88f)).focusProperties { onExit = { cancelFocusChange() } }.focusGroup().padding(start = 20.dp, end = TvSide, top = TvTop)) {
        Text("Comments", Modifier.padding(bottom = 8.dp), Color.White, style = MaterialTheme.typography.titleLarge)
        LazyColumn(
            Modifier.onPreviewKeyEvent { e -> e.type == KeyEventType.KeyDown && (e.key == Key.DirectionDown && through(true) || e.key == Key.DirectionUp && through(false)) },
            list, PaddingValues(4.dp, 4.dp, 4.dp, 40.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            itemsIndexed(lines, { _, l -> l.key }) { i, l ->
                val here = (if (i == 0) Modifier.focusRequester(first) else Modifier).padding(start = if (l.reply) 32.dp else 0.dp)
                val focus = { it: Boolean -> if (it) on = l.key }
                when {
                    l.comment != null -> OneComment(l.comment, l.key in opened, l.reply, here, focus) { if (!opened.remove(l.key)) opened.add(l.key) }
                    l.says != null -> TvChoice(l.says, null, false, here) { l.all.more() }
                    // Holds the remote until there's something to be on.
                    else -> Row(here.fillMaxWidth().focusable(), Arrangement.Center) { Spinner(Modifier.padding(16.dp).size(32.dp)) }
                }
            }
        }
    }
}

/** Stays dark with the remote on it, unlike other choices: a long comment in white would light up the room. */
@Composable
private fun OneComment(c: Comment, open: Boolean, reply: Boolean, modifier: Modifier, onFocus: (Boolean) -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }; val ink = Color.White; val quiet = ink.copy(alpha = 0.72f)
    Row(
        modifier.fillMaxWidth().tvFocus(MaterialTheme.shapes.large, 1.02f, onFocus = { focused = it; onFocus(it) }, onClick = onClick).background(Color.White.copy(alpha = if (focused) 0.22f else 0.08f)).padding(horizontal = 14.dp, vertical = 11.dp),
        Arrangement.spacedBy(12.dp),
    ) {
        Face(c.author.orEmpty().removePrefix("@"), c.image, if (reply) 26.dp else 34.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Text(listOfNotNull(c.author, c.date).joinToString(" \u00b7 "), color = quiet, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(c.text, color = ink, style = MaterialTheme.typography.bodyMedium, maxLines = if (open) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis)
            val liked = c.likes?.takeIf { it.isNotBlank() && it != "0" }; val replies = if (!reply && c.list != null) if (open) "Hide replies" else c.replies ?: "Replies" else null
            if (liked != null || replies != null) Row(Modifier.padding(top = 2.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                if (liked != null) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Outlined.ThumbUp, "Likes", Modifier.size(14.dp), quiet); Text(liked, color = quiet, style = MaterialTheme.typography.labelMedium) }
                if (replies != null) Text(replies, color = ink, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
