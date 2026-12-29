package app.materialbox.tube.sync

import app.materialbox.common.Change
import app.materialbox.common.Id
import app.materialbox.common.Synced
import app.materialbox.tube.data.Bells
import app.materialbox.tube.data.Channel
import app.materialbox.tube.data.Item
import app.materialbox.tube.data.Kept
import app.materialbox.tube.data.Prefs
import app.materialbox.tube.data.Subscriptions
import app.materialbox.tube.data.newestFirst
import kotlinx.coroutines.flow.filter
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }
private fun <T> JsonElement.read(of: KSerializer<T>): T? = runCatching { json.decodeFromJsonElement(of, this) }.getOrNull()
private fun List<Change>.gone() = filter { it.value == null }.mapTo(HashSet()) { it.id.key }

/** What was watched. Of the same video, the last time counts. */
class SyncedHistory(private val history: Kept<List<Item>>) : Synced {
    override val kinds = setOf("watched")
    override suspend fun entries() = history.state.value.filter { it.video != null }.associate { Id("watched", it.video!!) to json.encodeToJsonElement(Item.serializer(), it) }
    override suspend fun apply(changes: List<Change>) {
        val new = changes.mapNotNull { it.value?.read(Item.serializer()) }.filter { it.video != null }; val gone = changes.gone()
        history.change { l -> (new + l.filter { it.video !in gone }).distinctBy { it.video }.newestFirst() }
    }
}

/** How far videos were watched. */
class SyncedPlaces(private val prefs: Prefs) : Synced {
    override val kinds = setOf("place")
    override suspend fun entries() = prefs.watched.value.entries.associate { (id, p) -> Id("place", id) to json.encodeToJsonElement(Prefs.Place.serializer(), p) }
    override suspend fun apply(changes: List<Change>) =
        prefs.mergePlaces(changes.mapNotNull { c -> c.value?.read(Prefs.Place.serializer())?.let { c.id.key to it } }.toMap(), changes.gone())
}

/** The channels followed without an account. Those of an account come from YouTube on every device. */
class SyncedChannels(private val subscriptions: Subscriptions) : Synced {
    override val kinds = setOf("channel")
    override suspend fun entries() = subscriptions.own.value.associate { Id("channel", it.id) to json.encodeToJsonElement(Channel.serializer(), it.copy(fresh = null)) }
    override suspend fun apply(changes: List<Change>) = subscriptions.merge(changes.mapNotNull { it.value?.read(Channel.serializer()) }, changes.gone())
}

/** The speed and the bell of each channel. */
class SyncedPerChannel(private val speeds: Kept<Map<String, Float>>, private val bells: Kept<Bells>) : Synced {
    override val kinds = setOf("speed", "bell")
    override suspend fun entries(): Map<Id, JsonElement> = buildMap {
        speeds.state.value.forEach { (id, x) -> put(Id("speed", id), JsonPrimitive(x)) }
        bells.state.value.let { b -> b.on.forEach { put(Id("bell", it), JsonPrimitive(true)) }; b.off.forEach { put(Id("bell", it), JsonPrimitive(false)) } }
    }
    override suspend fun apply(changes: List<Change>) {
        val (fast, rung) = changes.partition { it.id.kind == "speed" }
        fun List<Change>.values() = associate { it.id.key to runCatching { it.value?.jsonPrimitive }.getOrNull() }
        if (fast.isNotEmpty()) { val v = fast.values().mapValues { it.value?.floatOrNull }; speeds.change { it - v.keys + v.mapNotNull { (id, x) -> x?.takeIf { x in 0.25f..2f }?.let { id to it } } } }
        if (rung.isNotEmpty()) { val v = rung.values().mapValues { it.value?.booleanOrNull }; bells.change { b -> Bells(b.on - v.keys + v.filterValues { it == true }.keys, b.off - v.keys + v.filterValues { it == false }.keys) } }
    }
}

/** Settings that fit every device. What's about this one, such as the picture size on Wi-Fi, stays here. */
class SyncedSettings(private val prefs: Prefs) : Synced {
    override val kinds = setOf("setting")
    override fun knows(id: Id) = id.key in Prefs.SHARED
    override fun removes(id: Id) = false
    override suspend fun entries() = prefs.shared().mapKeys { Id("setting", it.key) }
    override suspend fun apply(changes: List<Change>) = prefs.takeOver(changes.mapNotNull { c -> c.value?.let { c.id.key to it } }.toMap())
}
