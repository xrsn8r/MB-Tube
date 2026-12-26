package app.materialbox.tube

import android.app.Application
import app.materialbox.tube.core.Core
import app.materialbox.tube.core.Cores
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Kept
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.Subscriptions
import app.materialbox.tube.data.YouTube
import app.materialbox.tube.player.Playing
import app.materialbox.tube.update.Updates
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import kotlinx.coroutines.CancellationException
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient

class TubeApp : Application(), SingletonImageLoader.Factory {
    val container by lazy { AppContainer(this) }
    override fun onCreate() { super.onCreate(); container.cores.start() }
    override fun newImageLoader(context: coil3.PlatformContext) = ImageLoader.Builder(context).components { add(OkHttpNetworkFetcherFactory({ container.http })) }.crossfade(true).build()
}

/** Everything the screens share, made once. */
class AppContainer(app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val http = OkHttpClient()
    val cores = Cores(app, http, scope)
    /** Tests on a phone put their own answers here. */
    internal var core: suspend () -> Core = { cores.core() }
    val youtube = YouTube { core() }
    val prefs = Prefs(app)
    /** Videos that were watched, the last one first. */
    val history = Kept(File(app.filesDir, "history.json"), ListSerializer(Item.serializer()), emptyList(), scope)
    val subscriptions = Subscriptions(app.filesDir, youtube, scope)
    val playing = Playing(app, youtube, http, prefs, scope) { v -> if (history.state.value.firstOrNull()?.video != v.video) history.change { l -> (listOf(v) + l.filter { it.video != v.video }).take(300) } }
    val updates = Updates(app, http, scope)
}

/** runCatching that lets a cancelled coroutine end. */
inline fun <T> attempt(block: () -> T): Result<T> = runCatching(block).onFailure { if (it is CancellationException) throw it }
