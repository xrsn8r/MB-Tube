package app.materialbox.tube.player

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.core.app.NotificationCompat
import app.materialbox.tube.MainActivity
import app.materialbox.tube.R
import app.materialbox.tube.TubeApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Shows that videos are being saved, which keeps that going with the app out of sight. */
class DownloadsService : Service() {
    private val downloads get() = (application as TubeApp).container.downloads
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
        // Android refuses once the hours for today are used up.
        if (runCatching { startForeground(NOTIFICATION, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) }.isFailure) return stopSelf()
        scope.launch {
            combine(downloads.all, downloads.got, downloads.waiting) { _, _, _ -> }.conflate().collect { getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification()); delay(1_000) }
        }
        scope.launch { downloads.busy.first { !it }; stopSelf() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_NOT_STICKY
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
    /** Android allows this for some hours a day. It goes on the next time the app is opened. */
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

    private fun notification() = NotificationCompat.Builder(this, CHANNEL).run {
        val left = downloads.all.value.filter { !it.done && it.trouble == null }; val now = left.lastOrNull(); val part = now?.let { it.part(downloads.got.value[it.id]) }
        setSmallIcon(R.drawable.ic_notification).setContentTitle(now?.item?.title ?: "Downloads")
        setContentText(if (downloads.waiting.value) "Waiting for a connection" else if (left.size > 1) "Downloading, ${left.size - 1} more to go" else "Downloading")
        setProgress(100, ((part ?: 0f) * 100).toInt(), part == null)
        setContentIntent(PendingIntent.getActivity(this@DownloadsService, 0, Intent(this@DownloadsService, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        setOngoing(true).setShowWhen(false).setOnlyAlertOnce(true).build()
    }

    companion object {
        private const val CHANNEL = "downloads"
        private const val NOTIFICATION = 71

        /** Refused when the app isn't on screen; then it goes on as long as Android lets the app be. */
        fun start(context: Context) { runCatching { context.startForegroundService(Intent(context, DownloadsService::class.java)) } }

        /** Whether there's a connection to download with, by the choice in Settings. */
        fun usable(context: Context, wifiOnly: Flow<Boolean>): Flow<Boolean> = combine(connection(context), wifiOnly) { c, wifi -> c != null && (!wifi || c) }

        /** Null without a connection, true when it isn't counted. */
        private fun connection(context: Context): Flow<Boolean?> = callbackFlow {
            val m = context.getSystemService(ConnectivityManager::class.java)
            val told = object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(n: Network, c: NetworkCapabilities) { trySend(c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) }
                override fun onLost(n: Network) { trySend(null) }
            }
            if (m.activeNetwork == null) trySend(null)
            m.registerDefaultNetworkCallback(told); awaitClose { m.unregisterNetworkCallback(told) }
        }
    }
}
