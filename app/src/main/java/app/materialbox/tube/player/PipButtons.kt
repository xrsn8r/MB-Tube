package app.materialbox.tube.player

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.core.content.ContextCompat
import app.materialbox.tube.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val PRESSED = "app.materialbox.tube.PIP"
private const val WHICH = "which"

/** The buttons in the small window: on with only the sound, play or pause, and the next video. */
internal enum class PipButton(val icon: Int, val label: String) {
    LISTEN(R.drawable.ic_headphones, "Listen in the background"), PLAY(R.drawable.ic_play, "Play"), PAUSE(R.drawable.ic_pause, "Pause"), NEXT(R.drawable.ic_next, "Next");

    fun intent(context: Context): PendingIntent = PendingIntent.getBroadcast(context, ordinal, Intent(PRESSED).setPackage(context.packageName).putExtra(WHICH, name), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}

@Composable
internal fun PipButtons(activity: ComponentActivity, playing: Playing, isPlaying: Boolean, hasNext: Boolean) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(isPlaying, hasNext) {
        val all = listOf(PipButton.LISTEN, if (isPlaying) PipButton.PAUSE else PipButton.PLAY, PipButton.NEXT).map { b ->
            RemoteAction(Icon.createWithResource(activity, b.icon), b.label, b.label, b.intent(activity)).apply { isEnabled = b != PipButton.NEXT || hasNext }
        }
        // Only what's set here changes; the rest of the window's settings stay.
        runCatching { activity.setPictureInPictureParams(PictureInPictureParams.Builder().setActions(all.take(activity.maxNumPictureInPictureActions)).build()) }
    }
    DisposableEffect(activity) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (PipButton.entries.firstOrNull { it.name == intent.getStringExtra(WHICH) }) {
                    PipButton.LISTEN -> {
                        playing.listen()
                        activity.moveTaskToBack(true)
                        // Some phones leave the window there; ending the page takes it away. The player lives on without it.
                        scope.launch { delay(400); if (activity.isInPictureInPictureMode) activity.finish() }
                    }
                    PipButton.PLAY -> playing.play()
                    PipButton.PAUSE -> playing.pause()
                    PipButton.NEXT -> playing.next()
                    null -> Unit
                }
            }
        }
        ContextCompat.registerReceiver(activity, receiver, IntentFilter(PRESSED), ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { activity.unregisterReceiver(receiver) }
    }
}
