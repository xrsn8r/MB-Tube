package app.materialbox.tube.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/** Does something that only makes sense with notifications, once Android allows them. */
@Composable
internal fun rememberNotifying(): (() -> Unit) -> Unit {
    val context = LocalContext.current; var then by remember { mutableStateOf<(() -> Unit)?>(null) }
    val no = { context.say("Allow notifications for MB Tube in Android's settings first") }
    val asking = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { yes -> if (yes) then?.invoke() else no(); then = null }
    return { what ->
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) { then = what; asking.launch(Manifest.permission.POST_NOTIFICATIONS) }
        else if (NotificationManagerCompat.from(context).areNotificationsEnabled()) what() else no()
    }
}
