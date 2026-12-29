package app.materialbox.tube.data

import app.materialbox.common.attempt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class CommentsState(val comments: List<Comment> = emptyList(), val loading: Boolean = false, val more: Boolean = true, val trouble: String? = null)

/** The comments of a video, or the replies to one of them. Nothing is asked for until [more] is called. */
class Comments(private val youtube: YouTube, private val scope: CoroutineScope, key: String) {
    private var next: String? = key
    private val _state = MutableStateFlow(CommentsState())
    val state: StateFlow<CommentsState> = _state
    private val opened = HashMap<String, Comments>()

    fun start() { if (_state.value.run { comments.isEmpty() && trouble == null }) more() }

    fun more() {
        val key = next ?: return
        if (_state.value.loading) return
        _state.value = _state.value.copy(loading = true, trouble = null)
        scope.launch {
            attempt { youtube.comments(key) }.fold(
                { p -> next = p.next.takeIf { it != key && p.items.isNotEmpty() }; _state.value = CommentsState((_state.value.comments + p.items).distinctBy { it.id ?: it }, more = next != null) },
                { _state.value = _state.value.copy(loading = false, trouble = trouble(it)) },
            )
        }
    }

    fun repliesTo(c: Comment): Comments? = c.list?.let { opened.getOrPut(it) { Comments(youtube, scope, it) } }
}
