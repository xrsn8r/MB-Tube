@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package app.materialbox.tube.player

import android.content.Context
import android.content.Intent
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import app.materialbox.tube.R
import app.materialbox.tube.TubeApp

/** Keeps the video going with the app out of sight, and shows its notification. The player itself belongs to [Playing]. */
class PlaybackService : MediaSessionService() {
    private val playing get() = (application as TubeApp).container.playing

    override fun onCreate() {
        super.onCreate()
        setMediaNotificationProvider(DefaultMediaNotificationProvider(this).apply { setSmallIcon(R.drawable.ic_notification) })
        running = this
        playing.session?.let(::addSession)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = playing.session

    /** Swiped away from the recent apps: over. */
    override fun onTaskRemoved(rootIntent: Intent?) { playing.close(); stopSelf() }

    override fun onDestroy() { running = null; super.onDestroy() }

    companion object {
        private var running: PlaybackService? = null

        fun publish(context: Context, session: MediaSession) {
            val service = running
            // Refused only when the app isn't on screen; the video then plays without a notification.
            if (service != null) service.addSession(session) else runCatching { context.startService(Intent(context, PlaybackService::class.java)) }
        }

        fun withdraw(context: Context, session: MediaSession) {
            running?.run { if (isSessionAdded(session)) removeSession(session) }
            session.release()
            runCatching { context.stopService(Intent(context, PlaybackService::class.java)) }
        }
    }
}
