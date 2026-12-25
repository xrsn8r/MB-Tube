package app.materialbox.tube

import android.app.Application
import app.materialbox.tube.core.Cores
import app.materialbox.tube.data.YouTube
import app.materialbox.tube.update.Updates
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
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
    val youtube = YouTube { cores.core() }
    val updates = Updates(app, http, scope)
}

/** runCatching that lets a cancelled coroutine end. */
inline fun <T> attempt(block: () -> T): Result<T> = runCatching(block).onFailure { if (it is CancellationException) throw it }
