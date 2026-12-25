package app.materialbox.tube.core

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.function.BiFunction

/** core.json from a pack: which SmartTube it was made from ([smartTube], a commit), and what it needs from the app. */
@Serializable
data class CoreInfo(
    val number: Int,
    /** Which calls it answers; see core/contract.txt. */
    val contract: Int,
    val smartTube: String,
    val date: String,
    /** The JavaScript engine it was built for, which is part of the app. */
    val engine: String,
)

/** What went wrong: "offline", "unplayable", "sabr", "gone", "empty", "unknown", or "broken" when the core itself failed. */
class CoreTrouble(val kind: String, message: String) : Exception(message)

/** SmartTube's part of the app, which talks to YouTube. It's loaded from a file, so it can be newer than the app. */
class Core(val info: CoreInfo, private val entry: BiFunction<String, String, String>, private val on: CoroutineDispatcher = Dispatchers.IO) {
    /** Told how each call went, to notice a core that doesn't work. */
    var onAnswer: (call: String, trouble: String?) -> Unit = { _, _ -> }

    suspend fun call(name: String, vararg arguments: Pair<String, JsonElement>): JsonElement = withContext(on) { callNow(name, JsonObject(arguments.toMap())) }

    fun callNow(name: String, arguments: JsonObject = JsonObject(emptyMap())): JsonElement {
        val answer = json.parseToJsonElement(entry.apply(name, arguments.toString())).jsonObject
        val error = answer["error"]?.jsonObject
        val kind = error?.get("kind")?.jsonPrimitive?.contentOrNull
        onAnswer(name, kind)
        if (error != null) throw CoreTrouble(kind ?: "broken", error["message"]?.jsonPrimitive?.contentOrNull ?: "Something went wrong")
        return answer.getValue("ok")
    }

    companion object { internal val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true } }
}
