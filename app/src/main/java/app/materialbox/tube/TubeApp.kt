package app.materialbox.tube

import android.app.Application
import androidx.compose.foundation.layout.add
import androidx.compose.runtime.remember
import app.materialbox.tube.core.Core
import app.materialbox.tube.core.Cores
import app.materialbox.tube.data.Accounts
import app.materialbox.tube.data.Bells
import app.materialbox.tube.data.Channel
import app.materialbox.tube.data.Community
import app.materialbox.tube.data.Connection
import app.materialbox.tube.data.Downloads
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Kept
import app.materialbox.tube.data.NewVideos
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.ShortsFeed
import app.materialbox.tube.data.ShortsMemory
import app.materialbox.tube.data.Subscriptions
import app.materialbox.tube.data.Watching
import app.materialbox.tube.data.YouTube
import app.materialbox.tube.player.DownloadsService
import app.materialbox.tube.player.Playing
import app.materialbox.tube.player.streamsOf
import app.materialbox.tube.update.Updates
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import okhttp3.OkHttpClient

class TubeApp : Application(), SingletonImageLoader.Factory {
    val container by lazy { AppContainer(this) }
    override fun onCreate() { super.onCreate(); container.cores.start() }
    override fun newImageLoader(context: coil3.PlatformContext) = ImageLoader.Builder(context).components { add(OkHttpNetworkFetcherFactory({ container.http })) }.crossfade(true).build()
}

/** Everything the screens share, made once. */
class AppContainer(private val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val http = OkHttpClient()
    val cores = Cores(app, http, scope)
    /** Tests on a phone put their own answers here. */
    internal var core: suspend () -> Core = { cores.core() }
    val youtube = YouTube { core() }
    val prefs = Prefs(app)
    /** Videos that were watched, the last one first. */
    val history = Kept(File(app.filesDir, "history.json"), ListSerializer(Item.serializer()), emptyList(), scope)
    /** What was looked for, the last one first. */
    val searches = Kept(File(app.filesDir, "searches.json"), ListSerializer(String.serializer()), emptyList(), scope)
    val accounts = Accounts(app.filesDir, youtube, scope)
    val subscriptions = Subscriptions(app.filesDir, youtube, scope, accounts.me)
    internal val watching = Watching(youtube, scope) { accounts.me.value != null && prefs.choices.value.history }
    val downloads = Downloads(File(app.filesDir, "downloads"), youtube, http, scope, DownloadsService.usable(app, prefs.choices.map { it.wifiOnly }), ::streamsOf) { DownloadsService.start(app) }
    val playing = Playing(app, youtube, http, prefs, scope, downloads, watching::reached, { a -> if (a.subscribed) a.channelId?.let { subscriptions.learn(Channel(it, a.author.orEmpty(), a.authorImage)) } }) { v -> if (history.state.value.firstOrNull()?.video != v.video) history.change { l -> (listOf(v.copy(seen = System.currentTimeMillis())) + l.filter { it.video != v.video }).take(300) } }
    val community = Community(http, File(app.cacheDir, "community"), scope)
    internal fun largest() = prefs.choices.value.let { if (Connection.counted(app)) it.mobile else it.quality }
    internal val resized = combine(Connection.free(app), prefs.choices.map { it.quality to it.mobile }) { free, sizes -> free to sizes }.distinctUntilChanged()
    init { playing.largest = ::largest; playing.resized = resized; playing.dislikes = { if (prefs.choices.value.dislikes) community.dislikes(it) else null } }
    internal val bells = Kept(File(app.filesDir, "bells.json"), Bells.serializer(), Bells(), scope)
    val newVideos = NewVideos(app, prefs, subscriptions, bells, community, scope)
    /** The app is on the screen. */
    var front = false
    /** The speed picked for each channel, by its id. */
    internal val speeds = Kept(File(app.filesDir, "speeds.json"), MapSerializer(String.serializer(), Float.serializer()), emptyMap(), scope)
    init { playing.speeds = speeds; playing.remember(Kept(File(app.filesDir, "open.json"), ListSerializer(Item.serializer()), emptyList(), scope)) }
    val shorts = ShortsFeed(youtube, Kept(File(app.filesDir, "shorts.json"), ShortsMemory.serializer(), ShortsMemory(), scope), scope) { accounts.me.value != null }
    /** Something opened or shared from another app, until the screen gets to it. */
    val link = MutableStateFlow<String?>(null)
    val updates = Updates(app, http, scope)

    init { scope.launch { accounts.me.map { it?.name to it?.about }.distinctUntilChanged().drop(1).collect { subscriptions.changed() } } }
}

/** runCatching that lets a cancelled coroutine end. */
inline fun <T> attempt(block: () -> T): Result<T> = runCatching(block).onFailure { if (it is CancellationException) throw it }
