package app.materialbox.tube.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SizingTest {
    private fun group(id: String, mime: String, on: Boolean, vararg sizes: Pair<Int, Int>) = TrackGroup(id, *sizes.map { (w, h) -> Format.Builder().setSampleMimeType(mime).setWidth(w).setHeight(h).build() }.toTypedArray()).let { Tracks.Group(it, true, IntArray(it.length) { C.FORMAT_HANDLED }, BooleanArray(it.length) { n -> on && n == 0 }) }
    private val small = 640 to 360; private val middle = 854 to 480; private val hd = 1280 to 720; private val full = 1920 to 1080

    @Test fun anotherKindOfPictureCountsWhenTheFirstIsTooSmall() {
        // Android prefers AV1, but YouTube made only the small sizes of it.
        val tracks = Tracks(listOf(group("av1", "video/av01", true, small, middle), group("vp9", "video/x-vnd.on2.vp9", false, small, middle, hd, full)))
        fun of(limit: Int, below: Boolean = false) = upToSize(tracks, limit, below)!!.let { it.mediaTrackGroup.id to it.trackIndices.toList() }
        assertEquals("vp9" to listOf(3), of(1080)); assertEquals("vp9" to listOf(2), of(720)); assertEquals("av1" to listOf(1), of(480))
        assertEquals("vp9" to listOf(0, 1, 2), of(720, below = true)); assertEquals("The largest it has", "vp9" to listOf(3), of(2160)); assertEquals("Nothing smaller", "av1" to listOf(0), of(240))
        assertEquals(null, upToSize(Tracks.EMPTY, 1080))
    }

    @Test fun uprightOnesCountTheSame() = assertEquals(listOf(1), upToSize(Tracks(listOf(group("a", "video/avc", true, 360 to 640, 1080 to 1920, 2160 to 3840))), 1080)!!.trackIndices.toList())
}
