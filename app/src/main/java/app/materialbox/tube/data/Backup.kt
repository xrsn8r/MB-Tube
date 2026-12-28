package app.materialbox.tube.data

import androidx.compose.foundation.layout.add
import app.materialbox.tube.AppContainer
import app.materialbox.tube.update.Update
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** What's only on this phone, for another one. The sign-in to YouTube and downloads are never in it. */
@Serializable
data class Backup(
    val mbTube: Int, val choices: Choices = Choices(), val bells: Bells = Bells(), /** By the channel's id. */ val speeds: Map<String, Float> = emptyMap(),
    /** Followed without an account. */ val channels: List<Channel> = emptyList(),
    val history: List<Item> = emptyList(), val places: Map<String, Prefs.Place> = emptyMap(), /** Shorts that decide what comes next. */ val shorts: List<String> = emptyList(),
) {
    fun text() = json.encodeToString(serializer(), this)

    companion object {
        private const val FORM = 1
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false; coerceInputValues = true }

        fun of(app: AppContainer) = Backup(FORM, app.prefs.choices.value, app.bells.state.value, app.speeds.state.value, app.subscriptions.own.value, app.history.state.value, app.prefs.watched.value, app.shorts.taste)

        /** Fails with words for the screen. */
        fun read(text: String): Backup {
            val b = runCatching { json.decodeFromString(serializer(), text) }.getOrElse { error("That isn't a backup of MB Tube") }
            check(b.mbTube <= FORM) { "That backup is from a newer MB Tube. Update the app first." }
            return b
        }
    }
}

/** Settings are replaced, lists are added to. Notifications stay as they are, as Android has to allow those first. */
fun AppContainer.restore(b: Backup) {
    prefs.change { b.choices.copy(notify = notify) }
    bells.change { Bells(it.on - b.bells.off + b.bells.on, it.off - b.bells.on + b.bells.off) }
    speeds.change { it + b.speeds.filterValues { x -> x in 0.25f..2f } }
    history.change { (it + b.history).distinctBy { v -> v.video }.newestFirst() }
    prefs.addPlaces(b.places); shorts.addLiked(b.shorts)
    if (subscriptions.add(b.channels) > 0) subscriptions.refresh(manual = true)
}
