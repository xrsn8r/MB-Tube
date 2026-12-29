package app.materialbox.tube.data

import androidx.compose.runtime.mutableStateMapOf
import app.materialbox.common.attempt
import app.materialbox.tube.core.Core
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request

/** What DeArrow's users call a video, and a moment of it that shows what it's about. */
data class Better(val title: String? = null, val image: String? = null)

/** What viewers add to YouTube on their own servers: DeArrow's titles and pictures, and Return YouTube Dislike's counts. */
class Community(http: OkHttpClient, folder: File, private val scope: CoroutineScope, private val arrow: String = "https://sponsor.ajay.app", private val votes: String = "https://returnyoutubedislikeapi.com") {
    // Answers are kept for a day, so opening the same page again asks nothing.
    private val http = http.newBuilder().cache(Cache(folder, 10L shl 20)).addNetworkInterceptor { c -> c.proceed(c.request()).let { if (it.isSuccessful) it.newBuilder().removeHeader("Pragma").header("Cache-Control", "max-age=86400").build() else it } }.build()
    /** By video. One without anything better is in here too. */
    private val known = mutableStateMapOf<String, Better>()
    private val asked = HashSet<String>()

    /** What's known now; [want] finds out. */
    fun better(id: String): Better? = known[id]
    fun want(id: String) { if (id !in known && asked.add(id)) scope.launch { attempt { find(id) }.onSuccess { known[id] = it }; asked -= id } }

    suspend fun find(id: String): Better {
        // Only the start of a hash is sent, which many videos share, so DeArrow doesn't learn which one it is.
        val start = MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).take(2).joinToString("") { "%02x".format(it) }
        val all = Core.json.decodeFromString(MapSerializer(String.serializer(), Branding.serializer()), get("$arrow/api/branding/$start") ?: return Better())
        return all[id]?.better(id) ?: Better()
    }

    /** An estimate: YouTube itself doesn't tell. */
    suspend fun dislikes(id: String): Long? = get("$votes/votes?videoId=$id")?.let { Core.json.decodeFromString(Votes.serializer(), it).dislikes }

    /** Null when they don't know the video. */
    private suspend fun get(url: String): String? = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(url).build()).execute().use { if (it.code == 404) null else if (!it.isSuccessful) throw IOException("${it.code}") else it.body.string() }
    }

    @Serializable internal data class Votes(val dislikes: Long? = null)
    @Serializable internal data class Branding(val titles: List<Title> = emptyList(), val thumbnails: List<Picture> = emptyList()) {
        @Serializable data class Title(val title: String = "", val original: Boolean = false, val votes: Int = 0, val locked: Boolean = false)
        @Serializable data class Picture(val timestamp: Double? = null, val original: Boolean = false, val votes: Int = 0, val locked: Boolean = false)

        /** The first is the best one, but it only counts if it wasn't voted down. "Original" means that YouTube's own is fine. */
        fun better(id: String) = Better(
            // A ">" keeps DeArrow from changing the capitals of the word after it.
            titles.firstOrNull()?.takeIf { !it.original && (it.locked || it.votes >= 0) }?.title?.replace(Regex("(^|\\s)>(\\S)"), "$1$2")?.trim()?.ifEmpty { null },
            thumbnails.firstOrNull()?.takeIf { !it.original && it.timestamp != null && (it.locked || it.votes >= 0) }?.let { "https://dearrow-thumb.ajay.app/api/v1/getThumbnail?videoID=$id&time=${it.timestamp}" },
        )
    }
}

/** Shortened the way YouTube does it: 18K, 1.2M. */
fun short(n: Long): String {
    val (by, unit) = when { n < 1_000 -> return "$n"; n < 1_000_000 -> 1_000L to "K"; n < 1_000_000_000 -> 1_000_000L to "M"; else -> 1_000_000_000L to "B" }
    val tenths = n * 10 / by
    return (if (tenths >= 100 || tenths % 10 == 0L) "${tenths / 10}" else String.format(Locale.US, "%d.%d", tenths / 10, tenths % 10)) + unit
}
