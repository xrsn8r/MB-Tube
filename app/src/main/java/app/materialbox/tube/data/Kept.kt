package app.materialbox.tube.data

import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }

/** Something that's remembered in a file of its own. */
class Kept<T>(private val file: File, private val form: KSerializer<T>, empty: T, private val scope: CoroutineScope) {
    private val read = runCatching { json.decodeFromString(form, file.readText()) }
    /** There was something, but it's damaged. */
    val unreadable = read.isFailure && file.exists()
    private val now = MutableStateFlow(read.getOrDefault(empty))
    private val one = Dispatchers.IO.limitedParallelism(1)
    val state: StateFlow<T> = now

    fun change(how: (T) -> T) {
        val before = now.value; now.update(how)
        if (now.value == before) return
        scope.launch(one) {
            runCatching { file.writeWhole(json.encodeToString(form, now.value).toByteArray()) }
        }
    }
}

/** Written next to it first, so a crash can't leave half a file. */
internal fun File.writeWhole(bytes: ByteArray) {
    val part = File("$path.part")
    part.writeBytes(bytes)
    if (!part.renameTo(this)) { writeBytes(bytes); part.delete() }
}
