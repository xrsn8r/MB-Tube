package app.materialbox.tube.data

import app.materialbox.common.attempt
import app.materialbox.tube.core.CoreTrouble
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer

/** On the way to being signed in. */
data class SignIn(val asking: Boolean = false, /** To type in on youtube.com/activate. */ val code: String? = null, val trouble: String? = null)

/**
 * Who's signed in. The sign-in itself is kept by the core; this only remembers names and pictures, so the pages know
 * right away.
 */
class Accounts(folder: File, private val youtube: YouTube, private val scope: CoroutineScope) {
    private val kept = Kept(File(folder, "accounts.json"), ListSerializer(Account.serializer()), emptyList(), scope)
    val all: StateFlow<List<Account>> = kept.state
    /** The one that's used, or null when nobody is signed in. */
    val me: StateFlow<Account?> = all.map(::used).stateIn(scope, SharingStarted.Eagerly, used(all.value))
    private val _signIn = MutableStateFlow(SignIn())
    val signIn: StateFlow<SignIn> = _signIn
    private var job: Job? = null; private var checking: Job? = null; private var leaving: Job? = null

    /** Whether it's still so: Google may have ended the sign-in. An account that only the core still knows comes back. */
    fun check() {
        if (listOf(job, checking, leaving).any { it?.isActive == true }) return
        checking = scope.launch {
            var now = attempt { youtube.accounts() }.getOrElse { return@launch }
            if (used(now) == null && me.value != null) {
                // The core may just have been busy with it, so one "nobody" isn't enough.
                delay(3_000); now = attempt { youtube.accounts() }.getOrElse { return@launch }
                if (used(now) == null) _signIn.value = SignIn(trouble = "Google ended your sign-in, so you're signed out. Sign in again.")
            }
            if (now != all.value) set(now)
        }
    }

    fun start() {
        job?.cancel(); checking?.cancel(); _signIn.value = SignIn(asking = true)
        job = scope.launch {
            attempt {
                _signIn.value = SignIn(code = youtube.signIn())
                while (true) {
                    delay(2_000)
                    // Being offline for a moment, on the way back from the browser, doesn't end it.
                    val s = attempt { youtube.signing() }.getOrElse { if ((it as? CoreTrouble)?.kind == "offline") null else throw it } ?: continue
                    if (s.waiting) continue
                    if (used(s.accounts) == null) { _signIn.value = SignIn(trouble = "That didn't work, or the code ran out. Try again."); return@launch }
                    set(s.accounts); _signIn.value = SignIn(); return@launch
                }
            }.onFailure { _signIn.value = SignIn(trouble = trouble(it)) }
        }
    }

    fun stop() {
        val waiting = _signIn.value != SignIn()
        job?.cancel(); _signIn.value = SignIn()
        if (waiting) scope.launch { attempt { youtube.stopSignIn() } }
    }

    fun use(at: Int) { checking?.cancel(); scope.launch { attempt { youtube.useAccount(at) }.onSuccess(::set) } }

    /** Signed out here at once; the core does the rest. */
    fun signOut() { checking?.cancel(); set(emptyList()); leaving = scope.launch { attempt { youtube.signOut() } } }

    private fun set(all: List<Account>) = kept.change { all }

    private companion object { fun used(all: List<Account>) = all.firstOrNull { it.on } }
}

/** Tells YouTube how far videos were watched, now and then, for the history and what it recommends. */
class Watching(private val youtube: YouTube, private val scope: CoroutineScope, private val wanted: () -> Boolean) {
    private val waiting = LinkedHashMap<String, Long>(); private val told = HashMap<String, Long>()
    private var job: Job? = null

    fun reached(id: String, atMs: Long) {
        if (!wanted() || told[id]?.let { kotlin.math.abs(it - atMs) < 5_000 } == true) return
        waiting[id] = atMs
        if (job?.isActive == true) return
        job = scope.launch {
            // Opening the next video goes first.
            delay(4_000)
            while (waiting.isNotEmpty()) {
                val some = waiting.toMap(); waiting.clear()
                for ((v, at) in some) if (wanted()) attempt { youtube.watched(v, at) }.onSuccess { if (told.size > 200) told.clear(); told[v] = at }
                delay(30_000)
            }
        }
    }
}
