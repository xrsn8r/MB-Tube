@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package app.materialbox.tube.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.Util
import app.materialbox.tube.data.Video
import java.util.Locale
import kotlin.math.abs

/** What the open video offers: picture sizes, subtitles and spoken languages. */
data class Offer(val sizes: List<Int> = emptyList(), val subtitles: List<Voice> = emptyList(), val audio: List<Voice> = emptyList(), /** The size being shown. */ val showing: Int? = null)

/** A language to read or listen to. [key] stays the same when the video is loaded again. */
data class Voice(val key: String, val label: String, val on: Boolean)

private val SIZES = listOf(144, 240, 360, 480, 720, 1080, 1440, 2160, 4320)

/** The size as YouTube names it: a wide film of 1920x800 is "1080p" too, and so is an upright 1080x1920. */
internal fun sizeOf(width: Int, height: Int): Int? {
    if (width <= 0 || height <= 0) return null
    val lines = maxOf(minOf(width, height), maxOf(width, height) * 9 / 16)
    return SIZES.minBy { abs(it - lines) }
}

internal fun sizeName(size: Int) = when (size) { 2160 -> "4K"; 4320 -> "8K"; else -> "${size}p" }

/** Up to this size by default. By the long side, so upright videos count the same. */
internal fun TrackSelectionParameters.Builder.upTo(size: Int) = (size * 16 / 9 + 16).let { setMaxVideoSize(it, it) }

internal fun offerOf(tracks: Tracks, video: Video?): Offer {
    fun voices(type: Int) = tracks.groups.filter { it.type == type && it.isSupported }.map { g -> g.getTrackFormat(0).let { f -> Voice(keyOf(f), labelOf(f, video), g.isSelected) } }.distinctBy { it.key }
    val pictures = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
    return Offer(
        sizes = pictures.flatMap { g -> (0 until g.length).filter(g::isTrackSupported).mapNotNull { g.getTrackFormat(it).size() } }.distinct().sortedDescending(),
        subtitles = voices(C.TRACK_TYPE_TEXT), audio = voices(C.TRACK_TYPE_AUDIO),
    )
}

private fun Format.size() = sizeOf(width, height)
private fun keyOf(f: Format) = f.language ?: f.label ?: f.id ?: ""

/** SmartTube writes a subtitle's whole name where its language belongs, and Android changes it to small letters. */
private fun labelOf(f: Format, video: Video?): String {
    val key = keyOf(f)
    video?.subtitles?.firstOrNull { it.name != null && Util.normalizeLanguageCode(it.name) == key }?.let { return it.name!! }
    val code = key.substringBefore(' '); val rest = key.substringAfter(' ', "")
    val name = Locale.forLanguageTag(code).takeIf { it.language.isNotEmpty() }?.displayName?.replaceFirstChar { it.uppercase() } ?: f.label ?: key.replaceFirstChar { it.uppercase() }
    return listOf(name, rest).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Unknown" }
}

/** Only this size, in the kind of picture that's already playing if it comes in that; null when the video doesn't have it. */
internal fun onlySize(tracks: Tracks, size: Int): TrackSelectionOverride? = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }.sortedByDescending { it.isSelected }.firstNotNullOfOrNull { g ->
    (0 until g.length).filter { g.isTrackSupported(it) && g.getTrackFormat(it).size() == size }.takeIf { it.isNotEmpty() }?.let { TrackSelectionOverride(g.mediaTrackGroup, it) }
}

internal fun only(tracks: Tracks, type: Int, key: String): TrackSelectionOverride? =
    tracks.groups.firstOrNull { it.type == type && it.isSupported && keyOf(it.getTrackFormat(0)) == key }?.let { TrackSelectionOverride(it.mediaTrackGroup, (0 until it.length).filter(it::isTrackSupported)) }

/** The language the video was made in, when others were added to it. */
internal fun original(offer: Offer) = offer.audio.takeIf { it.size > 1 }?.firstOrNull { "original" in it.key }

/** The subtitles picked for an earlier video, or the same language in another form (made by hand or by YouTube). */
internal fun wanted(offer: Offer, name: String?): Voice? {
    if (name == null) return null
    fun plain(s: String) = s.substringBefore('(').trim().lowercase()
    return offer.subtitles.firstOrNull { it.label == name } ?: offer.subtitles.firstOrNull { plain(it.label) == plain(name) }
}
