package app.materialbox.tube.sync

import app.materialbox.common.SyncEngine
import app.materialbox.common.SyncSpace
import app.materialbox.common.Synced
import kotlinx.coroutines.CoroutineScope
import okhttp3.OkHttpClient
import java.io.File

/** Keeps what was watched, the channels followed here, speeds, bells and settings the same on every device. */
class TubeSync(http: OkHttpClient, file: File, scope: CoroutineScope, deviceName: String, parts: List<Synced>, now: () -> Long = System::currentTimeMillis) :
    SyncEngine(SyncSpace("tube", version = 1, name = "MB Tube", locked = "your videos were"), http, file, scope, deviceName, parts, now)
