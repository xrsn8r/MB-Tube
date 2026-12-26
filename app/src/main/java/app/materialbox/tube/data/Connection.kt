package app.materialbox.tube.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Whether data is counted, as it is on mobile data and on the hotspot of a phone. */
object Connection {
    fun counted(context: Context): Boolean = context.getSystemService(ConnectivityManager::class.java).let { it.activeNetwork != null && it.isActiveNetworkMetered }

    /** Null without a connection, true when it isn't counted. */
    fun free(context: Context): Flow<Boolean?> = callbackFlow {
        val m = context.getSystemService(ConnectivityManager::class.java)
        val told = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(n: Network, c: NetworkCapabilities) { trySend(c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) }
            override fun onLost(n: Network) { trySend(null) }
        }
        if (m.activeNetwork == null) trySend(null)
        m.registerDefaultNetworkCallback(told); awaitClose { m.unregisterNetworkCallback(told) }
    }
}
