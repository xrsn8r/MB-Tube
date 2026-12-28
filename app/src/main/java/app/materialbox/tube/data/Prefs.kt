package app.materialbox.tube.data

import android.content.Context
import androidx.core.content.edit
import app.materialbox.tube.ui.Small
import app.materialbox.tube.ui.lengthMs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Light or dark. */
enum class Look(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

/** Whose new videos make a notification. */
enum class Notify(val label: String) { OFF("Off"), PICKED("Channels I pick"), ALL("All channels") }

/** What a playing video does when you leave the app. */
enum class Leaving(val label: String) { PICTURE("Small window"), SOUND("Sound only"), PAUSE("Pause") }

/** What happens at a part SponsorBlock's users marked. */
enum class Skipping(val label: String) { AUTO("Skip"), BUTTON("Show a button"), OFF("Off") }

/** The kinds of parts SponsorBlock knows, by its own names. */
enum class Part(val id: String, val label: String, val skipped: String) {
    SPONSOR("sponsor", "Sponsors", "the sponsor"),
    SELF("selfpromo", "Self-promotion", "self-promotion"),
    REMINDER("interaction", "Subscribe reminders", "a reminder"),
    INTRO("intro", "Intros", "the intro"),
    OUTRO("outro", "Endings", "the ending"),
    PREVIEW("preview", "Previews and recaps", "a preview"),
    FILLER("filler", "Off-topic parts", "an off-topic part"),
    TALK("music_offtopic", "Talk in music videos", "talking");
    companion object { fun of(id: String) = entries.firstOrNull { it.id == id } }
}

@Serializable
data class Choices(
    val autoplay: Boolean = true, val leaving: Leaving = Leaving.PICTURE, /** The largest picture on Wi-Fi. */ val quality: Int = 1080, val glow: Boolean = true,
    val skipping: Skipping = Skipping.AUTO, val parts: Set<Part> = setOf(Part.SPONSOR, Part.SELF, Part.REMINDER),
    /** The subtitles picked last, by the name YouTube gives them; null is off. */
    val subtitles: String? = null,
    /** Watched videos go into the account's own history too. */
    val history: Boolean = true,
    val look: Look = Look.SYSTEM, /** Real black when it's dark. */ val black: Boolean = false,
    /** Downloads wait for a connection that isn't counted. */ val wifiOnly: Boolean = true,
    /** The largest picture on mobile data. */ val mobile: Int = 720,
    /** Whose new videos are told about. */ val notify: Notify = Notify.OFF,
    /** Titles and pictures from DeArrow, and counts from Return YouTube Dislike. */ val titles: Boolean = true, val pictures: Boolean = true, val dislikes: Boolean = true,
    /** Off hides the tab and those among other videos. */ val shorts: Boolean = true,
)

/** How the player behaves, and how far each video was watched. */
class Prefs(context: Context) {
    private val kept = context.getSharedPreferences("player", Context.MODE_PRIVATE)
    private val places = context.getSharedPreferences("places", Context.MODE_PRIVATE)

    private val _choices = MutableStateFlow(read())
    val choices: StateFlow<Choices> = _choices

    @Synchronized fun change(how: Choices.() -> Choices) {
        val c = _choices.value.how(); _choices.value = c
        kept.edit {
            putBoolean("autoplay", c.autoplay); putString("leaving", c.leaving.name); putInt("quality", c.quality); putBoolean("glow", c.glow)
            putString("skipping", c.skipping.name); putStringSet("parts", c.parts.map { it.id }.toSet()); putString("subtitles", c.subtitles); putBoolean("history", c.history)
            putString("look", c.look.name); putBoolean("black", c.black); putBoolean("wifiOnly", c.wifiOnly)
            putInt("mobile", c.mobile); putString("notify", c.notify.name); putBoolean("titles", c.titles); putBoolean("pictures", c.pictures); putBoolean("dislikes", c.dislikes); putBoolean("shorts", c.shorts)
        }
    }

    /** What goes along to other devices. */
    internal fun shared(): Map<String, JsonElement> = form.encodeToJsonElement(Choices.serializer(), _choices.value).jsonObject.filterKeys { it in SHARED }
    /** One by one, so a value only a newer version knows doesn't stop the others. */
    internal fun takeOver(new: Map<String, JsonElement>) = change {
        new.filterKeys { it in SHARED }.entries.fold(this) { c, (key, v) -> runCatching { form.decodeFromJsonElement(Choices.serializer(), JsonObject(form.encodeToJsonElement(Choices.serializer(), c).jsonObject + (key to v))) }.getOrDefault(c) }
    }

    private fun read() = Choices().let { d ->
        Choices(
            kept.getBoolean("autoplay", d.autoplay), Leaving.entries.firstOrNull { it.name == kept.getString("leaving", null) } ?: d.leaving, kept.getInt("quality", d.quality), kept.getBoolean("glow", d.glow),
            Skipping.entries.firstOrNull { it.name == kept.getString("skipping", null) } ?: d.skipping, kept.getStringSet("parts", null)?.mapNotNull(Part::of)?.toSet() ?: d.parts, kept.getString("subtitles", null),
            kept.getBoolean("history", d.history), Look.entries.firstOrNull { it.name == kept.getString("look", null) } ?: d.look, kept.getBoolean("black", d.black), kept.getBoolean("wifiOnly", d.wifiOnly),
            kept.getInt("mobile", d.mobile), Notify.entries.firstOrNull { it.name == kept.getString("notify", null) } ?: d.notify, kept.getBoolean("titles", d.titles), kept.getBoolean("pictures", d.pictures), kept.getBoolean("dislikes", d.dislikes),
            kept.getBoolean("shorts", d.shorts),
        )
    }

    private val _watched = MutableStateFlow(places.all.mapNotNull { (id, v) -> Place.of(v)?.let { id to it } }.toMap())
    /** Videos that were started and not finished. */
    val watched: StateFlow<Map<String, Place>> = _watched

    /** The first seconds and the last ones don't count: such a video starts from the beginning. */
    @Synchronized fun reached(id: String, atMs: Long, lengthMs: Long, now: Long = System.currentTimeMillis()) {
        if (lengthMs <= 0) return
        val all = _watched.value
        if (atMs < 10_000 || atMs > lengthMs - maxOf(lengthMs / 20, 5_000)) {
            if (id in all) { _watched.value = all - id; places.edit { remove(id) } }
            return
        }
        val place = Place(atMs, lengthMs, now)
        val old = if (all.size >= KEPT) all.entries.sortedBy { it.value.on }.take(all.size - KEPT + 1).map { it.key }.filter { it != id } else emptyList()
        _watched.value = all - old.toSet() + (id to place)
        places.edit { old.forEach(::remove); putString(id, "${place.atMs} ${place.lengthMs} ${place.on}") }
    }

    @Synchronized fun forgetPlaces() { _watched.value = emptyMap(); places.edit { clear() } }

    /** From a backup. Of two for the same video the newer one counts. */
    @Synchronized fun addPlaces(some: Map<String, Place>) = mergePlaces(some.filter { (id, p) -> p.on > (_watched.value[id]?.on ?: Long.MIN_VALUE) }, emptySet())

    /** As another device left them. */
    @Synchronized internal fun mergePlaces(new: Map<String, Place>, gone: Set<String>) {
        val all = (_watched.value - gone + new.filterValues { it.lengthMs > 0 }).entries.sortedByDescending { it.value.on }.take(KEPT).associate { it.key to it.value }
        _watched.value = all; places.edit { clear(); all.forEach { (id, p) -> putString(id, "${p.atMs} ${p.lengthMs} ${p.on}") } }
    }

    @Serializable
    data class Place(val atMs: Long, val lengthMs: Long, val on: Long) {
        val part get() = (atMs.toFloat() / lengthMs).coerceIn(0f, 1f)
        companion object {
            fun of(v: Any?): Place? = (v as? String)?.split(' ')?.mapNotNull { it.toLongOrNull() }?.takeIf { it.size == 3 && it[1] > 0 }?.let { Place(it[0], it[1], it[2]) }
        }
    }

    internal companion object {
        const val KEPT = 400
        val SHARED = setOf("autoplay", "skipping", "parts", "subtitles", "history", "look", "black", "titles", "pictures", "dislikes", "shorts")
        private val form = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }
}
