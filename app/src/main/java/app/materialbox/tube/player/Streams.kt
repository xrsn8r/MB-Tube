@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package app.materialbox.tube.player

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.dash.manifest.Representation
import app.materialbox.tube.data.Video

/** A picture or sound of a video that's one whole file, so it can be saved. [size] is null for sound. */
internal data class Stream(val id: String, val url: String, val bytes: Long, val size: Int? = null, val smooth: Boolean = true)

/** What can be saved of a video: one of the [pictures] with the [sound], unless a picture already has it ([sound] is null). */
internal data class Streams(val pictures: List<Stream> = emptyList(), val sound: Stream? = null) {
    /** The best one for each size, the largest first. What the phone plays easily goes before what's small. */
    val sizes: List<Stream> = pictures.groupBy { it.size!! }.map { (_, all) -> all.minWith(compareBy({ !it.smooth }, { it.bytes })) }.sortedByDescending { it.size }

    /** This size, or else the next smaller one, or else the smallest. */
    fun upTo(size: Int): Stream? = sizes.firstOrNull { it.size!! <= size } ?: sizes.lastOrNull()
    fun bytes(picture: Stream) = picture.bytes + (sound?.bytes ?: 0)
}

internal fun streamsOf(v: Video, smooth: (Format) -> Boolean = ::hasDecoder): Streams {
    if (v.live) return Streams()
    if (v.play.kind == "file") return v.play.url?.let { Streams(listOf(Stream("file", it, length(it) ?: 0, 360))) } ?: Streams()
    if (v.play.kind != "manifest") return Streams()
    val sets = DashManifestParser().parse("https://youtube.com/generated.mpd".toUri(), v.play.manifest.orEmpty().byteInputStream()).run { if (periodCount > 0) getPeriod(0).adaptationSets else emptyList() }
    // Those in many small pieces have no address of their own.
    fun of(type: Int) = sets.filter { it.type == type }.flatMap { s -> s.representations.filterIsInstance<Representation.SingleSegmentRepresentation>().filter { it.baseUrls.isNotEmpty() } }
    fun Representation.stream(size: Int?, easy: Boolean) = baseUrls[0].url.let { Stream(format.id ?: it, it, length(it) ?: (format.bitrate.coerceAtLeast(0) / 8L * v.durationMs / 1000), size, easy) }
    val pictures = of(C.TRACK_TYPE_VIDEO).filterNot { hdr(it.format.codecs) }.mapNotNull { r -> sizeOf(r.format.width, r.format.height)?.let { r.stream(it, smooth(r.format)) } }
    val sounds = of(C.TRACK_TYPE_AUDIO).filterNot { it.format.codecs.orEmpty().startsWith("ec-3") || it.format.codecs.orEmpty().startsWith("ac-3") }
    val language = (sounds.firstOrNull { it.format.language.orEmpty().contains("original") } ?: sounds.firstOrNull())?.format?.language
    val sound = sounds.filter { it.format.language == language }.maxByOrNull { it.format.bitrate }?.stream(null, true)
    return if (sound == null) Streams() else Streams(pictures, sound)
}

private fun length(url: String) = Regex("[?&/]clen[=/](\\d+)").find(url)?.groupValues?.get(1)?.toLongOrNull()

/** YouTube has these next to the plain ones. Not every screen shows them right. */
private fun hdr(codecs: String?) = codecs != null && (codecs.startsWith("vp9.2") || codecs.startsWith("vp09.02") || (codecs.startsWith("av01") && codecs.split('.').getOrNull(3) == "10"))

/** Whether a chip decodes it. Without one, it costs a lot of battery and may stutter. */
private fun hasDecoder(f: Format): Boolean {
    val type = MimeTypes.getMediaMimeType(f.codecs) ?: f.sampleMimeType ?: return false
    return runCatching {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { c: MediaCodecInfo ->
            !c.isEncoder && c.isHardwareAccelerated && c.supportedTypes.any { it.equals(type, ignoreCase = true) } &&
                c.getCapabilitiesForType(type).videoCapabilities.let { it == null || it.isSizeSupported(f.width, f.height) || it.isSizeSupported(f.height, f.width) }
        }
    }.getOrDefault(false)
}
