package app.materialbox.tube.player

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.materialbox.tube.data.Comment
import app.materialbox.tube.data.Comments
import app.materialbox.tube.ui.Face
import app.materialbox.tube.ui.WhenNearEnd
import app.materialbox.tube.ui.bottomPadding

/** See-through, so the glow behind the page shows in it. */
@Composable
internal fun watchSurface(): Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)

/** Closed it shows the first comment. Open it takes all the room there is. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CommentsCard(comments: Comments, open: Boolean, onOpen: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val s by comments.state.collectAsStateWithLifecycle(); val turn by animateFloatAsState(if (open) 180f else 0f, label = "chevron")
    LaunchedEffect(comments) { comments.start() }
    Surface(modifier.fillMaxWidth().animateContentSize(), MaterialTheme.shapes.large, watchSurface(), MaterialTheme.colorScheme.onSurface) {
        Column(if (open) Modifier.fillMaxHeight() else Modifier) {
            Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (open) "Close comments" else "Open comments") { onOpen(!open) }.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                    Text("Comments", style = MaterialTheme.typography.titleMedium)
                    if (!open) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val first = s.comments.firstOrNull()
                        if (first != null) Face(first.author.name(), first.image, 24.dp)
                        Text(first?.text?.replace('\n', ' ') ?: s.trouble ?: if (s.loading || s.more) "Loading\u2026" else "No comments yet", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Icon(Icons.Rounded.ExpandMore, null, Modifier.rotate(turn))
            }
            if (open) {
                val list = rememberLazyListState()
                if (s.trouble == null) WhenNearEnd(list, s.comments.size, comments::more)
                LazyColumn(Modifier.fillMaxWidth().weight(1f), list, contentPadding = bottomPadding()) {
                    items(s.comments, { it.id ?: it.hashCode() }) { OneComment(it, comments) }
                    if (s.trouble != null) item("trouble") { Again(s.trouble!!, comments::more) }
                    else if (s.loading) item("loading") { Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { LoadingIndicator() } }
                    else if (s.comments.isEmpty()) item("none") { Text("No comments yet", Modifier.padding(16.dp), MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}

private fun String?.name() = orEmpty().removePrefix("@")

@Composable
private fun OneComment(c: Comment, all: Comments, reply: Boolean = false) {
    var whole by rememberSaveable(c.id) { mutableStateOf(false) }; var answers by rememberSaveable(c.id) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = if (reply) 0.dp else 16.dp, end = if (reply) 0.dp else 16.dp, top = 10.dp, bottom = 6.dp), Arrangement.spacedBy(12.dp)) {
        Face(c.author.name(), c.image, if (reply) 24.dp else 36.dp)
        Column(Modifier.weight(1f).animateContentSize(), Arrangement.spacedBy(4.dp)) {
            Text(listOfNotNull(c.author, c.date).joinToString(" \u00b7 "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(c.text, Modifier.fillMaxWidth().clickable(onClickLabel = if (whole) "Show less" else "Show more") { whole = !whole }, style = MaterialTheme.typography.bodyMedium, maxLines = if (whole) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!c.likes.isNullOrBlank() && c.likes != "0") Row(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Icon(Icons.Outlined.ThumbUp, "Likes", Modifier.size(14.dp), MaterialTheme.colorScheme.onSurfaceVariant); Text(c.likes, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (!reply && c.list != null) Text(if (answers) "Hide replies" else c.replies ?: "Replies", Modifier.clip(CircleShape).clickable { answers = !answers }.padding(horizontal = 8.dp, vertical = 6.dp), MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            }
            if (answers) all.repliesTo(c)?.let { Replies(it) }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Replies(all: Comments) {
    val s by all.state.collectAsStateWithLifecycle(); LaunchedEffect(all) { all.start() }
    for (r in s.comments) OneComment(r, all, reply = true)
    if (s.trouble != null) Again(s.trouble!!, all::more) else if (s.loading) LoadingIndicator(Modifier.size(32.dp)) else if (s.more && s.comments.isNotEmpty()) TextButton(all::more) { Text("More replies") }
}

@Composable
private fun Again(trouble: String, onAgain: () -> Unit) = Column(Modifier.padding(horizontal = 16.dp)) { Text(trouble, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); TextButton(onAgain) { Text("Try again") } }
